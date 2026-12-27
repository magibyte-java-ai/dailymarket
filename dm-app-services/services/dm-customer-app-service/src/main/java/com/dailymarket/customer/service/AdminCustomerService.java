package com.dailymarket.customer.service;

import com.dailymarket.customer.client.IdentityClient;
import com.dailymarket.customer.client.IdentityClient.UserContact;
import com.dailymarket.customer.client.LoyaltyClient;
import com.dailymarket.customer.client.OrderClient;
import com.dailymarket.customer.client.OrderClient.OrderStats;
import com.dailymarket.customer.domain.ConsentState;
import com.dailymarket.customer.domain.CustomerAddress;
import com.dailymarket.customer.domain.CustomerNote;
import com.dailymarket.customer.domain.CustomerProfile;
import com.dailymarket.customer.domain.EinvoiceProfile;
import com.dailymarket.customer.dto.AccountDtos.Consents;
import com.dailymarket.customer.dto.AccountDtos.Location;
import com.dailymarket.customer.dto.AddressDtos.AddressResponse;
import com.dailymarket.customer.dto.AdminCustomerDtos.CustomerDetail;
import com.dailymarket.customer.dto.AdminCustomerDtos.CustomerRow;
import com.dailymarket.customer.dto.AdminCustomerDtos.NoteRequest;
import com.dailymarket.customer.dto.AdminCustomerDtos.NoteView;
import com.dailymarket.customer.dto.AdminCustomerDtos.UpdateRequest;
import com.dailymarket.customer.dto.AdminCustomerDtos.UpdateResponse;
import com.dailymarket.customer.dto.AdminCustomerDtos.WalletTxn;
import com.dailymarket.customer.repository.ConsentStateRepository;
import com.dailymarket.customer.repository.CustomerAddressRepository;
import com.dailymarket.customer.repository.CustomerNoteRepository;
import com.dailymarket.customer.repository.CustomerProfileRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.PageQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin › Customers. The table shows deleted accounts only with status=deleted. Search (q) matches the name, display
 * name, e-mail (dm-identity-app-service, or the e-Invoice e-mail), a phone (4+ digits, on an address) or the id. Sorting:
 * name, createdAt (sign-up) in the database; spent, orders and last (dm-order-app-service stats) in memory over at most
 * {@code dm.customer.admin.max-sort-rows} matching customers (default spent,desc like the storefront back office).
 */
@Service
public class AdminCustomerService {

    static final Map<String, String> SORTABLE = Map.of(
            "createdAt", "createdAt", "updatedAt", "updatedAt", "name", "fullName", "id", "id");
    static final Set<String> ORDER_SORTS = Set.of("spent", "orders", "last");
    static final String DEFAULT_SORT_PARAM = "spent,desc";
    static final Sort FALLBACK_SORT = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
    static final int DETAIL_ORDERS = 50;
    static final int DETAIL_WALLET_TXNS = 20;
    static final int NOTE_MAX = 500;
    private static final ZoneId MYT = ZoneId.of("Asia/Kuala_Lumpur");
    private static final Pattern ID_QUERY = Pattern.compile("^(?:usr_)?(\\d{1,18})$");
    private static final Set<String> LANGS = Set.of("en", "zh", "ms");

    private final CustomerProfileRepository profiles;
    private final CustomerAddressRepository addresses;
    private final CustomerNoteRepository notes;
    private final ConsentStateRepository consentStates;
    private final ProfileLookup lookup;
    private final AddressService addressService;
    private final AccountService accountService;
    private final LoyaltyClient loyalty;
    private final IdentityClient identity;
    private final OrderClient orders;
    private final AdminAudit audit;
    private final int maxSortRows;

    public AdminCustomerService(CustomerProfileRepository profiles, CustomerAddressRepository addresses,
                                CustomerNoteRepository notes, ConsentStateRepository consentStates, ProfileLookup lookup,
                                AddressService addressService, AccountService accountService, LoyaltyClient loyalty,
                                IdentityClient identity, OrderClient orders, AdminAudit audit,
                                @Value("${dm.customer.admin.max-sort-rows:5000}") int maxSortRows) {
        this.profiles = profiles;
        this.addresses = addresses;
        this.notes = notes;
        this.consentStates = consentStates;
        this.lookup = lookup;
        this.addressService = addressService;
        this.accountService = accountService;
        this.loyalty = loyalty;
        this.identity = identity;
        this.orders = orders;
        this.audit = audit;
        this.maxSortRows = maxSortRows;
    }

