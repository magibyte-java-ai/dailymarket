package com.dailymarket.inventory.repository;

import com.dailymarket.inventory.domain.ReservationStatus;
import com.dailymarket.inventory.domain.StockReservation;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface StockReservationRepository extends JpaRepository<StockReservation, Long> {

    boolean existsByOrderId(Long orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from StockReservation r where r.orderId = :orderId and r.status in :statuses order by r.id")
    List<StockReservation> lockByOrder(Long orderId, Collection<ReservationStatus> statuses);

    /** Expired holds, locked so that two pods never release the same row. */
    @Query(value = """
            SELECT * FROM stock_reservations WHERE status = 'held' AND expires_at < now()
             ORDER BY expires_at LIMIT :limit FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<StockReservation> lockExpired(int limit);
}
