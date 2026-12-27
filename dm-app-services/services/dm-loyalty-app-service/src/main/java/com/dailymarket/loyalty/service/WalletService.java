package com.dailymarket.loyalty.service;

import com.dailymarket.loyalty.domain.WalletAccount;
import com.dailymarket.loyalty.domain.WalletBalance;
import com.dailymarket.loyalty.domain.WalletTxnType;
import com.dailymarket.loyalty.dto.LoyaltyDtos.WalletAdjustRequest;
import com.dailymarket.loyalty.dto.LoyaltyDtos.WalletAdjustResponse;
import com.dailymarket.loyalty.dto.LoyaltyDtos.WalletTxn;
import com.dailymarket.loyalty.dto.LoyaltyDtos.WalletView;
import com.dailymarket.loyalty.mapper.LedgerMapper;
import com.dailymarket.loyalty.repository.LedgerRepository;
import com.dailymarket.loyalty.repository.WalletAccountRepository;
import com.dailymarket.loyalty.repository.WalletBalanceRepository;
import com.dailymarket.loyalty.repository.WalletTransactionRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.security.CurrentUser;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** wallet.get and admin.customers.wallet. Overdraft and frozen-wallet rules are the ledger trigger's. */
@Service
public class WalletService {

    static final int HISTORY = 100;

    private final WalletAccountRepository accounts;
    private final WalletBalanceRepository balances;
    private final WalletTransactionRepository txns;
    private final LedgerRepository ledgerRepo;
    private final LedgerService ledger;
    private final LedgerMapper mapper;
    private final AdminAudit audit;

    public WalletService(WalletAccountRepository accounts, WalletBalanceRepository balances, WalletTransactionRepository txns,
                         LedgerRepository ledgerRepo, LedgerService ledger, LedgerMapper mapper, AdminAudit audit) {
        this.accounts = accounts;
        this.balances = balances;
        this.txns = txns;
        this.ledgerRepo = ledgerRepo;
        this.ledger = ledger;
        this.mapper = mapper;
        this.audit = audit;
    }

    /** A customer without an account yet (USER_REGISTERED not processed) sees an empty wallet. */
    @Transactional(readOnly = true)
    public WalletView get(Long customerId) {
        return get(customerId, HISTORY);
    }

    @Transactional(readOnly = true)
    public WalletView get(Long customerId, int limit) {
        BigDecimal balance = balances.findById(customerId).map(WalletBalance::getBalance).orElse(BigDecimal.ZERO.setScale(2));
        boolean frozen = accounts.findById(customerId).map(WalletAccount::isFrozen).orElse(false);
        return new WalletView(balance, "MYR", frozen,
                txns.findByCustomerIdOrderByCreatedAtDescIdDesc(customerId, PageRequest.of(0, Math.max(1, limit))).stream()
                        .map(mapper::toView).toList());
    }

    /**
     * Staff credit (amount &gt; 0) or debit (amount &lt; 0) with a reason the customer sees. The Idempotency-Key (when
     * sent) becomes the ledger reference, so a retried request can never book twice even past the platform's replay.
     */
    @Transactional
    public WalletAdjustResponse adjust(String externalId, WalletAdjustRequest req, CurrentUser staff, String idempotencyKey) {
        Long customerId = CustomerIds.parse(externalId);
        // same order of checks as the reference API: amount, then the reason, then the customer
        if (req.amount().signum() == 0) throw ApiException.validation("amount", "Enter an amount");
        if (req.note() == null || req.note().isBlank()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "REASON_REQUIRED", "Add the reason the customer will see.",
                    Map.of("note", "Add the reason the customer will see."));
        }
        if (!ledgerRepo.walletExists(customerId)) throw ApiException.notFound("customer", externalId);
        BigDecimal amount = req.amount().setScale(2);
        WalletTxnType type = amount.signum() > 0 ? WalletTxnType.CREDIT : WalletTxnType.DEBIT;
        String reference = idempotencyKey != null && !idempotencyKey.isBlank()
                ? "idem-" + idempotencyKey.strip() : "adj-" + UUID.randomUUID();
        if (reference.length() > 200) reference = reference.substring(0, 200);
        var change = ledger.wallet(customerId, type, amount, req.note().strip(), LedgerService.REF_STAFF, reference, staff.requireUserId())
                .orElseThrow(() -> ApiException.conflict("ALREADY_APPLIED", "This adjustment was already applied"));
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("amount", amount);
        details.put("note", req.note().strip());
        details.put("balance", change.balance());
        audit.record(amount.signum() > 0 ? "wallet.credit" : "wallet.debit", "customer", CustomerIds.format(customerId),
                "Wallet " + (amount.signum() > 0 ? "+" : "−") + "RM" + amount.abs().toPlainString() + " for " + CustomerIds.format(customerId),
                details);
        WalletTxn txn = new WalletTxn(change.entry().publicId().toString(), type.dbValue(), amount, req.note().strip(), change.entry().createdAt());
        return new WalletAdjustResponse(change.balance(), txn, true);
    }
}
