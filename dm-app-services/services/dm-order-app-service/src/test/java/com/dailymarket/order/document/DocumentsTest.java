package com.dailymarket.order.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.order.domain.Order;
import com.dailymarket.order.domain.OrderDocument;
import com.dailymarket.order.dto.OrderDtos.ContactView;
import com.dailymarket.order.dto.OrderDtos.DocumentLink;
import com.dailymarket.order.dto.OrderDtos.OrderItemView;
import com.dailymarket.order.dto.OrderDtos.OrderView;
import com.dailymarket.order.dto.OrderDtos.PaymentInfo;
import com.dailymarket.order.dto.OrderDtos.RefundView;
import com.dailymarket.order.dto.OrderDtos.TotalsView;
import com.dailymarket.order.repository.OrderDocumentRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** OpenPDF receipts / packing slips and the signed local storage links. */
class DocumentsTest {

    @TempDir Path dir;
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-28T02:00:00Z"), ZoneOffset.UTC);

    private static OrderView order() {
        OrderItemView item = new OrderItemView("wild-grouper", "Wild Grouper", null, "500 g", "Fillet", List.of("Vacuum Pack"), 1,
                new BigDecimal("39.00"), new BigDecimal("6.00"), new BigDecimal("45.00"), true, 500, 480, "similar", "as-ordered",
                null, new BigDecimal("43.20"), false);
        return OrderView.builder().id("DM-12345678").createdAt(OffsetDateTime.parse("2026-11-28T10:00:00+08:00"))
                .payment(new PaymentInfo("paid", "iPay88 · Online Banking (FPX) · Maybank2u", null))
                .contact(new ContactView("John Daily", "john@example.com", "0102486720"))
                .items(List.of(item))
                .totals(TotalsView.builder().subtotal(new BigDecimal("45.00")).shipping(new BigDecimal("8.00")).total(new BigDecimal("53.00")).build())
                .finalTotal(new BigDecimal("51.20"))
                .refunds(List.of(new RefundView("RF-1", new BigDecimal("1.80"), "original", null, null, "completed")))
                .build();
    }

    @Test
    void receiptAndPackingSlipArePdfs() {
        PdfDocuments pdf = new PdfDocuments();
        byte[] receipt = pdf.receipt(order());
        byte[] slip = pdf.packingSlip(order());
        assertThat(new String(receipt, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        assertThat(new String(slip, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        assertThat(receipt.length).isGreaterThan(800);
        assertThat(PdfDocuments.itemDetail(order().items().getFirst())).isEqualTo("500 g · Fillet · Vacuum Pack · weighed 480 g");
    }

    @Test
    void localLinksAreSignedAndExpire() {
        DocumentProperties props = new DocumentProperties("local", dir.toString(), "http://localhost:8080/v1/", "secret", 60, null);
        LocalDocumentStorage storage = new LocalDocumentStorage(props, clock);
        storage.put("receipts/DM-12345678.pdf", "%PDF-1.4".getBytes(StandardCharsets.US_ASCII), "application/pdf");

        String url = storage.url("receipts/DM-12345678.pdf", Duration.ofMinutes(60));
        assertThat(url).startsWith("http://localhost:8080/v1/documents/receipts/DM-12345678.pdf?expires=");
        long expires = Long.parseLong(url.replaceAll(".*expires=(\\d+).*", "$1"));
        String sig = url.replaceAll(".*sig=", "");

        assertThat(storage.read("receipts/DM-12345678.pdf", expires, sig)).isPresent();
        assertThat(storage.read("receipts/DM-12345678.pdf", expires, (sig.charAt(0) == '0' ? "1" : "0") + sig.substring(1))).isEmpty();
        assertThat(storage.read("receipts/DM-87654321.pdf", expires, sig)).isEmpty();
        assertThat(storage.read("receipts/DM-12345678.pdf", 1, storage.sign("receipts/DM-12345678.pdf", 1))).isEmpty();   // expired
        assertThat(LocalDocumentStorage.validKey("receipts/../../etc/passwd")).isFalse();
    }

    @Test
    void serviceRegistersTheDocumentAndReturnsAShortLivedLink() {
        OrderDocumentRepository repo = mock(OrderDocumentRepository.class);
        when(repo.findByOrderIdAndDocumentType(7L, "receipt")).thenReturn(Optional.empty());
        when(repo.save(any())).thenAnswer(a -> a.getArgument(0));
        DocumentProperties props = new DocumentProperties("local", dir.toString(), null, "secret", 30, null);
        DocumentService service = new DocumentService(repo, new LocalDocumentStorage(props, clock), new PdfDocuments(), props, clock);
        Order o = new Order();
        o.setId(7L);
        o.setOrderNumber("DM-12345678");

        DocumentLink link = service.receipt(o, order());

        assertThat(link.url()).contains("/documents/receipts/DM-12345678.pdf?expires=");
        assertThat(link.expiresAt()).isEqualTo(OffsetDateTime.parse("2026-11-28T02:30:00Z"));
        assertThat(dir.resolve("receipts").resolve("DM-12345678.pdf")).exists();
        verify(repo).save(argThat((OrderDocument d) -> "receipts/DM-12345678.pdf".equals(d.getStorageKey())));
    }
}
