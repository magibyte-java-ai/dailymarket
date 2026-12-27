package com.dailymarket.order.service;

import com.dailymarket.order.dto.CheckoutDtos.AddressInput;
import com.dailymarket.order.dto.CheckoutDtos.ContactInput;
import com.dailymarket.order.dto.CheckoutDtos.EinvoiceInput;
import com.dailymarket.order.dto.CheckoutDtos.FulfilmentInput;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The checkout form's field rules (prototype validateDetails(), mocks checkout.ts). Error keys are the form paths the
 * storefront maps back to its fields; messages are the prototype's.
 */
public final class CheckoutValidator {

    static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$");
    /** digits, spaces and dashes, optional leading + (at least 7 characters). */
    static final Pattern PHONE = Pattern.compile("^[+\\d][\\d\\s-]{6,}$");
    static final Pattern POSTCODE = Pattern.compile("^\\d{5}$");
    static final Pattern TIN = Pattern.compile("^[A-Z]{1,2}\\d{8,11}$", Pattern.CASE_INSENSITIVE);
    static final Set<String> DELIVERY_METHODS = Set.of("standard", "express", "scheduled", "special");

    private CheckoutValidator() {}

    public static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    /** Contact + delivery address (when typed) + pick-up choices; empty map = fine. */
    public static Map<String, String> fields(FulfilmentInput f, ContactInput c, boolean usingSavedAddress) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (trim(c == null ? null : c.fullName()).isEmpty()) fields.put("contact.fullName", "Full name is required.");
        if (!EMAIL.matcher(trim(c == null ? null : c.email())).matches()) fields.put("contact.email", "Email is required or invalid.");
        if (!PHONE.matcher(trim(c == null ? null : c.phone())).matches()) fields.put("contact.phone", "Phone number is required or invalid.");
        if (f != null && f.pickup()) {
            if (trim(f.storeId()).isEmpty()) fields.put("pickup.storeId", "Choose a pick-up store.");
            if (trim(f.date()).isEmpty()) fields.put("pickup.date", "Choose a pick-up date.");
            if (trim(f.slot()).isEmpty()) fields.put("pickup.slot", "Choose a pick-up time.");
        } else if (!usingSavedAddress) {
            AddressInput a = f == null ? null : f.address();
            if (trim(a == null ? null : a.line1()).isEmpty()) fields.put("address.line1", "Address is required.");
            if (!POSTCODE.matcher(trim(a == null ? null : a.postcode())).matches()) fields.put("address.postcode", "Postcode must be 5 digits.");
            if (trim(a == null ? null : a.city()).isEmpty()) fields.put("address.city", "City is required.");
            if (trim(a == null ? null : a.state()).isEmpty()) fields.put("address.state", "Choose a state.");
        }
        return fields;
    }

    /** e-Invoice details (orders.create); empty map = fine. idNo and address are optional. */
    public static Map<String, String> einvoice(EinvoiceInput e) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (e == null) return fields;
        if (trim(e.name()).isEmpty()) fields.put("einvoice.name", "Name / company is required for the e-Invoice.");
        if (!TIN.matcher(trim(e.tin())).matches()) fields.put("einvoice.tin", "Tax ID (TIN) looks wrong (e.g. C1234567890 or IG12345678901).");
        if (!EMAIL.matcher(trim(e.email())).matches()) fields.put("einvoice.email", "E-invoice e-mail is not valid.");
        return fields;
    }

    /** "delivery" unless the shopper chose pickup. */
    public static String type(FulfilmentInput f) {
        return f != null && f.pickup() ? "pickup" : "delivery";
    }

    /** The delivery option: "pickup" for pickup, otherwise the chosen method (Normal Delivery when none). */
    public static String method(FulfilmentInput f) {
        if (f != null && f.pickup()) return "pickup";
        String m = trim(f == null ? null : f.method());
        return m.isEmpty() ? "standard" : m;
    }

    /** Scheduled, special and pickup are booked on a date and a slot; Normal and Express never are. */
    public static boolean needsDateAndSlot(String method) {
        return "scheduled".equals(method) || "special".equals(method) || "pickup".equals(method);
    }
}
