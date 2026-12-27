package com.dailymarket.customer.service;

import com.dailymarket.customer.client.IdentityClient;
import com.dailymarket.customer.client.IdentityClient.CredentialsChange;
import com.dailymarket.customer.client.IdentityClient.UserContact;
import com.dailymarket.customer.client.OrderClient;
import com.dailymarket.customer.config.CustomerProperties;
import com.dailymarket.customer.domain.Consent;
import com.dailymarket.customer.domain.ConsentState;
import com.dailymarket.customer.domain.CookieConsent;
import com.dailymarket.customer.domain.CustomerAddress;
import com.dailymarket.customer.domain.CustomerProfile;
import com.dailymarket.customer.domain.DataExportRequest;
import com.dailymarket.customer.domain.EinvoiceProfile;
import com.dailymarket.customer.domain.PaymentCard;
import com.dailymarket.customer.domain.SubstitutionPreference;
import com.dailymarket.customer.dto.AccountDtos.CardResponse;
import com.dailymarket.customer.dto.AccountDtos.Consents;
import com.dailymarket.customer.dto.AccountDtos.ConsentsRequest;
import com.dailymarket.customer.dto.AccountDtos.CookieRequest;
import com.dailymarket.customer.dto.AccountDtos.CookieResponse;
import com.dailymarket.customer.dto.AccountDtos.DeleteAccountRequest;
import com.dailymarket.customer.dto.AccountDtos.DeleteAccountResponse;
import com.dailymarket.customer.dto.AccountDtos.EinvoiceRequest;
import com.dailymarket.customer.dto.AccountDtos.EinvoiceResponse;
import com.dailymarket.customer.dto.AccountDtos.ExportResponse;
import com.dailymarket.customer.dto.AccountDtos.InternalCustomer;
import com.dailymarket.customer.dto.AccountDtos.InternalLocation;
import com.dailymarket.customer.dto.AccountDtos.Location;
import com.dailymarket.customer.dto.AccountDtos.LocationRequest;
import com.dailymarket.customer.dto.AccountDtos.MeResponse;
import com.dailymarket.customer.dto.AccountDtos.UpdateMeRequest;
import com.dailymarket.customer.mapper.CardMapper;
import com.dailymarket.customer.repository.ConsentRepository;
import com.dailymarket.customer.repository.ConsentStateRepository;
import com.dailymarket.customer.repository.CookieConsentRepository;
import com.dailymarket.customer.repository.CustomerAddressRepository;
import com.dailymarket.customer.repository.CustomerNoteRepository;
import com.dailymarket.customer.repository.DataExportRequestRepository;
import com.dailymarket.customer.repository.EinvoiceProfileRepository;
import com.dailymarket.customer.repository.PaymentCardRepository;
import com.dailymarket.customer.repository.RegistrationRepository;
import com.dailymarket.customer.repository.WishlistItemRepository;
import com.dailymarket.customer.service.export.ExportStorage;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.CustomerEvents.CustomerDeletedEvent;
import com.dailymarket.platform.events.CustomerEvents.CustomerProfileChangedEvent;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import com.dailymarket.platform.security.CurrentUser;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** The shopper's own account: profile, consents, cookies, e-Invoice profile, cards, PDPA export and erasure. */
@Service
public class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);
    private static final Set<String> PENDING_EXPORT = Set.of("queued", "running");
    /** A failed export is not retried more often than this (the page polls every 2 s). */
    static final Duration FAILED_EXPORT_BACKOFF = Duration.ofMinutes(1);

    /** The storefront's defaults for topics/channels without a stored row. */
    static final Map<String, Map<String, Boolean>> DEFAULT_PREFS = Map.of(
            "order", Map.of("email", true, "sms", false, "whatsapp", true, "push", true),
            "promo", Map.of("email", true, "sms", false, "whatsapp", false, "push", true),
            "stock", Map.of("email", true, "sms", false, "whatsapp", false, "push", true));

    private final ProfileLookup lookup;
    private final CustomerAddressRepository addresses;
    private final ConsentRepository consents;
    private final ConsentStateRepository consentStates;
    private final CookieConsentRepository cookies;
    private final EinvoiceProfileRepository einvoices;
    private final PaymentCardRepository cards;
    private final DataExportRequestRepository exports;
    private final WishlistItemRepository wishlist;
    private final CustomerNoteRepository notes;
    private final RegistrationRepository registration;
    private final CardMapper cardMapper;
    private final FieldCipher cipher;
    private final OutboxPublisher outbox;
    private final CustomerProperties props;
    private final IdentityClient identity;
    private final OrderClient orders;
    private final ExportStorage exportStorage;
    private final Clock clock;

    public AccountService(ProfileLookup lookup, CustomerAddressRepository addresses, ConsentRepository consents,
                          ConsentStateRepository consentStates, CookieConsentRepository cookies,
                          EinvoiceProfileRepository einvoices, PaymentCardRepository cards,
                          DataExportRequestRepository exports, WishlistItemRepository wishlist,
                          CustomerNoteRepository notes, RegistrationRepository registration, CardMapper cardMapper,
                          FieldCipher cipher, OutboxPublisher outbox, CustomerProperties props, IdentityClient identity,
                          OrderClient orders, ExportStorage exportStorage, Clock clock) {
        this.lookup = lookup;
        this.addresses = addresses;
        this.consents = consents;
        this.consentStates = consentStates;
        this.cookies = cookies;
        this.einvoices = einvoices;
        this.cards = cards;
        this.exports = exports;
        this.wishlist = wishlist;
        this.notes = notes;
        this.registration = registration;
        this.cardMapper = cardMapper;
        this.cipher = cipher;
        this.outbox = outbox;
        this.props = props;
        this.identity = identity;
        this.orders = orders;
        this.exportStorage = exportStorage;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ profile

    @Transactional(readOnly = true)
    public MeResponse me(Long customerId) {
        CustomerProfile p = lookup.active(customerId);
        return toMe(p, identity.lookup(Set.of(customerId)).get(customerId));
    }

    /**
     * Name, display name, language and substitution preference are stored here. E-mail, mobile and password belong
     * to dm-identity-app-service and are changed through its {@code PATCH /internal/users/{id}/credentials} (its 403
     * WRONG_PASSWORD and 409 EMAIL_TAKEN answers pass through); the mobile is sent normalised (01xxxxxxxx).
     */
    @Transactional
    public MeResponse update(Long customerId, UpdateMeRequest req) {
        Map<String, String> fields = CustomerRules.profile(req);
        if (!fields.isEmpty()) throw ApiException.validation(fields);
        CustomerProfile p = lookup.active(customerId);
        UserContact contact = null;
        if (req.email() != null || req.phone() != null || req.password() != null) {
            String phone = req.phone() == null ? null : req.phone().isEmpty() ? "" : CustomerRules.normalizeMyPhone(req.phone());
            contact = identity.updateCredentials(customerId, new CredentialsChange(
                    req.email() == null ? null : req.email().strip(), phone, req.password() == null ? null : req.currentPassword(),
                    req.password()));
        }
        boolean changed = false;
        if (req.name() != null && !req.name().strip().equals(p.getFullName())) {
            p.setFullName(req.name().strip());
            if (req.displayName() == null) p.setDisplayName(RegistrationRepository.displayName(p.getFullName()));
            changed = true;
        }
        if (req.displayName() != null && !req.displayName().strip().equals(p.getDisplayName())) {
            p.setDisplayName(req.displayName().strip());
            changed = true;
        }
        if (req.lang() != null && !req.lang().equals(p.getPreferredLanguage())) {
            p.setPreferredLanguage(req.lang());
            changed = true;
        }
        if (req.substitution() != null) {
            SubstitutionPreference s = DbEnum.fromValue(SubstitutionPreference.class, req.substitution());
            if (s != p.getSubstitutionPreference()) {
                p.setSubstitutionPreference(s);
                changed = true;
            }
        }
        if (contact == null) contact = identity.lookup(Set.of(customerId)).get(customerId);
        String email = contact != null ? contact.email() : TokenClaims.email();
        String phone = contact != null ? contact.phone() : TokenClaims.phone();
        if (changed) publishProfileChanged(p, email, phone);
        return toMe(p, contact);
    }

    /** email/phone are only known when identity or the customer's own token tells us (identity owns them). */
    void publishProfileChanged(CustomerProfile p, String email, String phone) {
        outbox.publish("customer", p.getId(), EventTypes.CUSTOMER_PROFILE_CHANGED,
                new CustomerProfileChangedEvent(p.getId(), p.getFullName(), email, phone,
                        p.getPreferredLanguage(), clock.instant()));
    }

    // ------------------------------------------------------------------ consents and cookies

    /** PDPA consent can't be withdrawn here (422 PDPA_REQUIRED); marketing is opt-in/out. Answers the new state. */
    @Transactional
    public Consents saveConsents(Long customerId, ConsentsRequest req) {
        lookup.active(customerId);
        if (Boolean.FALSE.equals(req.pdpa())) {
            throw ApiException.businessRule("PDPA_REQUIRED",
                    "We need your PDPA consent to deliver orders. To withdraw it, delete your account.");
        }
        ConsentState before = consentStates.findById(customerId).orElse(null);
        if (before == null || !Boolean.TRUE.equals(before.getPdpaGranted())) {
            consents.save(new Consent(customerId, "pdpa", true, props.privacyPolicyVersion(), "account"));
        }
        boolean marketing = req.marketing() != null ? req.marketing()
                : before != null && Boolean.TRUE.equals(before.getMarketingGranted());
        if (req.marketing() != null) {
            consents.save(new Consent(customerId, "marketing", req.marketing(), props.privacyPolicyVersion(), "account"));
        }
        return new Consents(true, marketing, OffsetDateTime.now(clock));
    }

    /**
     * Customers' choices are saved on the account; guests' on their device id (X-Device-Id) when they send one,
     * otherwise only echoed (the banner also keeps the choice in the browser).
     */
    @Transactional
    public CookieResponse saveCookies(CurrentUser user, UUID deviceId, CookieRequest req) {
        boolean analytics = Boolean.TRUE.equals(req.analytics());
        boolean marketing = Boolean.TRUE.equals(req.marketing());
        CookieConsent c = null;
        if (user.isAuthenticated() && user.isCustomer()) {
            Long customerId = user.requireCustomerId();
            lookup.active(customerId);
            c = cookies.findByCustomerId(customerId).orElseGet(() -> {
                CookieConsent n = new CookieConsent();
                n.setCustomerId(customerId);
                return n;
            });
        } else {
            UUID device = deviceId != null ? deviceId : req.deviceId();
            if (device != null) {
                c = cookies.findByDeviceId(device).orElseGet(() -> {
                    CookieConsent n = new CookieConsent();
                    n.setDeviceId(device);
                    return n;
                });
            }
        }
        if (c != null) {
            c.setAllowsAnalytics(analytics);
            c.setAllowsMarketing(marketing);
            c.setPolicyVersion(props.cookiePolicyVersion());
            cookies.save(c);
        }
        return new CookieResponse(true, true, analytics, marketing, OffsetDateTime.now(clock));
    }

    // ------------------------------------------------------------------ e-Invoice profile

    @Transactional
    public EinvoiceResponse saveEinvoice(Long customerId, EinvoiceRequest req) {
        EinvoiceRequest v = CustomerRules.normalize(req);
        Map<String, String> fields = CustomerRules.einvoice(v);
        if (!fields.isEmpty()) throw ApiException.validation(fields);
        lookup.active(customerId);
        EinvoiceProfile e = einvoices.findById(customerId).orElseGet(() -> new EinvoiceProfile(customerId));
        e.setBuyerName(v.name());
        e.setTinEncrypted(cipher.encrypt(v.tin()));
        e.setIdNumberEncrypted(cipher.encrypt(v.idNo()));
        e.setEmail(v.email());
        e.setBillingAddress(v.address());
        einvoices.save(e);
        return toEinvoice(e);
    }

    public EinvoiceResponse toEinvoice(EinvoiceProfile e) {
        return new EinvoiceResponse(e.getBuyerName(), cipher.decrypt(e.getTinEncrypted()),
                cipher.decrypt(e.getIdNumberEncrypted()), e.getEmail(), e.getBillingAddress());
    }

    /** order|promo|stock → email|sms|whatsapp|push → enabled (stored rows over the storefront's defaults). */
    public Map<String, Map<String, Boolean>> notificationPrefs(Long customerId) {
        Map<String, Map<String, Boolean>> out = new LinkedHashMap<>();
        for (String topic : List.of("order", "promo", "stock")) {
            Map<String, Boolean> channels = new LinkedHashMap<>();
            for (String ch : List.of("email", "sms", "whatsapp", "push")) channels.put(ch, DEFAULT_PREFS.get(topic).get(ch));
            out.put(topic, channels);
        }
        for (var pref : registration.preferences(customerId)) {
            Map<String, Boolean> channels = out.get(pref.topic());
            if (channels != null && channels.containsKey(pref.channel())) channels.put(pref.channel(), pref.enabled());
        }
        return out;
    }

    // ------------------------------------------------------------------ cards

    @Transactional(readOnly = true)
    public List<CardResponse> cards(Long customerId) {
        lookup.active(customerId);
        return cards.findByCustomerIdOrderByDefaultCardDescCreatedAtDesc(customerId).stream().map(cardMapper::toResponse).toList();
    }

    /** Removing the default card promotes the most recently saved remaining one. */
    @Transactional
    public void removeCard(Long customerId, String cardId) {
        PaymentCard card = cards.findByPublicIdAndCustomerId(parseUuid(cardId, "Card"), customerId)
                .orElseThrow(() -> ApiException.notFound("Card", cardId));
        boolean wasDefault = card.isDefaultCard();
        cards.delete(card);
        cards.flush();
        if (wasDefault) {
            cards.findByCustomerIdOrderByDefaultCardDescCreatedAtDesc(customerId).stream().findFirst()
                    .ifPresent(next -> next.setDefaultCard(true));
        }
    }

    // ------------------------------------------------------------------ PDPA export and erasure

    /**
     * The first call queues an export; later calls report it (status processing → ready with url and expiresAt).
     * The DataExportWorker produces the file. Expired downloads start a new export; a failed one is retried after
     * {@link #FAILED_EXPORT_BACKOFF}.
     */
    @Transactional
    public ExportResponse export(Long customerId) {
        lookup.active(customerId);
        OffsetDateTime now = OffsetDateTime.now(clock);
        DataExportRequest latest = exports.findFirstByCustomerIdOrderByCreatedAtDesc(customerId).orElse(null);
        DataExportRequest r = latest;
        if (latest == null) {
            r = exports.saveAndFlush(new DataExportRequest(customerId));
        } else {
            String st = latest.effectiveStatus(now);
            boolean recentFailure = "failed".equals(st) && latest.getUpdatedAt() != null
                    && latest.getUpdatedAt().isAfter(now.minus(FAILED_EXPORT_BACKOFF));
            if (!PENDING_EXPORT.contains(st) && !"ready".equals(st) && !recentFailure) {
                r = exports.saveAndFlush(new DataExportRequest(customerId));
            }
        }
        return exportView(r, now);
    }

    static ExportResponse exportView(DataExportRequest r, OffsetDateTime now) {
        boolean ready = "ready".equals(r.effectiveStatus(now));
        return new ExportResponse(ready ? "ready" : "processing", r.getCreatedAt() == null ? now : r.getCreatedAt(),
                ready ? r.getFileUrl() : null, ready ? r.getExpiresAt() : null);
    }

    /**
     * PDPA erasure. When the customer has a password, dm-identity-app-service checks it first
     * ({@code POST /internal/users/{id}/password/verify}: 403 WRONG_PASSWORD). The profile row is kept (orders
     * reference the id) with its PII cleared and deleted_at set; addresses, wishlist, cards, e-Invoice profile,
     * cookie choices, notification preferences, export requests and files, and staff notes are removed. Consent
     * history stays (proof of consent, no PII). CustomerDeletedEvent makes identity revoke tokens and anonymise the
     * user, and order/review/notification/loyalty anonymise or freeze their copies. ordersAnonymised is the
     * customer's order count from dm-order-app-service (null when it can't be read).
     */
    @Transactional
    public DeleteAccountResponse delete(Long customerId, DeleteAccountRequest req) {
        CustomerProfile p = lookup.active(customerId);
        identity.verifyPassword(customerId, req == null ? null : req.password());
        Integer orderCount = orders.stats(Set.of(customerId))
                .map(m -> m.get(customerId) == null ? 0 : m.get(customerId).orders()).orElse(null);
        p.setFullName(null);
        p.setDisplayName(null);
        p.setLocationName(null);
        p.setLocationArea(null);
        p.setLocationPostcode(null);
        p.setBlocked(false);
        p.setBlockedReason(null);
        p.setDeletionReason(req == null || req.reason() == null || req.reason().isBlank() ? "customer request" : req.reason().strip());
        p.setDeletedAt(OffsetDateTime.now(clock));
        addresses.deleteByCustomer(customerId);
        wishlist.deleteByCustomer(customerId);
        cards.deleteByCustomer(customerId);
        cookies.deleteByCustomer(customerId);
        einvoices.findById(customerId).ifPresent(einvoices::delete);
        registration.deletePreferences(customerId);
        exports.deleteByCustomer(customerId);
        notes.deleteAll(notes.findByCustomerIdOrderByCreatedAtDescIdDesc(customerId));
        outbox.publish("customer", customerId, EventTypes.CUSTOMER_DELETED, new CustomerDeletedEvent(customerId, clock.instant()));
        afterCommit(() -> {
            try {
                exportStorage.deleteCustomer(customerId);
            } catch (RuntimeException e) {
                log.warn("Export files of deleted customer {} not removed: {}", customerId, e.toString());
            }
        });
        return new DeleteAccountResponse(true, orderCount);
    }

    private static void afterCommit(Runnable r) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    r.run();
                }
            });
        } else {
            r.run();
        }
    }

    // ------------------------------------------------------------------ internal

    @Transactional(readOnly = true)
    public InternalCustomer internal(Long customerId) {
        CustomerProfile p = lookup.any(customerId);
        InternalLocation location = p.getLocationPostcode() == null && p.getLocationName() == null ? null
                : new InternalLocation(p.getLocationPostcode(), null, p.getLocationName());
        return new InternalCustomer(p.getId(), p.getFullName(), null, null, p.getPreferredLanguage(), p.status(), location);
    }

    /**
     * dm-delivery-app-service's PUT /me/location saves through here. Updates the location_* columns of an existing live
     * profile only (404 otherwise, never creates one). label → location_name, postcode → location_postcode;
     * location_area (a free-text area name) is cleared when the postcode changes so it can't go stale. zoneId has no
     * column and is not stored.
     */
    @Transactional
    public void setLocation(Long customerId, LocationRequest req) {
        CustomerProfile p = lookup.active(customerId);
        String postcode = req.postcode();
        String label = req.label() == null || req.label().isBlank() ? null : req.label().strip();
        if (postcode == null && label == null) {
            p.setLocationName(null);
            p.setLocationArea(null);
            p.setLocationPostcode(null);
            return;
        }
        if (postcode == null) throw ApiException.validation("postcode", "Postcode should be 5 digits");
        if (!postcode.equals(p.getLocationPostcode())) p.setLocationArea(null);
        p.setLocationPostcode(postcode);
        p.setLocationName(label);
    }

    // ------------------------------------------------------------------ helpers

    private MeResponse toMe(CustomerProfile p, UserContact contact) {
        String preferred = addresses.findFirstByCustomerIdAndDefaultAddressTrue(p.getId())
                .map(CustomerAddress::getPublicId).map(UUID::toString).orElse(null);
        ConsentState cs = consentStates.findById(p.getId()).orElse(null);
        Location location = p.getLocationName() == null && p.getLocationPostcode() == null ? null
                : new Location(p.getLocationName(), p.getLocationArea(), p.getLocationPostcode());
        Consents consentView = new Consents(true, cs != null && Boolean.TRUE.equals(cs.getMarketingGranted()),
                cs == null || cs.getUpdatedAt() == null ? p.getCreatedAt() : cs.getUpdatedAt());
        return MeResponse.builder()
                .id(CustomerIds.format(p.getId()))
                .name(p.getFullName())
                .displayName(p.getDisplayName())
                .email(contact != null && contact.email() != null ? contact.email() : TokenClaims.email())
                .phone(contact != null && contact.phone() != null ? contact.phone() : TokenClaims.phone())
                .lang(p.getPreferredLanguage())
                .createdAt(p.getCreatedAt())
                .substitution(p.getSubstitutionPreference().dbValue())
                .preferredAddressId(preferred)
                .hasPassword(contact == null ? null : contact.hasPassword())
                .location(location)
                .consents(consentView)
                .einvoiceProfile(einvoices.findById(p.getId()).map(this::toEinvoice).orElse(null))
                .notificationPrefs(notificationPrefs(p.getId()))
                .build();
    }

    static UUID parseUuid(String id, String what) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw ApiException.notFound(what, id);
        }
    }
}