    /** Filters for the admin table. status: active | blocked | deleted; from/to: sign-up date (MYT, inclusive). */
    public record ListFilter(String q, String status, LocalDate from, LocalDate to) {}

    @Transactional(readOnly = true)
    public Page<CustomerRow> list(ListFilter filter, PageQuery page) {
        String sortParam = page.sort() == null || page.sort().isBlank() ? DEFAULT_SORT_PARAM : page.sort().strip();
        String[] sortBits = sortParam.split(",");
        String field = sortBits[0].strip();
        boolean desc = sortBits.length > 1 && sortBits[1].strip().equalsIgnoreCase("desc");
        Specification<CustomerProfile> spec = spec(filter, emailMatches(filter.q()));
        if (ORDER_SORTS.contains(field)) {
            Page<CustomerRow> sorted = listByOrderStats(spec, page, field, desc);
            if (sorted != null) return sorted;
            // dm-order-app-service unavailable: newest customers first, order columns empty
            Pageable pageable = PageRequest.of(page.pageOrDefault() - 1, page.pageSizeOrDefault(), FALLBACK_SORT);
            Page<CustomerProfile> result = profiles.findAll(spec, pageable);
            return toRows(result, Optional.empty());
        }
        Pageable pageable = new PageQuery(page.page(), page.pageSize(), sortParam).toPageable(SORTABLE, FALLBACK_SORT);
        Page<CustomerProfile> result = profiles.findAll(spec, pageable);
        return toRows(result, orders.stats(result.getContent().stream().map(CustomerProfile::getId).toList()));
    }

    /** Sort by order stats in memory; null when dm-order-app-service can't be read. */
    private Page<CustomerRow> listByOrderStats(Specification<CustomerProfile> spec, PageQuery page, String field, boolean desc) {
        List<CustomerProfile> all = profiles.findAll(spec, PageRequest.of(0, maxSortRows, FALLBACK_SORT)).getContent();
        Optional<Map<Long, OrderStats>> stats = statsInBatches(all.stream().map(CustomerProfile::getId).toList());
        if (stats.isEmpty()) return null;
        Map<Long, OrderStats> s = stats.get();
        Comparator<CustomerProfile> cmp = switch (field) {
            case "orders" -> Comparator.comparing((CustomerProfile p) -> statsOf(s, p.getId()).orders());
            case "spent" -> Comparator.comparing((CustomerProfile p) -> statsOf(s, p.getId()).spent());
            default -> Comparator.comparing((CustomerProfile p) -> statsOf(s, p.getId()).lastOrderAt(),
                    Comparator.nullsFirst(Comparator.naturalOrder()));
        };
        if (desc) cmp = cmp.reversed();
        List<CustomerProfile> sorted = all.stream().sorted(cmp.thenComparing(CustomerProfile::getId, Comparator.reverseOrder())).toList();
        int size = page.pageSizeOrDefault();
        int from = Math.min((page.pageOrDefault() - 1) * size, sorted.size());
        List<CustomerProfile> slice = sorted.subList(from, Math.min(from + size, sorted.size()));
        Pageable pageable = PageRequest.of(page.pageOrDefault() - 1, size);
        return toRows(new PageImpl<>(slice, pageable, sorted.size()), Optional.of(s));
    }

    private Optional<Map<Long, OrderStats>> statsInBatches(List<Long> ids) {
        Map<Long, OrderStats> out = new HashMap<>();
        for (int i = 0; i < ids.size(); i += OrderClient.STATS_BATCH) {
            Optional<Map<Long, OrderStats>> part = orders.stats(ids.subList(i, Math.min(i + OrderClient.STATS_BATCH, ids.size())));
            if (part.isEmpty()) return Optional.empty();
            out.putAll(part.get());
        }
        return Optional.of(out);
    }

