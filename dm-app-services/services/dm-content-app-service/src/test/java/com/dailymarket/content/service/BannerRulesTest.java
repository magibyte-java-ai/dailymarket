package com.dailymarket.content.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dailymarket.content.dto.BannerInput;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;

class BannerRulesTest {

    private static BannerInput input(String cta, String href, String theme, String from, String to) {
        return new BannerInput(null, "Fresh catch", "", cta, href, theme, null, true, from, to, null, null);
    }

    @Test
    void buttonNeedsALinkAndLinksArePagesOrHttps() {
        assertThat(BannerRules.validate(input("Shop", "", "teal", "", ""), null)).containsEntry("href", "Add a link for the button.");
        assertThat(BannerRules.validate(input("", "javascript:alert(1)", "teal", "", ""), null))
                .containsEntry("href", "Use a page link starting with / (or a full https:// address).");
        assertThat(BannerRules.validate(input("Shop", "/shop?cat=fish", "navy", "", ""), null)).isEmpty();
        assertThat(BannerRules.validate(input("", "", "", "", ""), null)).isEmpty();
    }

    @Test
    void themesAreTheAdminsBackgroundsButLegacyOnesStayOnExistingBanners() {
        assertThat(BannerRules.validate(input("", "", "purple", "", ""), null)).containsEntry("theme", "Choose a background.");
        assertThat(BannerRules.validate(input("", "", "sky", "", ""), null)).containsKey("theme");
        assertThat(BannerRules.validate(input("", "", "sky", "", ""), "sky")).isEmpty();
    }

    @Test
    void datesAreWholeDaysInMalaysiaAndTheEndDayIsIncluded() {
        assertThat(BannerRules.validate(input("", "", "teal", "2026-12-10", "2026-12-01"), null))
                .containsEntry("endsAt", "End date must be after the start date.");
        assertThat(BannerRules.validate(input("", "", "teal", "2026-12-01", "2026-12-01"), null)).isEmpty();
        assertThat(BannerRules.start("2026-12-01")).isEqualTo(OffsetDateTime.parse("2026-12-01T00:00+08:00"));
        assertThat(BannerRules.end("2026-12-01")).isEqualTo(OffsetDateTime.parse("2026-12-01T23:59:59+08:00"));
        assertThat(BannerRules.start("")).isNull();
        assertThat(BannerRules.format(OffsetDateTime.parse("2026-11-30T16:00Z"))).startsWith("2026-12-01");
        assertThat(BannerRules.format(null)).isEmpty();
        assertThat(BannerRules.validate(input("", "", "teal", "soon", ""), null)).containsKey("startsAt");
    }

    @Test
    void prototypeHashLinksBecomeRouterPaths() {
        assertThat(BannerRules.href("#/shop?cat=fish")).isEqualTo("/shop?cat=fish");
        assertThat(BannerRules.href("https://x.my")).isEqualTo("https://x.my");
    }
}
