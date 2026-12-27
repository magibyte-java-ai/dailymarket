package com.dailymarket.platform.persistence.audit;

import com.dailymarket.platform.events.AdminActionEvent;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import com.dailymarket.platform.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.Map;
import org.slf4j.MDC;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * The admin audit trail. Every staff change calls {@link #record} in the same transaction as the change; the event
 * goes through the outbox to {@code dm.<service>.admin.action.v1} and dm-audit-app-service stores it in {@code audit_events}
 * (append-only, partitioned by month), which is what GET /admin/audit-log shows.
 *
 * <pre>audit.record("product.update", "product", product.getSlug(), "Changed price of Wild Grouper", Map.of("price", "39.00"));</pre>
 */
public class AdminAudit {

    private final OutboxPublisher outbox;
    private final String service;

    public AdminAudit(OutboxPublisher outbox, String service) {
        this.outbox = outbox;
        this.service = service;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String action, String entityType, Object entityId, String summary, Map<String, Object> details) {
        CurrentUser user = CurrentUser.current();
        HttpServletRequest req = RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a ? a.getRequest() : null;
        AdminActionEvent event = new AdminActionEvent(
                service, action, entityType, entityId == null ? null : String.valueOf(entityId),
                user.userId(), user.displayName(), summary, details == null ? Map.of() : details,
                req == null ? null : clientIp(req), MDC.get("traceId"), Instant.now());
        outbox.publish("admin", entityType + ":" + entityId, EventTypes.ADMIN_ACTION, event);
    }

    public void record(String action, String entityType, Object entityId, String summary) {
        record(action, entityType, entityId, summary, Map.of());
    }

    private static String clientIp(HttpServletRequest req) {
        String forwarded = req.getHeader("X-Forwarded-For");
        return forwarded != null && !forwarded.isBlank() ? forwarded.split(",")[0].trim() : req.getRemoteAddr();
    }
}