    /** Customers without orders: 0 orders, RM0.00, no last order. */
    static OrderStats statsOf(Map<Long, OrderStats> stats, Long id) {
        OrderStats s = stats.get(id);
        return new OrderStats(id, s == null || s.orders() == null ? 0 : s.orders(),
                s == null || s.spent() == null ? BigDecimal.ZERO.setScale(2) : s.spent(), s == null ? null : s.lastOrderAt());
    }

    private Page<CustomerRow> toRows(Page<CustomerProfile> result, Optional<Map<Long, OrderStats>> stats) {
        List<Long> ids = result.getContent().stream().map(CustomerProfile::getId).toList();
        Map<Long, CustomerAddress> preferred = ids.isEmpty() ? Map.of()
                : addresses.findByCustomerIdInAndDefaultAddressTrue(ids).stream()
                        .collect(Collectors.toMap(CustomerAddress::getCustomerId, Function.identity(), (a, b) -> a));
        Map<Long, UserContact> contacts = identity.lookup(ids);
        return result.map(p -> {
            UserContact c = contacts.get(p.getId());
            OrderStats s = stats.map(m -> statsOf(m, p.getId())).orElse(null);
            return CustomerRow.builder()
                    .id(CustomerIds.format(p.getId()))
                    .name(p.getFullName())
                    .email(c == null ? null : c.email())
                    .phone(c != null && c.phone() != null ? c.phone()
                            : preferred.containsKey(p.getId()) ? preferred.get(p.getId()).getPhone() : null)
                    .orders(s == null ? null : s.orders())
                    .spent(s == null ? null : s.spent())
                    .last(s == null ? null : s.lastOrderAt())
                    .blocked(p.isBlocked())
                    .status(p.status())
                    .lang(p.getPreferredLanguage())
                    .location(p.getLocationName())
                    .createdAt(p.getCreatedAt())
                    .build();
        });
    }

    /** Ids of identity users whose e-mail matches q exactly (q containing "@"). */
    private Collection<Long> emailMatches(String q) {
        if (q == null || !q.contains("@")) return List.of();
        return identity.byEmail(q.strip()).map(UserContact::userId).map(List::of).orElse(List.of());
    }

    static Specification<CustomerProfile> spec(ListFilter f) {
        return spec(f, List.of());
    }

    static Specification<CustomerProfile> spec(ListFilter f, Collection<Long> extraIds) {
        return (root, query, cb) -> {
            List<Predicate> and = new ArrayList<>();
            if (f.q() != null && !f.q().isBlank()) {
                String q = f.q().strip().toLowerCase();
                String like = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                List<Predicate> or = new ArrayList<>();
                or.add(cb.like(cb.lower(root.get("fullName")), like, '\\'));
                or.add(cb.like(cb.lower(root.get("displayName")), like, '\\'));
                String digits = q.replaceAll("[^0-9]", "");
                if (digits.length() >= 4) {
                    Subquery<Long> phone = query.subquery(Long.class);
                    var a = phone.from(CustomerAddress.class);
                    phone.select(a.get("customerId")).where(
                            cb.equal(a.get("customerId"), root.get("id")),
                            cb.like(cb.function("regexp_replace", String.class, a.get("phone"), cb.literal("[^0-9]"),
                                    cb.literal(""), cb.literal("g")), "%" + digits + "%"));
                    or.add(cb.exists(phone));
                }
                if (q.contains("@") || q.contains(".")) {
                    Subquery<Long> email = query.subquery(Long.class);
                    var e = email.from(EinvoiceProfile.class);
                    email.select(e.get("customerId")).where(
                            cb.equal(e.get("customerId"), root.get("id")),
                            cb.like(cb.lower(e.get("email").as(String.class)), like, '\\'));
                    or.add(cb.exists(email));
                }
                if (!extraIds.isEmpty()) or.add(root.get("id").in(extraIds));
                var idMatch = ID_QUERY.matcher(q);
                if (idMatch.matches()) or.add(cb.equal(root.get("id"), Long.parseLong(idMatch.group(1))));
                and.add(cb.or(or.toArray(Predicate[]::new)));
            }
            String status = f.status() == null || f.status().isBlank() ? "" : f.status().toLowerCase();
            switch (status) {
                case "" -> and.add(cb.isNull(root.get("deletedAt")));
                case "active" -> and.add(cb.and(cb.isNull(root.get("deletedAt")), cb.isFalse(root.get("blocked"))));
                case "blocked" -> and.add(cb.and(cb.isNull(root.get("deletedAt")), cb.isTrue(root.get("blocked"))));
                case "deleted" -> and.add(cb.isNotNull(root.get("deletedAt")));
                default -> throw ApiException.validation("status", "Status should be active, blocked or deleted");
            }
            if (f.from() != null) {
                and.add(cb.greaterThanOrEqualTo(root.get("createdAt"), f.from().atStartOfDay(MYT).toOffsetDateTime()));
            }
            if (f.to() != null) {
                and.add(cb.lessThan(root.get("createdAt"), f.to().plusDays(1).atStartOfDay(MYT).toOffsetDateTime()));
            }
            return cb.and(and.toArray(Predicate[]::new));
        };
    }

