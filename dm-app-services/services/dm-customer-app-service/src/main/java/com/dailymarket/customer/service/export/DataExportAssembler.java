package com.dailymarket.customer.service.export;

import com.dailymarket.customer.client.IdentityClient;
import com.dailymarket.customer.client.LoyaltyClient;
import com.dailymarket.customer.client.OrderClient;
import com.dailymarket.customer.domain.Consent;
import com.dailymarket.customer.domain.CustomerProfile;
import com.dailymarket.customer.domain.WishlistItem;
import com.dailymarket.customer.mapper.CardMapper;
import com.dailymarket.customer.repository.ConsentRepository;
import com.dailymarket.customer.repository.CookieConsentRepository;
import com.dailymarket.customer.repository.CustomerProfileRepository;
import com.dailymarket.customer.repository.EinvoiceProfileRepository;
import com.dailymarket.customer.repository.PaymentCardRepository;
import com.dailymarket.customer.repository.RegistrationRepository;
import com.dailymarket.customer.repository.WishlistItemRepository;
import com.dailymarket.customer.service.AccountService;
import com.dailymarket.customer.service.AddressService;
import com.dailymarket.customer.service.CustomerIds;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gathers a customer's personal data for a PDPA access request: everything dm-customer-app-service holds (profile,
 * addresses, consents, cookie choice, e-Invoice profile, saved cards without tokens, wishlist, notification
 * preferences) plus orders (dm-order-app-service), wallet/points/referral (dm-loyalty-app-service) and sign-in contact details
 * (dm-identity-app-service). Staff notes are internal and not included. Sources that could not be reached are listed under
 * "unavailable".
 */
@Component
public class DataExportAssembler {

    static final int ORDER_LIMIT = 1000;
    static final int LEDGER_LIMIT = 1000;

    private final CustomerProfileRepository profiles;
    private final AddressService addresses;
    private final ConsentRepository consents;
    private final CookieConsentRepository cookies;
    private final EinvoiceProfileRepository einvoices;
    private final PaymentCardRepository cards;
    private final CardMapper cardMapper;
    private final WishlistItemRepository wishlist;
    private final RegistrationRepository registration;
    private final AccountService account;
    private final OrderClient orders;
    private final LoyaltyClient loyalty;
    private final IdentityClient identity;
    private final Clock clock;

    public DataExportAssembler(CustomerProfileRepository profiles, AddressService addresses, ConsentRepository consents,
                               CookieConsentRepository cookies, EinvoiceProfileRepository einvoices, PaymentCardRepository cards,
                               CardMapper cardMapper, WishlistItemRepository wishlist, RegistrationRepository registration,
                               AccountService account, OrderClient orders, LoyaltyClient loyalty, IdentityClient identity,
                               Clock clock) {
        this.profiles = profiles;
        this.addresses = addresses;
        this.consents = consents;
        this.cookies = cookies;
        this.einvoices = einvoices;
        this.cards = cards;
        this.cardMapper = cardMapper;
        this.wishlist = wishlist;
        this.registration = registration;
        this.account = account;
        this.orders = orders;
        this.loyalty = loyalty;
        this.identity = identity;
        this.clock = clock;
    }

    public record Assembled(Map<String, Object> data, List<String> unavailable) {}

    /** Throws if the customer no longer exists (deleted meanwhile). */
    @Transactional(readOnly = true)
    public Assembled assemble(Long customerId) {
        CustomerProfile p = profiles.findById(customerId).filter(x -> !x.isDeleted())
                .orElseThrow(() -> new IllegalStateException("Customer " + customerId + " is gone"));
        List<String> unavailable = new ArrayList<>();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("exportedAt", OffsetDateTime.now(clock));
        out.put("customerId", CustomerIds.format(customerId));

        var contact = identity.lookup(Set.of(customerId)).get(customerId);
        if (contact == null) unavailable.add("contact");
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("name", p.getFullName());
        profile.put("displayName", p.getDisplayName());
        profile.put("email", contact == null ? null : contact.email());
        profile.put("phone", contact == null ? null : contact.phone());
        profile.put("lang", p.getPreferredLanguage());
        profile.put("substitution", p.getSubstitutionPreference().dbValue());
        profile.put("location", p.getLocationPostcode() == null && p.getLocationName() == null ? null
                : Map.of("name", nz(p.getLocationName()), "area", nz(p.getLocationArea()), "postcode", nz(p.getLocationPostcode())));
        profile.put("createdAt", p.getCreatedAt());
        out.put("profile", profile);
        out.put("addresses", addresses.listWithoutZones(customerId));
        out.put("consents", consents.findByCustomerIdOrderByCreatedAtDesc(customerId).stream().map(DataExportAssembler::consent).toList());
        out.put("cookies", cookies.findByCustomerId(customerId).map(c -> Map.of(
                "essential", true, "analytics", c.isAllowsAnalytics(), "marketing", c.isAllowsMarketing(),
                "policyVersion", c.getPolicyVersion(), "at", c.getUpdatedAt())).orElse(null));
        out.put("einvoiceProfile", einvoices.findById(customerId).map(account::toEinvoice).orElse(null));
        out.put("savedCards", cards.findByCustomerIdOrderByDefaultCardDescCreatedAtDesc(customerId).stream().map(cardMapper::toResponse).toList());
        out.put("wishlist", wishlist.findByCustomerIdOrderByCreatedAtDesc(customerId).stream().map(DataExportAssembler::saved).toList());
        out.put("notificationPrefs", account.notificationPrefs(customerId));

        var orderList = orders.ordersOf(customerId, ORDER_LIMIT);
        if (orderList.isEmpty()) unavailable.add("orders");
        out.put("orders", orderList.orElse(null));

        var activity = loyalty.activity(customerId, LEDGER_LIMIT);
        if (activity.isEmpty()) unavailable.add("loyalty");
        out.put("wallet", activity.map(LoyaltyClient.Activity::wallet).orElse(null));
        out.put("points", activity.map(LoyaltyClient.Activity::points).orElse(null));
        out.put("referralCode", activity.map(LoyaltyClient.Activity::referralCode).orElse(null));
        out.put("unavailable", unavailable);
        return new Assembled(out, unavailable);
    }

    private static Map<String, Object> consent(Consent c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("purpose", c.getPurpose());
        m.put("granted", c.isGranted());
        m.put("policyVersion", c.getPolicyVersion());
        m.put("source", c.getSource());
        m.put("at", c.getCreatedAt());
        return m;
    }

    private static Map<String, Object> saved(WishlistItem w) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("productId", w.getProductId());
        m.put("savedAt", w.getCreatedAt());
        return m;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
