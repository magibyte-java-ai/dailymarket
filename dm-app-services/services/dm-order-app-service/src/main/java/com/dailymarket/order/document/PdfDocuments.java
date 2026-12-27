package com.dailymarket.order.document;

import com.dailymarket.order.dto.OrderDtos.AddressView;
import com.dailymarket.order.dto.OrderDtos.FulfilmentView;
import com.dailymarket.order.dto.OrderDtos.OrderItemView;
import com.dailymarket.order.dto.OrderDtos.OrderView;
import com.dailymarket.order.dto.OrderDtos.RefundView;
import com.dailymarket.order.dto.OrderDtos.TotalsView;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

/**
 * Receipt / tax invoice and packing slip as PDF (OpenPDF), laid out like the prototype's printable receipt
 * (mocks orders.ts receiptHtml): seller block, order line, items with weights and substitutions, totals, refunds.
 */
@Component
public class PdfDocuments {

    private static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a");
    private static final Font TITLE = new Font(Font.HELVETICA, 16, Font.BOLD);
    private static final Font H2 = new Font(Font.HELVETICA, 12, Font.BOLD);
    private static final Font BODY = new Font(Font.HELVETICA, 10);
    private static final Font BOLD = new Font(Font.HELVETICA, 10, Font.BOLD);
    private static final Font MUTED = new Font(Font.HELVETICA, 8, Font.NORMAL, new java.awt.Color(120, 113, 108));
    private static final String SELLER = "SST No. W10-1808-32000123 · D-G-08, 10 Ara Damansara, 47301 Petaling Jaya · hello@dailymarket.com.my";

    public byte[] receipt(OrderView o) {
        return render(doc -> {
            header(doc, "Receipt / tax invoice " + o.id());
            doc.add(new Paragraph("Ordered " + when(o) + " · " + nz(o.payment() == null ? null : o.payment().method())
                    + " · " + nz(o.payment() == null ? null : o.payment().status()), MUTED));
            doc.add(new Paragraph(o.contact() == null ? "" : nz(o.contact().fullName()), BODY));
            String addr = address(o.fulfilment());
            if (!addr.isEmpty()) doc.add(new Paragraph(addr, BODY));

            PdfPTable items = table(new float[] {6, 1, 2});
            headerRow(items, "Item", "Qty", "Amount");
            for (OrderItemView i : o.items()) {
                PdfPCell name = cell(new Phrase());
                name.addElement(new Paragraph(i.name(), BODY));
                name.addElement(new Paragraph(itemDetail(i), MUTED));
                items.addCell(name);
                items.addCell(right(String.valueOf(i.qty()), BODY));
                items.addCell(right(rm(i.finalTotal() != null ? i.finalTotal() : i.lineTotal()), BODY));
            }
            doc.add(items);

            TotalsView t = o.totals();
            PdfPTable totals = table(new float[] {7, 2});
            row(totals, "Subtotal", rm(t.subtotal()), false);
            if (pos(t.discount())) row(totals, "Discount" + (o.coupon() == null ? "" : " (" + o.coupon() + ")"), "-" + rm(t.discount()), false);
            if (pos(t.promoTotal())) row(totals, "Automatic savings", "-" + rm(t.promoTotal()), false);
            row(totals, "Delivery", pos(t.shipping()) ? rm(t.shipping()) : "Free", false);
            if (pos(t.sst())) row(totals, "SST " + (t.taxRate() == null ? 5 : t.taxRate().movePointRight(2).intValue()) + "%", rm(t.sst()), false);
            if (pos(t.pointsAmount())) row(totals, "Points (" + t.pointsUsed() + ")", "-" + rm(t.pointsAmount()), false);
            if (pos(t.walletAmount())) row(totals, "Wallet", "-" + rm(t.walletAmount()), false);
            row(totals, "Total", rm(t.total()), true);
            if (o.finalTotal() != null && o.finalTotal().compareTo(t.total()) != 0) row(totals, "Final after weighing", rm(o.finalTotal()), true);
            for (RefundView r : o.refunds() == null ? List.<RefundView>of() : o.refunds()) row(totals, "Refund " + nz(r.id()), "-" + rm(r.amount()), false);
            doc.add(totals);

            if (o.einvoice() != null && "issued".equals(o.einvoice().status())) {
                doc.add(new Paragraph("e-Invoice " + nz(o.einvoice().uin()) + " issued to " + nz(o.einvoice().name())
                        + " (TIN " + nz(o.einvoice().tin()) + ").", MUTED));
            }
            doc.add(new Paragraph("Thank you for shopping with DailyMarket. Fresh food can't be returned, but report any problem "
                    + "within 3 days of delivery from My Orders.", MUTED));
        });
    }