    @Transactional(readOnly = true)
    public CustomerDetail get(String externalId) {
        Long id = CustomerIds.parse(externalId);
        CustomerProfile p = lookup.active(id);
        List<AddressResponse> addressList = addressService.listWithoutZones(id);
        ConsentState cs = consentStates.findById(id).orElse(null);
        UserContact contact = identity.lookup(List.of(id)).get(id);
        Optional<List<Map<String, Object>>> orderList = orders.ordersOf(id, DETAIL_ORDERS);
        Optional<OrderStats> stats = orders.stats(List.of(id)).map(m -> statsOf(m, id));
        var activity = loyalty.activity(id, DETAIL_WALLET_TXNS);
        List<WalletTxn> walletTxns = activity.map(a -> a.wallet() == null || a.wallet().txns() == null ? List.<WalletTxn>of()
                : a.wallet().txns().stream().map(t -> new WalletTxn(t.id(), t.type(), t.amount(), t.note(), t.at())).toList())
                .orElse(List.of());
        return CustomerDetail.builder()
                .id(CustomerIds.format(id))
                .name(p.getFullName())
                .displayName(p.getDisplayName())
                .email(contact == null ? null : contact.email())
                .phone(contact != null && contact.phone() != null ? contact.phone()
                        : addressList.stream().filter(AddressResponse::preferred).map(AddressResponse::phone).findFirst().orElse(null))
                .spent(stats.map(OrderStats::spent).orElse(null))
                .last(stats.map(OrderStats::lastOrderAt).orElse(null))
                .blocked(p.isBlocked())
                .status(p.status())
                .lang(p.getPreferredLanguage())
                .createdAt(p.getCreatedAt())
                .blockedReason(p.isBlocked() ? p.getBlockedReason() : null)
                .orders(orderList.orElse(List.of()))
                .orderCount(stats.map(OrderStats::orders).orElse(orderList.map(List::size).orElse(null)))
                .ordersAvailable(orderList.isPresent())
                .wallet(activity.map(a -> a.wallet() == null ? null : a.wallet().balance()).orElse(null))
                .walletTxns(walletTxns)
                .points(activity.map(a -> a.points() == null ? null : a.points().balance()).orElse(null))
                .balancesAvailable(activity.isPresent())
                .notes(noteViews(id))
                .addresses(addressList)
                .location(p.getLocationName() == null ? null : new Location(p.getLocationName(), p.getLocationArea(), p.getLocationPostcode()))
                .substitution(p.getSubstitutionPreference().dbValue())
                .consents(new Consents(true, cs != null && Boolean.TRUE.equals(cs.getMarketingGranted()), cs == null ? null : cs.getUpdatedAt()))
                .build();
    }

