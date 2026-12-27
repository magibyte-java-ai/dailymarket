package com.dailymarket.payment.service;

import com.dailymarket.payment.client.OrderClient;
import com.dailymarket.payment.client.OrderView;
import com.dailymarket.payment.domain.PaymentBalance;
import com.dailymarket.payment.domain.PaymentIntent;
import com.dailymarket.payment.domain.ReferenceType;
import com.dailymarket.payment.domain.Refund;
import com.dailymarket.payment.domain.RefundDestination;
import com.dailymarket.payment.dto.PaymentDtos.PaymentByOrderView;
import com.dailymarket.payment.dto.PaymentDtos.RefundRecord;
import com.dailymarket.payment.dto.PaymentDtos.RefundRequest;
import com.dailymarket.payment.mapper.RefundMapper;
import com.dailymarket.payment.repository.PaymentBalanceRepository;
import com.dailymarket.payment.repository.PaymentIntentRepository;
import com.dailymarket.payment.repository.RefundRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.security.CurrentUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** admin.orders.refund (permission: orders), the internal payment view and refund totals. */
@Service
public class RefundService {

    public static final String PERMISSION = "orders";

    private final PaymentIntentRepository intents;
    private final RefundRepository refunds;
    private final MoneyMovements money;
    private final RefundMapper mapper;
    private final AdminAudit audit;
    private final PaymentBalanceRepository balances;
    private final OrderClient orders;

    public RefundService(PaymentIntentRepository intents, RefundRepository refunds, MoneyMovements money,
                         RefundMapper mapper, AdminAudit audit, PaymentBalanceRepository balances, OrderClient orders) {
        this.balances = balances;
        this.intents = intents;
        this.refunds = refunds;
        this.money = money;
        this.mapper = mapper;
        this.audit = audit;
        this.orders = orders;
    }

    /**
     * Staff refund (prototype issueRefund): never more than the order's final total (or total) minus earlier refunds
     * (422 OVER_REFUND "You can refund up to RM…"); store credit needs a registered customer (NO_ACCOUNT). The reason
     * is optional. Money to the original method is also limited by what the gateway collected (ledger trigger).
     */
    @Transactional
    public RefundRecord adminRefund(String orderNumber, RefundRequest req, CurrentUser staff) {
        if (!staff.can(PERMISSION)) throw ApiException.forbidden("You don't have access to orders.");
        PaymentIntent intent = intents.lockByOrderNumber(orderNumber)
                .orElseThrow(() -> ApiException.businessRule("NOT_REFUNDABLE", "Nothing was paid on order " + orderNumber + " yet."));
        OrderView order = orders.getOrder(intent.getOrderNumber());
        BigDecimal amount = req.amount().setScale(2, RoundingMode.HALF_UP);
        BigDecimal max = maxRefund(order.due(), refunds.totalForIntent(intent.getId()));
        if (amount.compareTo(max) > 0) {
            throw ApiException.businessRule("OVER_REFUND", "You can refund up to RM" + max.toPlainString() + ".");
        }
        RefundDestination to = RefundDestination.of(req.to());
        if (to == RefundDestination.WALLET && intent.getCustomerId() == null) {
            throw ApiException.businessRule("NO_ACCOUNT", "Store credit needs a registered account. Refund to the original payment instead.");
        }
        String reason = req.reason() == null ? "" : req.reason().trim();
        Refund refund = money.refund(intent, amount, to, reason, ReferenceType.MANUAL, null, staff.userId());
        intents.save(intent);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("refundNumber", refund.getRefundNumber());
        details.put("amount", refund.getAmount());
        details.put("to", to.dbValue());
        details.put("reason", reason);
        audit.record("order.refund", "order", intent.getOrderNumber(),
                "Refund RM" + refund.getAmount().toPlainString() + " on " + intent.getOrderNumber(), details);
        return mapper.toRecord(refund);
    }

    /** final total (or total) − earlier refunds, never below 0. */
    static BigDecimal maxRefund(BigDecimal due, BigDecimal refunded) {
        BigDecimal d = due == null ? BigDecimal.ZERO : due;
        BigDecimal r = refunded == null ? BigDecimal.ZERO : refunded;
        return d.subtract(r).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    @Transactional(readOnly = true)
    public PaymentByOrderView byOrder(Long orderId) {
        PaymentIntent intent = intents.findByOrderId(orderId).orElseThrow(() -> ApiException.notFound("payment for order", orderId));
        PaymentBalance b = balances.findByOrderId(orderId).orElseThrow(() -> ApiException.notFound("payment for order", orderId));
        Ledger l = money.ledger(intent);   // the view has no voided column
        return new PaymentByOrderView(b.getPaymentMethod().dbValue(), b.getStatus().dbValue(),
                Ledger.money(b.getAuthorizedAmount()), Ledger.money(b.getCollectedAmount()), l.voided(), Ledger.money(b.getRefundedAmount()),
                refunds.findByPaymentIntentIdOrderByCreatedAtAscIdAsc(intent.getId()).stream().map(mapper::toItem).toList());
    }

    /** {orderId: refunded} for the given orders (orders without refunds are left out). */
    @Transactional(readOnly = true)
    public Map<String, BigDecimal> refundTotals(Collection<Long> orderIds) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        if (orderIds == null || orderIds.isEmpty()) return out;
        for (Object[] r : refunds.totalsByOrder(orderIds)) {
            out.put(String.valueOf(r[0]), new BigDecimal(r[1].toString()).setScale(2, RoundingMode.HALF_UP));
        }
        return out;
    }
}
