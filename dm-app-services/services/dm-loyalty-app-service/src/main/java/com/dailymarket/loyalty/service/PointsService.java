package com.dailymarket.loyalty.service;

import com.dailymarket.loyalty.domain.LoyaltySettings;
import com.dailymarket.loyalty.domain.PointsBalance;
import com.dailymarket.loyalty.dto.LoyaltyDtos.Balances;
import com.dailymarket.loyalty.dto.LoyaltyDtos.PointsRules;
import com.dailymarket.loyalty.dto.LoyaltyDtos.PointsView;
import com.dailymarket.loyalty.mapper.LedgerMapper;
import com.dailymarket.loyalty.repository.PointsBalanceRepository;
import com.dailymarket.loyalty.repository.PointsTransactionRepository;
import com.dailymarket.loyalty.repository.WalletAccountRepository;
import com.dailymarket.loyalty.repository.WalletBalanceRepository;
import com.dailymarket.loyalty.domain.WalletAccount;
import com.dailymarket.loyalty.domain.WalletBalance;
import java.math.BigDecimal;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** points.get and the internal balances API (from the wallet_balances / points_balances views). */
@Service
public class PointsService {

    private final PointsBalanceRepository pointsBalances;
    private final WalletBalanceRepository walletBalances;
    private final WalletAccountRepository walletAccounts;
    private final PointsTransactionRepository txns;
    private final SettingsService settings;
    private final LedgerMapper mapper;

    public PointsService(PointsBalanceRepository pointsBalances, WalletBalanceRepository walletBalances,
                         WalletAccountRepository walletAccounts, PointsTransactionRepository txns,
                         SettingsService settings, LedgerMapper mapper) {
        this.pointsBalances = pointsBalances;
        this.walletBalances = walletBalances;
        this.walletAccounts = walletAccounts;
        this.txns = txns;
        this.settings = settings;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public PointsView get(Long customerId) {
        return get(customerId, WalletService.HISTORY);
    }

    @Transactional(readOnly = true)
    public PointsView get(Long customerId, int limit) {
        LoyaltySettings s = settings.current();
        PointsBalance b = pointsBalances.findById(customerId).orElse(null);
        int available = b == null ? 0 : b.getAvailablePoints().intValue();
        int pending = b == null ? 0 : b.getPendingPoints().intValue();
        return new PointsView(available, pending, s.valueOf(available), b == null ? "member" : b.getTier(),
                new PointsRules(s.getPointsEarnedPerRinggit(), s.getPointsPerRinggitRedeemed(), s.getMinPointsToRedeem(), s.maxRedeemRatio()),
                mapper.toPointsView(txns.history(customerId, PageRequest.of(0, Math.max(1, limit)))));
    }

    /**
     * walletBalance is what checkout may spend: 0 while the wallet is frozen (the trigger would refuse the spend).
     * Unknown customers get zeros rather than 404, so checkout never breaks on a missing account.
     */
    @Transactional(readOnly = true)
    public Balances balances(Long customerId) {
        LoyaltySettings s = settings.current();
        boolean frozen = walletAccounts.findById(customerId).map(WalletAccount::isFrozen).orElse(false);
        BigDecimal wallet = frozen ? BigDecimal.ZERO.setScale(2)
                : walletBalances.findById(customerId).map(WalletBalance::getBalance).orElse(BigDecimal.ZERO.setScale(2));
        int points = pointsBalances.findById(customerId).map(p -> p.getAvailablePoints().intValue()).orElse(0);
        return new Balances(wallet, points, s.pointValue(), s.getMinPointsToRedeem(), s.maxRedeemRatio());
    }
}
