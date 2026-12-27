package com.dailymarket.pricing.service;

import com.dailymarket.pricing.config.PricingProperties;
import com.dailymarket.pricing.repository.PricingJdbcRepository;
import com.dailymarket.pricing.repository.PricingJdbcRepository.ActivePromotionRow;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * In-process cache of the live promotion rules and today's tax rates (data-architecture §4.4: "rules cached
 * in-process"). Refreshed every {@code dm.pricing.rules-cache-seconds} and evicted after admin changes on this pod.
 */
@Component
public class PricingRules {

    private final PricingJdbcRepository jdbc;
    private final PricingProperties props;
    private final Clock clock;

    private volatile Snapshot snapshot;

    public PricingRules(PricingJdbcRepository jdbc, PricingProperties props, Clock clock) {
        this.jdbc = jdbc;
        this.props = props;
        this.clock = clock;
    }

    /** translations: promotionId → lang → [name, badge]. */
    public record Snapshot(Instant loadedAt, LocalDate day, List<ActivePromotionRow> promotions,
                           Map<Long, Map<String, String[]>> translations, Map<String, BigDecimal> taxRates) {

        /** The promotions live at {@code at} (the view is evaluated at load time, so re-check the window). */
        public List<ActivePromotionRow> liveAt(Instant at) {
            return promotions.stream()
                    .filter(p -> (p.startsAt() == null || !p.startsAt().toInstant().isAfter(at))
                            && (p.endsAt() == null || p.endsAt().toInstant().isAfter(at)))
                    .toList();
        }

        public String name(ActivePromotionRow p, String lang) {
            String[] t = translations.getOrDefault(p.id(), Map.of()).get(lang);
            return t == null || t[0] == null ? p.name() : t[0];
        }

        public String badge(ActivePromotionRow p, String lang) {
            String[] t = translations.getOrDefault(p.id(), Map.of()).get(lang);
            return t == null || t[1] == null ? p.badge() : t[1];
        }
    }

    public Snapshot current() {
        Snapshot s = snapshot;
        Instant now = clock.instant();
        LocalDate today = today();
        if (s == null || !s.day().equals(today) || s.loadedAt().plusSeconds(props.rulesCacheSeconds()).isBefore(now)) {
            List<ActivePromotionRow> promos = List.copyOf(jdbc.activePromotions());
            var translations = jdbc.promotionTranslations(promos.stream().map(ActivePromotionRow::id).toList());
            s = new Snapshot(now, today, promos, Map.copyOf(translations), Map.copyOf(jdbc.taxRates(today)));
            snapshot = s;
        }
        return s;
    }

    public Instant now() {
        return clock.instant();
    }

    public LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), props.zoneId());
    }

    public void evict() {
        snapshot = null;
    }
}
