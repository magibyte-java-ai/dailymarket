package com.dailymarket.care.service;

import com.dailymarket.care.domain.Claim;
import com.dailymarket.care.domain.ClaimOverview;
import com.dailymarket.care.domain.ClaimResolution;
import com.dailymarket.care.dto.CareDtos.AdminClaim;
import com.dailymarket.care.dto.CareDtos.ClaimPage;
import com.dailymarket.care.dto.CareDtos.RefundView;
import com.dailymarket.care.dto.CareDtos.ResolveRequest;
import com.dailymarket.care.dto.CareDtos.ResolveResult;
import com.dailymarket.care.repository.ClaimOverviewRepository;
import com.dailymarket.care.repository.ClaimRepository;
import com.dailymarket.care.repository.ClaimResolutionRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.CareEvents.ClaimResolvedEvent;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.PageQuery;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** admin.claims.list and admin.claims.resolve (→ claim_resolutions, ClaimResolvedEvent, audit). */
@Service
public class AdminClaimService {

    static final List<String> STATUSES = List.of("open", "approved", "rejected");
    private static final Map<String, String> SORTABLE = Map.of("createdAt", "createdAt", "amount", "claimedAmount", "status", "status");
    private static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");

    private final ClaimOverviewRepository overviews;
    private final ClaimRepository claims;
    private final ClaimResolutionRepository resolutions;
    private final ClaimViews views;
    private final OutboxPublisher outbox;
    private final AdminAudit audit;
    private final Clock clock;

    public AdminClaimService(ClaimOverviewRepository overviews, ClaimRepository claims, ClaimResolutionRepository resolutions,
                             ClaimViews views, OutboxPublisher outbox, AdminAudit audit, Clock clock) {
        this.overviews = overviews;
        this.claims = claims;
        this.resolutions = resolutions;
        this.views = views;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    /** status: open (default) | approved | rejected | all. */
    static String status(String status) {
        String s = status == null || status.isBlank() ? "open" : status.trim().toLowerCase(Locale.ROOT);
        if (!"all".equals(s) && !STATUSES.contains(s)) throw ApiException.validation("status", "Status is open, approved, rejected or all");
        return s;
    }

    static Specification<ClaimOverview> filter(String status, String q, LocalDate from, LocalDate to) {
        return (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (!"all".equals(status)) p.add(cb.equal(root.get("status"), status));
            if (q != null && !q.isBlank()) {
                String like = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                p.add(cb.or(cb.like(cb.lower(root.get("claimNumber")), like), cb.like(cb.lower(root.get("orderNumber")), like),
                        cb.like(cb.lower(root.get("customerName")), like)));
            }
            if (from != null) p.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from.atStartOfDay(KL).toOffsetDateTime()));
            if (to != null) p.add(cb.lessThan(root.get("createdAt"), to.plusDays(1).atStartOfDay(KL).toOffsetDateTime()));
            return cb.and(p.toArray(Predicate[]::new));
        };
    }

    /** Tab counts over every claim (not narrowed by q/dates, like the admin page expects): open, approved, rejected, all. */
    static Map<String, Long> counts(List<Object[]> rows) {
        Map<String, Long> counts = new LinkedHashMap<>();
        STATUSES.forEach(s -> counts.put(s, 0L));
        long all = 0;
        for (Object[] r : rows) {
            long n = ((Number) r[1]).longValue();
            counts.merge(String.valueOf(r[0]), n, Long::sum);
            all += n;
        }
        counts.put("all", all);
        return counts;
    }

    @Transactional(readOnly = true)
    public ClaimPage list(String status, String q, LocalDate from, LocalDate to, PageQuery page) {
        String s = status(status);
        Page<ClaimOverview> result = overviews.findAll(filter(s, q, from, to),
                page.toPageable(SORTABLE, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        List<AdminClaim> rows = views.admin(result.getContent());
        return new ClaimPage(rows, new ClaimPage.Meta(result.getNumber() + 1, result.getSize(), result.getTotalElements(),
                counts(overviews.countByStatus())));
    }

    @Transactional
    public ResolveResult resolve(String claimNumber, ResolveRequest req, CurrentUser staff) {
        Claim c = claims.findByClaimNumber(claimNumber).orElseThrow(() -> ApiException.notFound("Claim", claimNumber));
        ClaimOverview o = overviews.findById(c.getId()).orElseThrow(() -> ApiException.notFound("Claim", claimNumber));
        if (!"open".equals(o.getStatus()) || resolutions.existsById(c.getId())) {
            throw ApiException.conflict("ALREADY_RESOLVED", c.getClaimNumber() + " was already " + o.getStatus() + ".");
        }
        String to = req.to() != null && !req.to().isBlank() ? req.to() : req.settlement();
        ClaimRules.Decision d = ClaimRules.decide(req.decision(), req.amount(), to, o.getClaimedAmount(), c.getRequestedResolution());
        String note = req.note() == null || req.note().isBlank() ? null : req.note().trim();

        ClaimResolution r = new ClaimResolution();
        r.setClaimId(c.getId());
        r.setDecision(d.approved() ? "approved" : "rejected");
        r.setRefundAmount(d.amount());
        r.setRefundDestination(d.destination());
        r.setReply(note == null ? "" : note);          // NOT NULL column; "" = no message (shown as null)
        r.setResolvedByStaffId(staff.requireUserId());
        resolutions.saveAndFlush(r);

        outbox.publish("claim", c.getId(), EventTypes.CLAIM_RESOLVED, new ClaimResolvedEvent(c.getId(), c.getClaimNumber(),
                c.getOrderId(), c.getCustomerId(), d.eventDecision(), d.amount(), d.settlement(), note, clock.instant()));
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("decision", d.eventDecision());
        details.put("amount", d.amount());
        details.put("settlement", d.settlement());
        if (note != null) details.put("note", note);
        audit.record(d.approved() ? "claim.approve" : "claim.reject", "claim", c.getClaimNumber(),
                "Report " + c.getClaimNumber() + (d.approved() ? " approved: RM" + d.amount() + " to " + d.destination() : " rejected"),
                details);
        return new ResolveResult(c.getClaimNumber(), r.getDecision(), d.amount(),
                d.approved() ? new RefundView(d.amount(), d.destination(), "processing") : null);
    }
}