    public byte[] packingSlip(OrderView o) {
        return render(doc -> {
            header(doc, "Packing slip " + o.id());
            FulfilmentView f = o.fulfilment();
            String how = f == null ? "" : ("pickup".equals(f.type()) ? "Self Pickup" + (f.store() == null ? "" : " @ " + nz(f.store().name()))
                    : "Delivery (" + f.method() + ")") + (f.date() == null ? "" : " · " + f.date()) + (f.slot() == null ? "" : " · " + f.slot());
            doc.add(new Paragraph(how, BOLD));
            doc.add(new Paragraph(o.contact() == null ? "" : o.contact().fullName() + " · " + o.contact().phone(), BODY));
            String addr = address(f);
            if (!addr.isEmpty()) doc.add(new Paragraph(addr, BODY));
            if (f != null && f.handling() != null && !f.handling().isEmpty()) doc.add(new Paragraph("Handling: " + String.join(", ", f.handling()), BOLD));
            if (f != null && f.note() != null && !f.note().isBlank()) doc.add(new Paragraph("Note: " + f.note(), BODY));

            PdfPTable items = table(new float[] {1, 6, 1, 2, 2});
            headerRow(items, "#", "Item", "Qty", "Est. weight", "If unavailable");
            int n = 0;
            for (OrderItemView i : o.items()) {
                items.addCell(cell(new Phrase(String.valueOf(n++), BODY)));
                PdfPCell name = cell(new Phrase());
                name.addElement(new Paragraph(i.name(), BODY));
                name.addElement(new Paragraph(itemDetail(i), MUTED));
                items.addCell(name);
                items.addCell(right(String.valueOf(i.qty()), BODY));
                items.addCell(right(i.estGrams() == null ? "-" : i.estGrams() + " g", BODY));
                items.addCell(cell(new Phrase(substitution(i.substitution()), BODY)));
            }
            doc.add(items);
            if (o.hold() != null && o.hold().signum() > 0) {
                doc.add(new Paragraph("Items sold by weight: up to " + rm(o.hold()) + " is held for weight differences.", MUTED));
            }
        });
    }

    // ------------------------------------------------------------------ helpers

    private interface Body {
        void write(Document doc) throws Exception;
    }

    private static byte[] render(Body body) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 40, 40, 40, 40);
        try {
            PdfWriter.getInstance(doc, out);
            doc.open();
            body.write(doc);
        } catch (Exception e) {
            throw new IllegalStateException("Could not render the PDF", e);
        } finally {
            if (doc.isOpen()) doc.close();
        }
        return out.toByteArray();
    }

    private static void header(Document doc, String title) throws Exception {
        doc.add(new Paragraph("DailyMarket Sdn Bhd", TITLE));
        doc.add(new Paragraph(SELLER, MUTED));
        Paragraph h = new Paragraph(title, H2);
        h.setSpacingBefore(8);
        h.setSpacingAfter(4);
        doc.add(h);
    }

    private static PdfPTable table(float[] widths) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        t.setSpacingBefore(10);
        return t;
    }

    private static void headerRow(PdfPTable t, String... titles) {
        for (int i = 0; i < titles.length; i++) {
            PdfPCell c = cell(new Phrase(titles[i], BOLD));
            if (i > 0 && !"If unavailable".equals(titles[i]) && !"Item".equals(titles[i])) c.setHorizontalAlignment(Element.ALIGN_RIGHT);
            t.addCell(c);
        }
    }

    private static void row(PdfPTable t, String label, String value, boolean strong) {
        t.addCell(cell(new Phrase(label, strong ? BOLD : BODY)));
        t.addCell(right(value, strong ? BOLD : BODY));
    }

    private static PdfPCell cell(Phrase p) {
        PdfPCell c = new PdfPCell(p);
        c.setBorder(Rectangle.BOTTOM);
        c.setBorderColor(new java.awt.Color(231, 229, 228));
        c.setPadding(4);
        return c;
    }

    private static PdfPCell right(String text, Font font) {
        PdfPCell c = cell(new Phrase(text, font));
        c.setHorizontalAlignment(Element.ALIGN_RIGHT);
        return c;
    }

    static String itemDetail(OrderItemView i) {
        List<String> parts = new ArrayList<>();
        parts.add(nz(i.variant()));
        if (i.cut() != null) parts.add(i.cut());
        if (i.addons() != null && !i.addons().isEmpty()) parts.add(String.join(", ", i.addons()));
        if (i.actualGrams() != null) parts.add("weighed " + i.actualGrams() + " g");
        if ("substituted".equals(i.outcome())) parts.add("replaced with " + nz(i.substituteName()));
        else if ("unavailable".equals(i.outcome())) parts.add("unavailable, refunded");
        return String.join(" · ", parts.stream().filter(s -> !s.isBlank()).toList());
    }

    private static String substitution(String s) {
        return switch (s == null ? "" : s) {
            case "call" -> "Call me";
            case "refund" -> "Refund";
            default -> "Similar item";
        };
    }

    private static String address(FulfilmentView f) {
        if (f == null) return "";
        if (f.address() != null) {
            AddressView a = f.address();
            return String.join(", ", java.util.stream.Stream.of(a.line1(), a.line2(), a.postcode(), a.city(), a.state())
                    .filter(Objects::nonNull).filter(s -> !s.isBlank()).toList());
        }
        if (f.store() != null) return nz(f.store().name()) + (f.store().address() == null ? "" : ", " + f.store().address());
        return "";
    }

    private static String when(OrderView o) {
        return o.createdAt() == null ? "" : o.createdAt().atZoneSameInstant(KL).format(WHEN);
    }

    static String rm(BigDecimal v) {
        return "RM" + (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static boolean pos(BigDecimal v) {
        return v != null && v.signum() > 0;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
