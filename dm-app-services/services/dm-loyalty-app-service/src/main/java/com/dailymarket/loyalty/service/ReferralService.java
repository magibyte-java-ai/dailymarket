package com.dailymarket.loyalty.service;

import com.dailymarket.loyalty.config.LoyaltyProperties;
import com.dailymarket.loyalty.domain.LoyaltySettings;
import com.dailymarket.loyalty.domain.Referral;
import com.dailymarket.loyalty.domain.ReferralCode;
import com.dailymarket.loyalty.domain.ReferralInvite;
import com.dailymarket.loyalty.domain.ReferralStatus;
import com.dailymarket.loyalty.domain.WalletTxnType;
import com.dailymarket.loyalty.dto.LoyaltyDtos.Invite;
import com.dailymarket.loyalty.dto.LoyaltyDtos.InviteRequest;
import com.dailymarket.loyalty.dto.LoyaltyDtos.RedeemRequest;
import com.dailymarket.loyalty.dto.LoyaltyDtos.RedeemResponse;
import com.dailymarket.loyalty.dto.LoyaltyDtos.Redeemed;
import com.dailymarket.loyalty.dto.LoyaltyDtos.ReferralView;
import com.dailymarket.loyalty.dto.LoyaltyDtos.WalletBalanceView;
import com.dailymarket.loyalty.repository.LedgerRepository;
import com.dailymarket.loyalty.repository.ReferralCodeRepository;
import com.dailymarket.loyalty.repository.ReferralInviteRepository;
import com.dailymarket.loyalty.repository.ReferralRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * referral.get / invite / redeem, following the storefront's rules:
 * <ul>
 *   <li>redeeming a friend's code credits the new customer's wallet with the referral reward right away
 *       ("welcome credit", wallet entry type referral, reference referral/&lt;id&gt;-welcome) and shows them as
 *       "joined" in the friend's invites;</li>
 *   <li>the friend (referrer) earns the same reward when that first order is delivered and meets the minimum
 *       (LoyaltyEventService#onOrderDelivered), when the invite turns "completed";</li>
 *   <li>errors, checked in this order: ALREADY_REDEEMED (409), OWN_CODE (400), NOT_FOUND (404), each with fields.code.</li>
 * </ul>
 */
@Service
public class ReferralService {

    private static final SecureRandom RANDOM = new SecureRandom();
    static final String WELCOME_SUFFIX = "-welcome";

    private final ReferralCodeRepository codes;
    private final ReferralRepository referrals;
    private final ReferralInviteRepository invites;
    private final LedgerRepository ledger;
    private final LedgerService ledgerService;
    private final SettingsService settings;
    private final LoyaltyProperties props;
    private final Clock clock;

    public ReferralService(ReferralCodeRepository codes, ReferralRepository referrals, ReferralInviteRepository invites,
                           LedgerRepository ledger, LedgerService ledgerService, SettingsService settings,
                           LoyaltyProperties props, Clock clock) {
        this.codes = codes;
        this.referrals = referrals;
        this.invites = invites;
        this.ledger = ledger;
        this.ledgerService = ledgerService;
        this.settings = settings;
        this.props = props;
        this.clock = clock;
    }

    @Transactional
    public ReferralView get(Long customerId) {
        LoyaltySettings s = settings.current();
        ReferralCode code = ensureCode(customerId, null);
        Redeemed redeemed = referrals.findByRefereeCustomerId(customerId)
                .map(r -> new Redeemed(codes.findById(r.getReferralCodeId()).map(ReferralCode::getCode).orElse(null),
                        r.getStatus().dbValue(), r.getCreatedAt()))
                .orElse(null);
        List<Referral> mine = referrals.findByReferralCodeIdOrderByCreatedAtDesc(code.getId());
        Map<Long, Referral> byId = new java.util.HashMap<>();
        mine.forEach(r -> byId.put(r.getId(), r));
        List<Invite> list = new ArrayList<>();
        Set<Long> linked = new HashSet<>();
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        for (ReferralInvite i : invites.findByReferralCodeIdOrderByCreatedAtDesc(code.getId())) {
            Referral r = i.getReferralId() == null ? null : byId.get(i.getReferralId());
            if (r != null) linked.add(r.getId());
            BigDecimal reward = "completed".equals(i.getStatus()) ? (r != null ? r.getRewardAmount() : s.getReferralRewardAmount()) : zero;
            list.add(new Invite(i.getInviteeName() != null ? i.getInviteeName() : i.getInviteeContact(), i.getStatus(), reward, i.getCreatedAt()));
        }
        BigDecimal earned = zero;
        for (Referral r : mine) {
            boolean completed = r.getStatus() == ReferralStatus.COMPLETED;
            if (completed) earned = earned.add(r.getRewardAmount());
            if (!linked.contains(r.getId())) {
                list.add(new Invite("A friend", r.getStatus().dbValue(), completed ? r.getRewardAmount() : zero, r.getCreatedAt()));
            }
        }
        list.sort(Comparator.comparing(Invite::at, Comparator.nullsLast(Comparator.reverseOrder())));
        return new ReferralView(code.getCode(), s.getReferralRewardAmount(), s.getReferralMinOrderAmount(),
                props.shareUrl(code.getCode()), redeemed, earned, list);
    }

    /** to: an e-mail (stored lower-case) or a Malaysian mobile (stored as 01xxxxxxxx). 201 with reward 0. */
    @Transactional
    public Invite invite(Long customerId, InviteRequest req) {
        String who = Contacts.normalize(req.to());
        if (who == null) throw ApiException.validation("to", "Enter your friend's e-mail or Malaysian mobile number");
        if (who.equals(Contacts.callerEmail()) || who.equals(Contacts.callerPhone())) {
            throw ApiException.validation("to", "That's you! Invite a friend instead.");
        }
        ReferralCode code = ensureCode(customerId, null);
        if (ledger.inviteExists(code.getId(), who)) {
            throw new ApiException(ErrorCode.CONFLICT, "ALREADY_INVITED", "You already invited this friend.",
                    Map.of("to", "You already invited this friend."));
        }
        ReferralInvite saved = invites.saveAndFlush(new ReferralInvite(code.getId(), who));   // race → uq_referral_invites_contact
        return new Invite(who, saved.getStatus(), BigDecimal.ZERO.setScale(2),
                saved.getCreatedAt() == null ? OffsetDateTime.now(clock) : saved.getCreatedAt());
    }

    @Transactional
    public RedeemResponse redeem(Long customerId, String customerName, RedeemRequest req) {
        String entered = req.code().strip().toUpperCase(Locale.ROOT);
        if (referrals.findByRefereeCustomerId(customerId).isPresent()) {
            throw codeError(ErrorCode.CONFLICT, "ALREADY_REDEEMED", "You already used a referral code.");
        }
        ReferralCode own = codes.findByCustomerId(customerId).orElse(null);
        if (own != null && own.getCode().equalsIgnoreCase(entered)) {
            throw codeError(ErrorCode.VALIDATION_FAILED, "OWN_CODE", "You can't use your own code.");
        }
        ReferralCode code = codes.findByCode(entered)
                .orElseThrow(() -> codeError(ErrorCode.NOT_FOUND, "NOT_FOUND", "That referral code is not valid."));
        ledger.ensureAccounts(customerId);
        LoyaltySettings s = settings.current();
        Referral r = referrals.saveAndFlush(new Referral(code.getId(), customerId, s.getReferralRewardAmount()));
        linkInvite(code.getId(), r.getId(), customerName);
        BigDecimal credited = creditWelcome(customerId, r.getId(), code.getCode());
        BigDecimal balance = ledger.walletBalance(customerId);
        String message = credited.signum() > 0
                ? "RM" + credited.setScale(2, RoundingMode.HALF_UP).toPlainString() + " added to your wallet."
                : "Code applied.";
        return new RedeemResponse(new WalletBalanceView(balance), message, new Redeemed(code.getCode(), r.getStatus().dbValue(), r.getCreatedAt()));
    }

    /**
     * The new customer's welcome credit (once per referral: the wallet reference is unique). Also used when the code
     * was given at sign-up (USER_REGISTERED). Returns the amount credited (0 when already credited or no reward).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public BigDecimal creditWelcome(Long refereeId, Long referralId, String code) {
        LoyaltySettings s = settings.current();
        BigDecimal reward = s.getReferralRewardAmount();
        if (reward == null || reward.signum() <= 0) return BigDecimal.ZERO;
        String note = "Welcome credit from referral code " + code + " (orders over RM"
                + s.getReferralMinOrderAmount().stripTrailingZeros().toPlainString() + ")";
        return ledgerService.wallet(refereeId, WalletTxnType.REFERRAL, reward, note, LedgerService.REF_REFERRAL,
                        referralId + WELCOME_SUFFIX, null)
                .map(LedgerService.WalletChange::amount).orElse(BigDecimal.ZERO);
    }

    /** Shows the new customer in the friend's invites: the matching e-mail/phone invite, else a new "joined" line. */
    private void linkInvite(Long codeId, Long referralId, String name) {
        String email = Contacts.callerEmail();
        String phone = Contacts.callerPhone();
        int linked = email == null && phone == null ? 0
                : invites.linkJoined(codeId, referralId, email == null ? phone : email, phone == null ? email : phone);
        if (linked == 0) {
            String contact = email != null ? email : phone != null ? phone : "referral-" + referralId;
            if (ledger.inviteExists(codeId, contact)) return;
            ReferralInvite i = new ReferralInvite(codeId, contact);
            i.setStatus("joined");
            i.setReferralId(referralId);
            i.setInviteeName(name == null || name.isBlank() ? "A friend" : name.strip());
            invites.save(i);
        }
    }

    private static ApiException codeError(ErrorCode code, String reason, String message) {
        return new ApiException(code, reason, message, Map.of("code", message));
    }

    /** The customer's code, created on first use: letters of the name (or "DM") + 2 digits, e.g. JOHNDAILY10. */
    @Transactional
    public ReferralCode ensureCode(Long customerId, String fullName) {
        var existing = codes.findByCustomerId(customerId);
        if (existing.isPresent()) return existing.get();
        String base = base(fullName, customerId);
        for (int attempt = 0; attempt < 20; attempt++) {
            String candidate = base + (attempt < 10 ? String.format("%02d", 10 + RANDOM.nextInt(90)) : String.valueOf(100000 + RANDOM.nextInt(900000)));
            if (!ledger.codeExists(candidate) && ledger.insertReferralCode(customerId, candidate)) break;
            if (codes.findByCustomerId(customerId).isPresent()) break;
        }
        return codes.findByCustomerId(customerId).orElseThrow(() -> new IllegalStateException("Couldn't create a referral code"));
    }

    static String base(String fullName, Long customerId) {
        String letters = fullName == null ? "" : fullName.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (letters.length() < 2) letters = "DM" + customerId;
        return letters.length() > 12 ? letters.substring(0, 12) : letters;
    }
}
