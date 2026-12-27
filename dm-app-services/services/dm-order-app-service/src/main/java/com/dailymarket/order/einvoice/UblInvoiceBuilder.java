package com.dailymarket.order.einvoice;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A MyInvois invoice (type 01, version 1.0: no digital signature) in UBL 2.1 JSON notation: every value is
 * {@code [{"_": value, attr...}]}. Covers the mandatory parties, totals, tax (SST or exempt) and one line per order item.
 */
public final class UblInvoiceBuilder {

    private static final ObjectMapper JSON = new ObjectMapper();

    private UblInvoiceBuilder() {}

    public record Buyer(String name, String tin, String idNo, String email, String address, String phone) {}

    public record Line(String description, int quantity, BigDecimal amount, BigDecimal tax) {}

    public record Invoice(String number, OffsetDateTime issuedAt, Buyer buyer, List<Line> lines, BigDecimal total,
                          BigDecimal tax, BigDecimal discount, BigDecimal shipping) {}

    public static String build(Invoice inv, MyInvoisProperties seller) {
        OffsetDateTime at = inv.issuedAt().withOffsetSameInstant(ZoneOffset.UTC);
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("ID", v(inv.number()));
        d.put("IssueDate", v(at.format(DateTimeFormatter.ISO_LOCAL_DATE)));
        d.put("IssueTime", v(at.format(DateTimeFormatter.ofPattern("HH:mm:ss")) + "Z"));
        d.put("InvoiceTypeCode", List.of(Map.of("_", "01", "listVersionID", "1.0")));
        d.put("DocumentCurrencyCode", v("MYR"));
        d.put("TaxCurrencyCode", v("MYR"));
        d.put("AccountingSupplierParty", List.of(Map.of("Party", List.of(party(
                seller.sellerName(), seller.sellerTin(), "BRN", seller.sellerBrn(), seller.sellerEmail(), seller.sellerPhone(),
                seller.sellerAddress(), seller.sellerCity(), seller.sellerPostcode(), seller.sellerStateCode(),
                Map.of("IndustryClassificationCode", List.of(Map.of("_", seller.sellerMsic(), "name", "Retail sale in non-specialised stores"))),
                seller.sellerSst())))));
        Buyer b = inv.buyer();
        String scheme = b.tin() != null && b.tin().toUpperCase().startsWith("C") ? "BRN" : "NRIC";
        d.put("AccountingCustomerParty", List.of(Map.of("Party", List.of(party(
                b.name(), b.tin(), scheme, b.idNo() == null || b.idNo().isBlank() ? "NA" : b.idNo(), b.email(),
                b.phone() == null || b.phone().isBlank() ? "NA" : b.phone(), b.address() == null || b.address().isBlank() ? "NA" : b.address(),
                "NA", null, "17", Map.of(), "NA")))));
        if (inv.discount() != null && inv.discount().signum() > 0) {
            d.put("AllowanceCharge", List.of(Map.of("ChargeIndicator", v(false), "AllowanceChargeReason", v("Discount"),
                    "Amount", money(inv.discount()))));
        }
        BigDecimal tax = nz(inv.tax());
        BigDecimal exclusive = nz(inv.total()).subtract(tax);
        d.put("TaxTotal", List.of(Map.of("TaxAmount", money(tax), "TaxSubtotal", List.of(Map.of(
                "TaxableAmount", money(exclusive), "TaxAmount", money(tax),
                "TaxCategory", List.of(Map.of("ID", v(tax.signum() > 0 ? "02" : "E"),
                        "TaxScheme", List.of(Map.of("ID", List.of(Map.of("_", "OTH", "schemeID", "UN/ECE 5153", "schemeAgencyID", "6")))))))))));
        d.put("LegalMonetaryTotal", List.of(Map.of(
                "TaxExclusiveAmount", money(exclusive), "TaxInclusiveAmount", money(inv.total()),
                "PayableAmount", money(inv.total()))));
        List<Object> lines = new ArrayList<>();
        int n = 1;
        for (Line l : inv.lines()) {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("ID", v(String.valueOf(n++)));
            line.put("InvoicedQuantity", List.of(Map.of("_", l.quantity(), "unitCode", "C62")));
            line.put("LineExtensionAmount", money(l.amount()));
            line.put("TaxTotal", List.of(Map.of("TaxAmount", money(nz(l.tax())))));
            line.put("Item", List.of(Map.of("Description", v(l.description()),
                    "CommodityClassification", List.of(Map.of("ItemClassificationCode", List.of(Map.of("_", "022", "listID", "CLASS")))))));
            BigDecimal unit = l.quantity() == 0 ? nz(l.amount()) : nz(l.amount()).divide(BigDecimal.valueOf(l.quantity()), 2, RoundingMode.HALF_UP);
            line.put("Price", List.of(Map.of("PriceAmount", money(unit))));
            line.put("ItemPriceExtension", List.of(Map.of("Amount", money(l.amount()))));
            lines.add(line);
        }
        if (inv.shipping() != null && inv.shipping().signum() > 0) {
            lines.add(Map.of("ID", v(String.valueOf(n)), "InvoicedQuantity", List.of(Map.of("_", 1, "unitCode", "C62")),
                    "LineExtensionAmount", money(inv.shipping()), "TaxTotal", List.of(Map.of("TaxAmount", money(BigDecimal.ZERO))),
                    "Item", List.of(Map.of("Description", v("Delivery"), "CommodityClassification",
                            List.of(Map.of("ItemClassificationCode", List.of(Map.of("_", "022", "listID", "CLASS")))))),
                    "Price", List.of(Map.of("PriceAmount", money(inv.shipping()))),
                    "ItemPriceExtension", List.of(Map.of("Amount", money(inv.shipping())))));
        }
        d.put("InvoiceLine", lines);
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("_D", "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2");
        root.put("_A", "urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2");
        root.put("_B", "urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2");
        root.put("Invoice", List.of(d));
        try {
            return JSON.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, Object> party(String name, String tin, String idScheme, String idNo, String email, String phone,
                                             String address, String city, String postcode, String stateCode,
                                             Map<String, Object> extra, String sst) {
        Map<String, Object> p = new LinkedHashMap<>(extra);
        p.put("PartyIdentification", List.of(
                Map.of("ID", List.of(Map.of("_", nz(tin), "schemeID", "TIN"))),
                Map.of("ID", List.of(Map.of("_", nz(idNo), "schemeID", idScheme))),
                Map.of("ID", List.of(Map.of("_", sst == null ? "NA" : sst, "schemeID", "SST")))));
        Map<String, Object> addr = new LinkedHashMap<>();
        addr.put("CityName", v(nz(city)));
        if (postcode != null) addr.put("PostalZone", v(postcode));
        addr.put("CountrySubentityCode", v(stateCode));
        addr.put("AddressLine", List.of(Map.of("Line", v(nz(address)))));
        addr.put("Country", List.of(Map.of("IdentificationCode", List.of(Map.of("_", "MYS", "listID", "ISO3166-1", "listAgencyID", "6")))));
        p.put("PostalAddress", List.of(addr));
        p.put("PartyLegalEntity", List.of(Map.of("RegistrationName", v(nz(name)))));
        p.put("Contact", List.of(Map.of("Telephone", v(nz(phone)), "ElectronicMail", v(nz(email)))));
        return p;
    }

    private static List<Map<String, Object>> v(Object value) {
        return List.of(Map.of("_", value));
    }

    private static List<Map<String, Object>> money(BigDecimal amount) {
        return List.of(Map.of("_", nz(amount).setScale(2, RoundingMode.HALF_UP), "currencyID", "MYR"));
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String nz(String s) {
        return s == null || s.isBlank() ? "NA" : s;
    }
}
