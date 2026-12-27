package com.dailymarket.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.inventory.domain.InventorySettings;
import com.dailymarket.inventory.domain.ReservationStatus;
import com.dailymarket.inventory.domain.StockLevel;
import com.dailymarket.inventory.domain.StockReservation;
import com.dailymarket.inventory.repository.InventorySettingsRepository;
import com.dailymarket.inventory.repository.StockCommands;
import com.dailymarket.inventory.repository.StockCommands.Candidate;
import com.dailymarket.inventory.repository.StockLevelRepository;
import com.dailymarket.inventory.repository.StockReservationRepository;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.InventoryEvents.StockReservationFailedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderCreatedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderLine;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ReservationServiceTest {

    StockCommands commands = mock(StockCommands.class);
    StockReservationRepository reservations = mock(StockReservationRepository.class);
    StockLevelRepository levels = mock(StockLevelRepository.class);
    InventorySettingsRepository settings = mock(InventorySettingsRepository.class);
    StockChangePublisher publisher = mock(StockChangePublisher.class);
    OutboxPublisher outbox = mock(OutboxPublisher.class);
    Clock clock = Clock.fixed(Instant.parse("2026-11-28T02:00:00Z"), ZoneOffset.UTC);
    ReservationService service;

    @BeforeEach
    void setUp() {
        service = new ReservationService(commands, reservations, levels, settings, publisher, outbox, clock);
        when(settings.current()).thenReturn(new InventorySettings());
        when(publisher.before(any())).thenReturn(new StockChangePublisher.Before(Map.of()));
    }

    private static OrderLine pack(int lineNo, long productId, long variantId, int qty) {
        return new OrderLine(lineNo, productId, variantId, "p" + productId, "SKU", "Item", qty, false, null,
                BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.TEN, "similar", List.of());
    }

    private static OrderLine weighed(int lineNo, long productId, long variantId, int qty, int grams) {
        return new OrderLine(lineNo, productId, variantId, "p" + productId, "SKU", "Fish", qty, true, grams,
                BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.TEN, "similar", List.of());
    }

    private static OrderCreatedEvent order(OrderLine... lines) {
        return new OrderCreatedEvent(77L, UUID.randomUUID(), "DM-900077", 1L, "c-1", "fpx", null, null, null, List.of(lines), Instant.now());
    }

    @Test
    void reservesEveryLineAndRecordsHolds() {
        when(commands.candidates(3L, 4L)).thenReturn(List.of(new Candidate(30, 1, 1, 18)));
        when(commands.candidates(1L, null)).thenReturn(List.of(new Candidate(10, 1, 1, 6000), new Candidate(11, 2, 1, 3000)));
        when(commands.reserveLevel(anyLong(), anyInt())).thenReturn(true);

        boolean ok = service.reserve(order(pack(1, 3, 4, 2), weighed(2, 1, 1, 2, 1000)));

        assertThat(ok).isTrue();
        verify(commands).reserveLevel(30, 2);
        verify(commands).reserveLevel(10, 1000);   // weighed: grams from the pool (variant null)
        ArgumentCaptor<StockReservation> saved = ArgumentCaptor.forClass(StockReservation.class);
        verify(reservations, times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(StockReservation::getOrderItemId).containsExactly(77001L, 77002L);
        assertThat(saved.getAllValues()).allMatch(r -> r.getStatus() == ReservationStatus.HELD
                && r.getExpiresAt().toInstant().equals(Instant.parse("2026-11-28T02:15:00Z")));
        verify(outbox, never()).publish(any(), any(), eq(EventTypes.STOCK_RESERVATION_FAILED), any());
        verify(publisher).after(any(), any(), any());
    }

    @Test
    void triesTheNextStoreWhenTheFirstLosesTheRace() {
        when(commands.candidates(1L, null)).thenReturn(List.of(new Candidate(10, 1, 1, 600), new Candidate(11, 2, 1, 600)));
        when(commands.reserveLevel(10, 500)).thenReturn(false);
        when(commands.reserveLevel(11, 500)).thenReturn(true);
        assertThat(service.reserve(order(weighed(1, 1, 1, 1, 500)))).isTrue();
        verify(commands).reserveLevel(11, 500);
    }

    @Test
    void releasesWhatWasTakenWhenALineIsShort() {
        when(commands.candidates(3L, 4L)).thenReturn(List.of(new Candidate(30, 1, 1, 18)));
        when(commands.candidates(4L, 5L)).thenReturn(List.of(new Candidate(40, 2, 1, 1)));
        when(commands.reserveLevel(30, 2)).thenReturn(true);

        boolean ok = service.reserve(order(pack(1, 3, 4, 2), pack(2, 4, 5, 3)));

        assertThat(ok).isFalse();
        verify(commands).releaseLevel(30, 2);
        verify(reservations, never()).save(any());
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).publish(eq("order"), eq(77L), eq(EventTypes.STOCK_RESERVATION_FAILED), event.capture());
        StockReservationFailedEvent failed = (StockReservationFailedEvent) event.getValue();
        assertThat(failed.orderNumber()).isEqualTo("DM-900077");
        assertThat(failed.lines()).singleElement().satisfies(l -> {
            assertThat(l.productId()).isEqualTo(4L);
            assertThat(l.requested()).isEqualByComparingTo("3");
            assertThat(l.available()).isEqualByComparingTo("1");
        });
    }

    @Test
    void flashSaleItemsReserveABucketAndTheLevel() {
        when(commands.candidates(2L, 3L)).thenReturn(List.of(new Candidate(20, 1, 3, 15)));
        when(commands.reserveBucket(eq(20L), anyInt(), eq(2))).thenReturn(false, true);
        when(commands.reserveLevel(20, 2)).thenReturn(true);

        assertThat(service.reserve(order(pack(1, 2, 3, 2)))).isTrue();
        verify(commands, times(2)).reserveBucket(eq(20L), anyInt(), eq(2));
        ArgumentCaptor<StockReservation> saved = ArgumentCaptor.forClass(StockReservation.class);
        verify(reservations).save(saved.capture());
        assertThat(saved.getValue().getBucketNumber()).isNotNull();
    }

    @Test
    void duplicateOrderEventsDoNothing() {
        when(reservations.existsByOrderId(77L)).thenReturn(true);
        assertThat(service.reserve(order(pack(1, 3, 4, 2)))).isTrue();
        verify(commands, never()).reserveLevel(anyLong(), anyInt());
    }

    @Test
    void releaseGivesBackHeldAndReturnsCommittedStock() {
        StockReservation held = reservation(1L, 30L, 2, ReservationStatus.HELD, null);
        StockReservation sold = reservation(2L, 31L, 3, ReservationStatus.COMMITTED, (short) 1);
        when(reservations.lockByOrder(eq(77L), any())).thenReturn(List.of(held, sold));
        when(levels.findById(anyLong())).thenReturn(Optional.of(level(3L)));
        when(commands.addOnHand(31L, 3)).thenReturn(20);

        assertThat(service.release(77L, "DM-900077")).isEqualTo(2);

        verify(commands).releaseLevel(30L, 2);
        verify(commands).addOnHand(31L, 3);
        verify(commands).returnToBucket(31L, 1, 3);
        verify(commands).movement(31L, 3, 20, "return", "Order canceled", "DM-900077", null);
        assertThat(held.getStatus()).isEqualTo(ReservationStatus.RELEASED);
        assertThat(sold.getStatus()).isEqualTo(ReservationStatus.RELEASED);
    }

    @Test
    void commitTurnsHoldsIntoSales() {
        StockReservation held = reservation(1L, 30L, 2, ReservationStatus.HELD, null);
        when(reservations.lockByOrder(eq(77L), any())).thenReturn(List.of(held));
        when(levels.findById(30L)).thenReturn(Optional.of(level(3L)));
        when(commands.commitLevel(30L, 2)).thenReturn(16);

        assertThat(service.commit(77L, "DM-900077")).isEqualTo(1);
        verify(commands).movement(30L, -2, 16, "sale", "Order confirmed", "DM-900077", null);
        verify(commands, never()).commitBucket(anyLong(), anyInt(), anyInt());
        assertThat(held.getStatus()).isEqualTo(ReservationStatus.COMMITTED);
    }

    @Test
    void redistributeKeepsReservedAndSpreadsTheRest() {
        var buckets = List.of(new StockCommands.Bucket(0, 5, 2), new StockCommands.Bucket(1, 5, 0), new StockCommands.Bucket(2, 5, 1));
        assertThat(StockCommands.redistribute(buckets, 10)).containsExactly(5, 2, 3);   // free 7 → 3,2,2
        assertThat(StockCommands.redistribute(buckets, 10).stream().mapToInt(Integer::intValue).sum()).isEqualTo(10);
    }

    @Test
    void lineNeeds() {
        assertThat(ReservationService.need(pack(1, 3, 4, 2))).isEqualTo(2);
        assertThat(ReservationService.need(weighed(1, 1, 1, 2, 1000))).isEqualTo(1000);
        assertThat(ReservationService.stockVariant(weighed(1, 1, 1, 2, 1000))).isNull();
        assertThat(ReservationService.stockVariant(pack(1, 3, 4, 2))).isEqualTo(4L);
        verify(commands, never()).candidates(anyLong(), isNull());
    }

    private static StockReservation reservation(long id, long levelId, int qty, ReservationStatus status, Short bucket) {
        StockReservation r = new StockReservation();
        r.setId(id);
        r.setStockLevelId(levelId);
        r.setOrderId(77L);
        r.setQuantity(qty);
        r.setStatus(status);
        r.setBucketNumber(bucket);
        return r;
    }

    private static StockLevel level(long productId) {
        StockLevel l = new StockLevel();
        l.setProductId(productId);
        return l;
    }
}
