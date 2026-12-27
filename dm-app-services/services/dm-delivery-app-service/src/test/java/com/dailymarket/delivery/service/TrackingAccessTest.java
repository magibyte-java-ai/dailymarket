package com.dailymarket.delivery.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dailymarket.delivery.client.OrderClient;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.security.CurrentUser;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TrackingAccessTest {

    private final OrderClient.OrderView order = new OrderClient.OrderView(1L, null, "DM-888801", 1L, "in_transit", null, null,
            "fpx", null, null, null, new OrderClient.Contact("John Daily", "dailymart@gmail.com", "0102486720"));

    private static CurrentUser customer(long id) {
        return new CurrentUser(id, null, "x", Set.of("CUSTOMER"), Set.of());
    }

    @Test
    void ownerAndMatchingGuestCanTrack() {
        assertThatCode(() -> TrackingService.checkAccess(order, null, customer(1), "nf")).doesNotThrowAnyException();
        assertThatCode(() -> TrackingService.checkAccess(order, "DailyMart@gmail.com", CurrentUser.anonymous(), "nf")).doesNotThrowAnyException();
        assertThat(TrackingService.contactMatches(order.contact(), "+60 10-248 6720")).isTrue();
    }

    @Test
    void othersAreRefused() {
        assertThatThrownBy(() -> TrackingService.checkAccess(order, null, customer(2), "nf"))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("NOT_FOUND");
        assertThatThrownBy(() -> TrackingService.checkAccess(order, "someone@else.com", CurrentUser.anonymous(), "nf"))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("CONTACT_MISMATCH");
        assertThatThrownBy(() -> TrackingService.checkAccess(order, null, CurrentUser.anonymous(), "nf"))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("CONTACT_REQUIRED");
    }
}