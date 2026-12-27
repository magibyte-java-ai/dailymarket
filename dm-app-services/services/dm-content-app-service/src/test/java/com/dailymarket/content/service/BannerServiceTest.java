package com.dailymarket.content.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.content.config.ContentProperties;
import com.dailymarket.content.domain.Banner;
import com.dailymarket.content.dto.BannerInput;
import com.dailymarket.content.dto.ReorderRequest;
import com.dailymarket.content.repository.BannerRepository;
import com.dailymarket.content.repository.TranslationRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BannerServiceTest {

    static final OffsetDateTime NOW = OffsetDateTime.of(2026, 11, 25, 10, 0, 0, 0, ZoneOffset.ofHours(8));

    @Mock BannerRepository banners;
    @Mock TranslationRepository translations;
    @Mock OutboxPublisher outbox;
    @Mock AdminAudit audit;
    BannerService service;

    @BeforeEach
    void setUp() {
        service = new BannerService(banners, translations, outbox, audit, new ContentProperties("https://cdn.test/"),
                Clock.fixed(Instant.from(NOW), ZoneOffset.UTC));
    }

    static Banner banner(String slug, int sort, boolean active, OffsetDateTime start, OffsetDateTime end) {
        Banner b = new Banner();
        b.setId((long) sort);
        b.setSlug(slug);
        b.setTitle(slug);
        b.setLinkUrl("#/");
        b.setSortOrder(sort);
        b.setActive(active);
        b.setStartsAt(start);
        b.setEndsAt(end);
        b.setImageUrl("banners/" + slug + ".webp");
        return b;
    }

    @Test
    void liveListRespectsScheduleAndActiveFlag() {
        when(banners.findByActiveTrueOrderBySortOrderAscIdAsc()).thenReturn(List.of(
                banner("always", 1, true, null, null),
                banner("current", 2, true, NOW.minusDays(1), NOW.plusDays(1)),
                banner("future", 3, true, NOW.plusDays(1), null),
                banner("ended", 4, true, null, NOW)));
        assertThat(service.live("en")).extracting("id").containsExactly("always", "current");
        assertThat(service.live("en").getFirst().image()).isEqualTo("https://cdn.test/banners/always.webp");
    }

    @Test
    void endMustBeAfterStart() {
        BannerInput in = new BannerInput(null, "Sale", null, null, "/", null, null, null, "2026-11-25", "2026-11-24", null, null);
        assertThatThrownBy(() -> service.save("new", in))
                .isInstanceOf(ApiException.class).extracting("fields").asString().contains("End date must be after the start date.");
        verify(banners, never()).saveAndFlush(any());
    }

    @Test
    void reorderPutsListedBannersFirstAndPublishesChanges() {
        Banner a = banner("a", 1, true, null, null), b = banner("b", 2, true, null, null), c = banner("c", 3, true, null, null);
        when(banners.findAllByOrderBySortOrderAscIdAsc()).thenReturn(List.of(a, b, c));
        assertThat(service.reorder(new ReorderRequest(List.of("C", "a")))).containsExactly("c", "a", "b");
        assertThat(c.getSortOrder()).isEqualTo(1);
        assertThat(a.getSortOrder()).isEqualTo(2);
        assertThat(b.getSortOrder()).isEqualTo(3);
        verify(outbox, times(3)).publish(eq("banner"), any(), eq(EventTypes.BANNER_CHANGED), any());
        verify(audit).record(eq("banner.reorder"), eq("banner"), eq("all"), anyString(), anyMap());
    }

    @Test
    void reorderRejectsUnknownBanners() {
        when(banners.findAllByOrderBySortOrderAscIdAsc()).thenReturn(List.of(banner("a", 1, true, null, null)));
        assertThatThrownBy(() -> service.reorder(new ReorderRequest(List.of("zzz")))).isInstanceOf(ApiException.class);
    }
}