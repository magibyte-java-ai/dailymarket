package com.dailymarket.customer.service;

import com.dailymarket.customer.dto.AccountDtos.EinvoiceRequest;
import com.dailymarket.customer.dto.AccountDtos.UpdateMeRequest;
import com.dailymarket.customer.dto.AddressDtos.AddressInput;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The storefront's field rules (same messages as the reference API), checked together so every bad field is reported
 * in one 400 VALIDATION_FAILED.
 */
public final class CustomerRules {
    private CustomerRules() {}

    public static final List<String> MY_STATES = List.of(
            "Kuala Lumpur", "Selangor", "Putrajaya", "Negeri Sembilan", "Melaka", "Johor", "Pahang", "Perak",
            "Penang", "Kedah", "Perlis", "Kelantan", "Terengganu", "Sabah", "Sarawak", "Labuan");
    public static final int MAX_ADDRESSES = 10;

    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$");
    private static final Pattern MY_MOBILE = Pattern.compile("^01\\d{8,9}$");
    private static final Pattern POSTCODE = Pattern.compile("^\\d{5}$");
    private static final Pattern TIN = Pattern.compile("^(IG|C|D|E|F|FA|PT|TA|TC|TN|TR|TP|J|LE)\\d{8,13}$");
    private static final Set<String> LANGS = Set.of("en", "zh", "ms");

    public static boolean isEmail(String s) {
        return s != null && EMAIL.matcher(s.strip()).matches();
    }

    /** "+60 12-345 6789" / "60123456789" / "123456789" → "0123456789"; null when it is not a Malaysian mobile. */
    public static String normalizeMyPhone(String raw) {
        if (raw == null) return null;
        String s = raw.replaceAll("[\\s-]", "");
        if (s.startsWith("+60")) s = "0" + s.substring(3);
        else if (s.startsWith("60")) s = "0" + s.substring(2);
        else if (s.startsWith("1")) s = "0" + s;
        return MY_MOBILE.matcher(s).matches() ? s : null;
    }

    private static String s(String v) {
        return v == null ? "" : v.strip();
    }

    public static Map<String, String> address(AddressInput in) {
        Map<String, String> f = new LinkedHashMap<>();
        if (s(in.label()).isEmpty()) f.put("label", "Required");
        if (s(in.fullName()).isEmpty()) f.put("fullName", "Required");
        if (s(in.phone()).isEmpty()) f.put("phone", "Required");
        if (s(in.line1()).isEmpty()) f.put("line1", "Required");
        if (s(in.city()).isEmpty()) f.put("city", "Required");
        if (s(in.state()).isEmpty()) f.put("state", "Required");
        if (s(in.postcode()).isEmpty()) f.put("postcode", "Required");
        if (s(in.label()).length() > 40) f.put("label", "Keep the label under 40 characters");
        if (!s(in.postcode()).isEmpty() && !POSTCODE.matcher(s(in.postcode())).matches()) f.put("postcode", "Postcode should be 5 digits");
        if (!s(in.phone()).isEmpty() && normalizeMyPhone(in.phone()) == null) f.put("phone", "Enter a valid Malaysian mobile number");
        if (!s(in.state()).isEmpty() && !MY_STATES.contains(s(in.state()))) f.put("state", "Choose a Malaysian state");
        if (s(in.fullName()).length() > 120) f.put("fullName", "Keep the name under 120 characters");
        if (s(in.line1()).length() > 200) f.put("line1", "Keep the address under 200 characters");
        if (s(in.line2()).length() > 200) f.put("line2", "Keep the address under 200 characters");
        if (s(in.city()).length() > 80) f.put("city", "Keep the city under 80 characters");
        return f;
    }

    public static Map<String, String> profile(UpdateMeRequest b) {
        Map<String, String> f = new LinkedHashMap<>();
        if (b.name() != null && b.name().isBlank()) f.put("name", "Full name is required");
        if (b.name() != null && b.name().strip().length() > 120) f.put("name", "Name should be 1–120 characters");
        if (b.email() != null && !b.email().isEmpty() && !isEmail(b.email())) f.put("email", "Enter a valid email address");
        if (b.phone() != null && !b.phone().isEmpty() && normalizeMyPhone(b.phone()) == null) f.put("phone", "Enter a valid Malaysian mobile number");
        if (b.lang() != null && !LANGS.contains(b.lang())) f.put("lang", "Choose English, 中文 or Bahasa Melayu");
        if (b.password() != null && b.password().length() < 8) f.put("password", "Password must be at least 8 characters");
        return f;
    }

    /** Normalised e-Invoice profile (TIN upper-cased, blanks for the optional fields). */
    public static EinvoiceRequest normalize(EinvoiceRequest in) {
        return new EinvoiceRequest(s(in.name()), s(in.tin()).toUpperCase(Locale.ROOT), s(in.idNo()), s(in.email()), s(in.address()));
    }

    public static Map<String, String> einvoice(EinvoiceRequest v) {
        Map<String, String> f = new LinkedHashMap<>();
        if (v.name().isEmpty()) f.put("name", "Required");
        if (v.name().length() > 200) f.put("name", "Keep the name under 200 characters");
        if (!TIN.matcher(v.tin()).matches()) f.put("tin", "Enter your LHDN TIN, e.g. IG12345678090 or C1234567890");
        if (!isEmail(v.email())) f.put("email", "Enter a valid email address");
        if (v.idNo().length() > 30) f.put("idNo", "Keep the ID number under 30 characters");
        if (v.address().length() > 500) f.put("address", "Keep the address under 500 characters");
        return f;
    }
}
