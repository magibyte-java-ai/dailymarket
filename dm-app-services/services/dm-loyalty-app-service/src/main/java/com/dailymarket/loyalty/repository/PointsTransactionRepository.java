package com.dailymarket.loyalty.repository;

import com.dailymarket.loyalty.domain.PointsTransaction;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PointsTransactionRepository extends JpaRepository<PointsTransaction, Long> {

    /**
     * The whole ledger, newest first. LedgerMapper#toPointsView folds the pending-bucket bookkeeping (a −pending row is
     * always newer than the +pending row it settles, so it is never cut off by the page while its partner is shown).
     */
    @Query("""
            select t from PointsTransaction t
             where t.customerId = :customerId
             order by t.createdAt desc, t.id desc
            """)
    List<PointsTransaction> history(@Param("customerId") Long customerId, Pageable page);
}
