package com.dailymarket.care.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.care.client.OrderClient;
import com.dailymarket.care.domain.Claim;
import com.dailymarket.care.dto.CareDtos.ClaimItemRequest;
import com.dailymarket.care.dto.CareDtos.CreateClaimRequest;
import com.dailymarket.care.repository.ClaimItemRepository;
import com.dailymarket.care.repository.ClaimOverviewRepository;
import com.dailymarket.care.repository.ClaimPhotoRepository;
import com.dailymarket.care.repository.ClaimRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import com.dailymarket.platform.security.CurrentUser;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ClaimServiceTest {

    @Mock OrderClient orders;
    @Mock ClaimRepository claims;
    @Mock ClaimItemRepository items;
    @Mock ClaimPhotoRepository photos;
    @Mock ClaimOverviewRepository overviews;
    @Mock OutboxPublisher outbox;
    ClaimService service;

    final CurrentUser john = new CurrentUser(1L, null, "John Daily", Set.of("CUSTOMER"), Set.of());
    final CreateClaimRequest req = new CreateClaimRequest(List.of(new ClaimItemRequest(1, 1, "Not fresh / spoiled")), "Smelled off", null, "wallet");

    @BeforeEach
    void setUp() {
        service = new ClaimService(orders, claims, items, photos, overviews, new ClaimViews(items, photos), outbox,
                Clock.fixed(ClaimRulesTest.DELIVERED.plusDays(1).toInstant(), ZoneOffset.UTC));
    }

    @Test
    void opensAClaimAndPublishesClaimOpened() {
        when(orders.find("DM-888801")).thenReturn(Optional.of(ClaimRulesTest.order(1, "delivered", ClaimRulesTest.DELIVERED)));
        when(claims.save(any())).thenAnswer(i -> {
            Claim c = i.getArgument(0);
            c.setId(40L);
            return c;
        });

        var created = service.create("DM-888801", john, req);

        assertThat(created.status()).isEqualTo("open");
        assertThat(created.amount()).isEqualByComparingTo("14.40");
        assertThat(created.id()).startsWith("CLM-");
        assertThat(created.orderId()).isEqualTo("DM-888801");
        assertThat(created.items()).singleElement().satisfies(i -> {
            assertThat(i.index()).isEqualTo(1);
            assertThat(i.name()).isEqualTo("Whole Sea Bass");
        });
        assertThat(created.resolution()).isEqualTo("wallet");
        assertThat(created.refundAmount()).isEqualByComparingTo("0");
        verify(outbox).publish(eq("claim"), eq(40L), eq(EventTypes.CLAIM_OPENED), any());
    }

    @Test
    void anItemAlreadyReportedCannotBeReportedAgain() {
        when(orders.find("DM-888801")).thenReturn(Optional.of(ClaimRulesTest.order(1, "delivered", ClaimRulesTest.DELIVERED)));
        when(items.reportedQuantities(1L)).thenReturn(List.<Object[]>of(new Object[] {(short) 1, 1L}));
        assertThatThrownBy(() -> service.create("DM-888801", john, req)).isInstanceOf(ApiException.class)
                .extracting("reason").isEqualTo("ITEM_NOT_IN_ORDER");
        verify(claims, never()).save(any());
    }

    @Test
    void notDeliveredIsAConflict() {
        when(orders.find("DM-888801")).thenReturn(Optional.of(ClaimRulesTest.order(1, "in_transit", null)));
        assertThatThrownBy(() -> service.create("DM-888801", john, req)).isInstanceOf(ApiException.class)
                .extracting("reason").isEqualTo("NOT_DELIVERED");
    }

    @Test
    void someoneElsesOrderIsNotFound() {
        when(orders.find("DM-888802")).thenReturn(Optional.of(ClaimRulesTest.order(2, "delivered", ClaimRulesTest.DELIVERED)));
        assertThatThrownBy(() -> service.create("DM-888802", john, req)).isInstanceOf(ApiException.class).extracting("reason").isEqualTo("NOT_FOUND");
        verify(claims, never()).save(any());
    }
}