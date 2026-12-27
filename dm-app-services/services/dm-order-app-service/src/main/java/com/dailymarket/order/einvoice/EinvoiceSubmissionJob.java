package com.dailymarket.order.einvoice;

import com.dailymarket.order.domain.EinvoiceRequest;
import com.dailymarket.order.domain.Order;
import com.dailymarket.order.domain.OrderItem;
import com.dailymarket.order.einvoice.EinvoiceGateway.DocumentStatus;
import com.dailymarket.order.einvoice.EinvoiceGateway.Submission;
import com.dailymarket.order.repository.EinvoiceRequestRepository;
import com.dailymarket.order.repository.OrderItemRepository;
import com.dailymarket.order.repository.OrderRepository;
import com.dailymarket.order.service.PiiCipher;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * When MyInvois is enabled: submits requested e-Invoices of delivered orders, then polls submitted ones until LHDN
 * validates them (issued, UIN = the document UUID, QR link) or rejects them (rejected, last_error). Each request is
 * handled in its own transaction; staff can still mark one issued by hand.
 */
public class EinvoiceSubmissionJob {

    private static final Logger log = LoggerFactory.getLogger(EinvoiceSubmissionJob.class);
    static final int MAX_ATTEMPTS = 5;

    private final EinvoiceRequestRepository einvoices;
    private final OrderRepository orders;
    private final OrderItemRepository items;
    private final EinvoiceGateway gateway;
    private final PiiCipher cipher;
    private final MyInvoisProperties props;
    private final TransactionTemplate tx;
    private final Clock clock;

    public EinvoiceSubmissionJob(EinvoiceRequestRepository einvoices, OrderRepository orders, OrderItemRepository items,
                                 EinvoiceGateway gateway, PiiCipher cipher, MyInvoisProperties props, TransactionTemplate tx, Clock clock) {
        this.einvoices = einvoices;
        this.orders = orders;
        this.items = items;
        this.gateway = gateway;
        this.cipher = cipher;
        this.props = props;
        this.tx = tx;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "${dm.order.myinvois.poll-delay-ms:300000}", fixedDelayString = "${dm.order.myinvois.poll-delay-ms:300000}")
    public void run() {
        for (EinvoiceRequest e : einvoices.findReadyToSubmit(MAX_ATTEMPTS, 20)) {
            safely(e.getId(), this::submit);
        }
        for (EinvoiceRequest e : einvoices.findTop50ByStatusOrderByUpdatedAtAsc("submitted")) {
            safely(e.getId(), this::poll);
        }
    }

    private void safely(Long id, java.util.function.Consumer<EinvoiceRequest> step) {
        try {
            tx.executeWithoutResult(s -> einvoices.findById(id).ifPresent(step));
        } catch (RuntimeException ex) {
            log.warn("MyInvois step failed for e-Invoice request {}: {}", id, ex.toString());
        }
    }

    void submit(EinvoiceRequest e) {
        if (!"requested".equals(e.getStatus())) return;
        Order o = orders.findById(e.getOrderId()).orElseThrow();
        List<OrderItem> lines = items.findByOrderIdOrderByLineNumber(o.getId());
        UblInvoiceBuilder.Invoice inv = new UblInvoiceBuilder.Invoice(o.getOrderNumber(), OffsetDateTime.now(clock),
                new UblInvoiceBuilder.Buyer(e.getBuyerName(), cipher.decrypt(e.getTinEncrypted()), cipher.decrypt(e.getIdNumberEncrypted()),
                        e.getBuyerEmail(), e.getBillingAddress(), o.getContactPhone()),
                lines.stream().map(i -> new UblInvoiceBuilder.Line(i.getProductName() + " (" + i.getVariantLabel() + ")", i.getQuantity(),
                        i.getFinalLineTotal() != null ? i.getFinalLineTotal() : i.getLineTotal(), i.getTaxAmount())).toList(),
                o.amountDue(), o.getSstAmount(),
                o.getCouponDiscount().add(o.getPromotionDiscount()).add(o.getPointsDiscount()).add(o.getWalletAmount()),
                o.getShippingFee().subtract(o.getShippingDiscount()).max(BigDecimal.ZERO));
        e.setAttempts((short) (e.getAttempts() + 1));
        Submission s = gateway.submit(o.getOrderNumber(), UblInvoiceBuilder.build(inv, props));
        if (s.accepted()) {
            e.setStatus("submitted");
            e.setUin(s.uuid());
            e.setLastError(null);
        } else {
            e.setLastError(trim(s.error()));
            if (e.getAttempts() >= MAX_ATTEMPTS) e.setStatus("rejected");
        }
        log.info("MyInvois submission for {}: {}", o.getOrderNumber(), s.accepted() ? "accepted " + s.uuid() : "refused " + s.error());
    }

    void poll(EinvoiceRequest e) {
        if (!"submitted".equals(e.getStatus()) || e.getUin() == null) return;
        DocumentStatus st = gateway.status(e.getUin());
        if (st.valid()) {
            e.setStatus("issued");
            e.setIssuedAt(OffsetDateTime.now(clock));
            e.setQrUrl(st.link());
            e.setLastError(null);
        } else if (st.finalFailure()) {
            e.setStatus("rejected");
            e.setLastError(trim(st.error() == null ? st.status() : st.error()));
            e.setUin(null);
        }
    }

    private static String trim(String s) {
        return s == null ? null : s.length() > 1000 ? s.substring(0, 1000) : s;
    }
}
