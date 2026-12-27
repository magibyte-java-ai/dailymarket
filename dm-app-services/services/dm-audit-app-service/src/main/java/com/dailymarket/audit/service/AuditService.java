package com.dailymarket.audit.service;

import com.dailymarket.audit.domain.AuditEvent;
import com.dailymarket.audit.dto.AuditFilter;
import com.dailymarket.audit.repository.AuditEventRepository;
import com.dailymarket.audit.repository.AuditEventWriter;
import com.dailymarket.audit.repository.AuditEventWriter.NewAuditEvent;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.AdminActionEvent;
import com.dailymarket.platform.web.PageQuery;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    /** audit_events.service_name CHECK values. */
    static final Set<String> SERVICES = Set.of("identity", "customer", "catalog", "content", "pricing", "inventory",
            "order", "payment", "loyalty", "delivery", "review", "care", "notification");

    /**
     * audit_events has no column for the machine action code ("product.update"): the {@code action} column holds the
     * human summary (as in the sample data), so the code is kept in after_state under this key.
     */
    public static final String ACTION_CODE_KEY = "_action";

    /** Business dates (e.g. ?from=2026-11-01) are Malaysian dates. */
    static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kuala_Lumpur");

    static final Map<String, String> SORTABLE = Map.of(
            "at", "createdAt", "createdAt", "createdAt", "staff", "staffName", "action", "action",
            "entityType", "entityType", "service", "serviceName");

    private final AuditEventRepository repository;
    private final AuditEventWriter writer;

    public AuditService(AuditEventRepository repository, AuditEventWriter writer) {
        this.repository = repository;
        this.writer = writer;
    }

    /** Stores one admin.action event. Runs inside the listener's transaction (with the inbox check). */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean record(UUID eventId, String topic, AdminActionEvent e) {
        String service = serviceName(e.service(), topic);
        boolean staff = e.actorUserId() != null;
        OffsetDateTime at = e.occurredAt() == null ? OffsetDateTime.now(ZoneOffset.UTC) : e.occurredAt().atOffset(ZoneOffset.UTC);
        String code = blankTo(e.action(), "unknown");
        Map<String, Object> after = new LinkedHashMap<>();
        if (e.details() != null) after.putAll(e.details());
        String detail = after.isEmpty() ? null
                : after.values().stream().map(String::valueOf).collect(Collectors.joining(" · "));
        after.put(ACTION_CODE_KEY, code);
        boolean inserted = writer.insert(new NewAuditEvent(
                eventId, at, service, staff ? "staff" : "system", e.actorUserId(),
                staff ? e.actorName() : null, null, blankTo(e.summary(), code), detail,
                blankTo(e.entityType(), "unknown"), blankTo(e.entityId(), "-"),
                null, after, e.requestId()));
        if (!inserted) log.debug("Audit event {} already stored", eventId);
        return inserted;
    }

    @Transactional(readOnly = true)
    public Page<AuditEvent> search(AuditFilter filter, PageQuery page) {
        return repository.findAll(spec(filter), page.toPageable(SORTABLE, Sort.by(Sort.Order.desc("createdAt"))));
    }

    static Specification<AuditEvent> spec(AuditFilter f) {
        OffsetDateTime from = parseFrom(f.from());
        OffsetDateTime to = parseTo(f.to());
        if (from != null && to != null && !from.isBefore(to)) {
            throw ApiException.validation("to", "'to' must be after 'from'");
        }
        return (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            String staff = f.actorOrStaff();
            if (notBlank(staff)) {
                if (staff.trim().matches("\\d{1,18}")) {
                    p.add(cb.equal(root.get("staffMemberId"), Long.valueOf(staff.trim())));
                } else {
                    p.add(cb.like(cb.lower(root.get("staffName")), like(staff)));
                }
            }
            if (notBlank(f.entityType())) p.add(cb.equal(root.get("entityType"), f.entityType().trim()));
            if (notBlank(f.entityId())) p.add(cb.equal(root.get("entityId"), f.entityId().trim()));
            if (notBlank(f.action())) {
                // the human text contains it, or the machine code (after_state._action) starts with it ("order.")
                var code = cb.function("jsonb_extract_path_text", String.class, root.get("afterState"), cb.literal(ACTION_CODE_KEY));
                p.add(cb.or(
                        cb.like(cb.lower(root.get("action")), like(f.action()), '\\'),
                        cb.like(cb.lower(code), escape(f.action().trim().toLowerCase()) + "%", '\\')));
            }
            if (notBlank(f.service())) p.add(cb.equal(root.get("serviceName"), shortName(f.service())));
            if (from != null) p.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            if (to != null) p.add(cb.lessThan(root.get("createdAt"), to));
            if (notBlank(f.q())) {
                String q = like(f.q());
                p.add(cb.or(
                        cb.like(cb.lower(root.get("detail")), q, '\\'),
                        cb.like(cb.lower(root.get("action")), q, '\\'),
                        cb.like(cb.lower(root.get("staffName")), q, '\\'),
                        cb.like(cb.lower(root.get("entityId")), q, '\\')));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
    }

    /** "dm-catalog-app-service" (or the older "dm-catalog-app-service") to "catalog", the value stored in service_name. */
    static String shortName(String name) {
        return name.trim().toLowerCase().replaceFirst("^dm-(.+)-app-service$", "$1").replaceFirst("-service$", "");
    }

    /** "dm-catalog-app-service" → "catalog"; falls back to the topic (dm.catalog.admin.action.v1). */
    static String serviceName(String declared, String topic) {
        if (declared != null) {
            String s = shortName(declared);
            if (SERVICES.contains(s)) return s;
        }
        if (topic != null) {
            String[] parts = topic.split("\\.");
            if (parts.length > 2 && SERVICES.contains(parts[1])) return parts[1];
        }
        throw new IllegalArgumentException("Unknown audit source service: " + declared + " (" + topic + ")");
    }

    static OffsetDateTime parseFrom(String value) {
        if (!notBlank(value)) return null;
        try {
            if (value.length() == 10) return LocalDate.parse(value).atStartOfDay(BUSINESS_ZONE).toOffsetDateTime();
            return OffsetDateTime.parse(value);
        } catch (DateTimeParseException e) {
            throw ApiException.validation("from", "Use a date (2026-11-01) or an ISO-8601 time");
        }
    }

    static OffsetDateTime parseTo(String value) {
        if (!notBlank(value)) return null;
        try {
            if (value.length() == 10) return LocalDate.parse(value).plusDays(1).atStartOfDay(BUSINESS_ZONE).toOffsetDateTime();
            return OffsetDateTime.parse(value);
        } catch (DateTimeParseException e) {
            throw ApiException.validation("to", "Use a date (2026-11-30) or an ISO-8601 time");
        }
    }

    private static String like(String s) {
        return "%" + escape(s.trim().toLowerCase()) + "%";
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static String blankTo(String s, String fallback) {
        return notBlank(s) ? s : fallback;
    }
}