    /**
     * Block / unblock (optional reason), rename, change language. A status change is pushed to dm-identity-app-service
     * (PATCH /internal/users/{id}/status) inside the transaction: if identity can't be reached the update fails (503)
     * and nothing is saved.
     */
    @Transactional
    public UpdateResponse update(String externalId, UpdateRequest req) {
        Long id = CustomerIds.parse(externalId);
        if (req.name() != null && (req.name().isBlank() || req.name().length() > 120)) {
            throw ApiException.validation("name", "Name should be 1–120 characters");
        }
        if (req.lang() != null && !LANGS.contains(req.lang())) throw ApiException.validation("lang", "Language should be en, zh or ms");
        CustomerProfile p = lookup.active(id);
        Map<String, Object> details = new LinkedHashMap<>();
        boolean profileChanged = false;
        if (req.name() != null && !req.name().strip().equals(p.getFullName())) {
            details.put("name", req.name().strip());
            p.setFullName(req.name().strip());
            profileChanged = true;
        }
        if (req.lang() != null && !req.lang().equals(p.getPreferredLanguage())) {
            details.put("lang", req.lang());
            p.setPreferredLanguage(req.lang());
            profileChanged = true;
        }
        String action = "customer.update";
        String summary = "Updated " + (p.getFullName() == null ? CustomerIds.format(id) : p.getFullName());
        String reason = req.reason() == null || req.reason().isBlank() ? null : req.reason().strip();
        if (reason != null && reason.length() > 500) throw ApiException.validation("reason", "Keep the reason under 500 characters");
        if (req.blocked() != null && req.blocked() != p.isBlocked()) {
            boolean block = req.blocked();
            p.setBlocked(block);
            p.setBlockedReason(block ? (reason == null ? "Blocked by staff" : reason) : null);
            details.put("blocked", block);
            if (reason != null) details.put("reason", reason);
            action = block ? "customer.block" : "customer.unblock";
            summary = (block ? "Blocked customer " : "Unblocked customer ") + CustomerIds.format(id);
            profiles.saveAndFlush(p);
            identity.updateStatus(id, block ? "blocked" : "active");
        } else if (Boolean.TRUE.equals(req.blocked()) && reason != null) {
            p.setBlockedReason(reason);
            details.put("reason", reason);
            action = "customer.block";
            summary = "Changed the block reason of " + CustomerIds.format(id);
        }
        if (!details.isEmpty()) {
            audit.record(action, "customer", CustomerIds.format(id), summary, details);
            if (profileChanged) accountService.publishProfileChanged(p, null, null);
        }
        return new UpdateResponse(CustomerIds.format(id), p.isBlocked(), p.status());
    }

    /** "Write a note first." when empty; longer notes are cut to 500 characters. Newest first (index 0). */
    @Transactional
    public NoteView addNote(String externalId, NoteRequest req, CurrentUser staff) {
        Long id = CustomerIds.parse(externalId);
        if (req == null || req.text() == null || req.text().isBlank()) throw ApiException.validation("text", "Write a note first.");
        lookup.active(id);
        String text = req.text().strip();
        if (text.length() > NOTE_MAX) text = text.substring(0, NOTE_MAX);
        CustomerNote n = notes.saveAndFlush(new CustomerNote(id, text, staff.requireUserId(), staff.displayName()));
        audit.record("customer.note", "customer", CustomerIds.format(id), "Customer note: " + CustomerIds.format(id), Map.of("text", n.getBody()));
        return new NoteView(0, n.getBody(), n.getStaffName(), n.getCreatedAt() == null ? OffsetDateTime.now() : n.getCreatedAt(), "staff");
    }

    /** index counts in the newest-first order the admin page shows (0 = newest). */
    @Transactional
    public void deleteNote(String externalId, int index) {
        Long id = CustomerIds.parse(externalId);
        lookup.active(id);
        List<CustomerNote> list = notes.findByCustomerIdOrderByCreatedAtDescIdDesc(id);
        if (index < 0 || index >= list.size()) throw ApiException.notFound("note", index);
        CustomerNote n = list.get(index);
        notes.delete(n);
        audit.record("customer.note.delete", "customer", CustomerIds.format(id), "Customer note removed: " + CustomerIds.format(id),
                Map.of("text", n.getBody(), "by", n.getStaffName()));
    }

    private List<NoteView> noteViews(Long id) {
        List<CustomerNote> list = notes.findByCustomerIdOrderByCreatedAtDescIdDesc(id);
        return IntStream.range(0, list.size())
                .mapToObj(i -> new NoteView(i, list.get(i).getBody(), list.get(i).getStaffName(), list.get(i).getCreatedAt(), "staff"))
                .toList();
    }
}
