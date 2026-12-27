package com.dailymarket.platform.persistence.config;

import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.persistence.idempotency.IdempotencyFilter;
import com.dailymarket.platform.persistence.inbox.InboxGuard;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.jdbc.JdbcTemplateAutoConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Outbox, inbox, Idempotency-Key filter, admin audit, Flyway after-migrate hook and housekeeping for every
 * service that has a PostgreSQL database.
 */
@AutoConfiguration(after = JdbcTemplateAutoConfiguration.class)
@EnableScheduling
public class PlatformPersistenceConfiguration {

    private static final Logger log = LoggerFactory.getLogger(PlatformPersistenceConfiguration.class);

    @Bean
    @ConditionalOnMissingBean
    public OutboxPublisher outboxPublisher(JdbcTemplate jdbc, ObjectMapper mapper, @Value("${spring.application.name}") String name) {
        return new OutboxPublisher(jdbc, mapper, name);
    }

    @Bean
    @ConditionalOnMissingBean
    public InboxGuard inboxGuard(JdbcTemplate jdbc) {
        return new InboxGuard(jdbc);
    }

    @Bean
    @ConditionalOnMissingBean
    public AdminAudit adminAudit(OutboxPublisher outbox, @Value("${spring.application.name}") String name) {
        return new AdminAudit(outbox, name);
    }

    /** Runs after Spring Security (order -100) so the caller is known. */
    @Bean
    @ConditionalOnProperty(name = "dm.idempotency.enabled", havingValue = "true", matchIfMissing = true)
    public FilterRegistrationBean<IdempotencyFilter> idempotencyFilter(JdbcTemplate jdbc, ObjectMapper mapper) {
        FilterRegistrationBean<IdempotencyFilter> reg = new FilterRegistrationBean<>(new IdempotencyFilter(jdbc, mapper));
        reg.setOrder(0);
        reg.addUrlPatterns("/*");
        return reg;
    }

    /**
     * After every Flyway migrate (run as the schema owner): create upcoming monthly partitions and re-grant DML to
     * the runtime role ({@code dm.db.app-role}, e.g. dm_order_app) so new tables are covered.
     */
    @Bean
    public Callback dmAfterMigrateCallback(@Value("${dm.db.app-role:}") String appRole) {
        return new Callback() {
            @Override
            public boolean supports(Event event, Context context) {
                return event == Event.AFTER_MIGRATE;
            }

            @Override
            public boolean canHandleInTransaction(Event event, Context context) {
                return false;   // autocommit: a failure here must not roll back the migration
            }

            @Override
            public void handle(Event event, Context context) {
                try {
                    Connection c = context.getConnection();
                    try (Statement s = c.createStatement()) {
                        s.execute("SELECT ensure_partitions()");
                    }
                    if (appRole != null && !appRole.isBlank()) {
                        try (PreparedStatement ps = c.prepareStatement("SELECT apply_app_grants(?)")) {
                            ps.setString(1, appRole);
                            ps.execute();
                        }
                    }
                } catch (Exception e) {
                    log.warn("After-migrate housekeeping failed (partitions/grants): {}", e.getMessage());
                }
            }

            @Override
            public String getCallbackName() {
                return "dm-after-migrate";
            }
        };
    }

    @Bean
    public Housekeeping dmHousekeeping(JdbcTemplate jdbc) {
        return new Housekeeping(jdbc);
    }

    /** Purges handled inbox rows and expired idempotency keys. Safe on every replica (idempotent deletes). */
    public static class Housekeeping {
        private final JdbcTemplate jdbc;

        public Housekeeping(JdbcTemplate jdbc) {
            this.jdbc = jdbc;
        }

        @Scheduled(cron = "${dm.housekeeping.cron:0 17 3 * * *}", zone = "Asia/Kuala_Lumpur")
        public void purge() {
            int inbox = jdbc.update("DELETE FROM inbox_events WHERE created_at < now() - interval '14 days'");
            int keys = jdbc.update("DELETE FROM idempotency_keys WHERE expires_at < now()");
            log.info("Housekeeping: removed {} inbox rows and {} idempotency keys", inbox, keys);
        }
    }
}
