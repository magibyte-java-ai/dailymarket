package com.dailymarket.customer.service;

import com.dailymarket.customer.config.CustomerProperties;
import com.dailymarket.customer.domain.Consent;
import com.dailymarket.customer.repository.ConsentRepository;
import com.dailymarket.customer.repository.RegistrationRepository;
import com.dailymarket.platform.events.IdentityEvents.UserRegisteredEvent;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * USER_REGISTERED: create the profile with its defaults. Idempotent twice over: the listener's inbox check, and
 * ON CONFLICT DO NOTHING inserts (defaults are only added when the profile is created now).
 *
 * <p>Defaults: PDPA consent granted at sign-up (the sign-up form requires it), marketing not granted;
 * notification preferences: order updates by e-mail and push, stock alerts by e-mail and push, everything else off
 * (promotions stay off until the customer opts into marketing).
 */
@Service
public class RegistrationService {

    private static final Logger log = LoggerFactory.getLogger(RegistrationService.class);
    static final List<String> TOPICS = List.of("order", "promo", "stock");
    static final List<String> CHANNELS = List.of("email", "sms", "whatsapp", "push");
    static final Set<String> DEFAULT_ON = Set.of("order/email", "order/push", "stock/email", "stock/push");
    private static final Set<String> LANGUAGES = Set.of("en", "zh", "ms");

    private final RegistrationRepository registration;
    private final ConsentRepository consents;
    private final CustomerProperties props;

    public RegistrationService(RegistrationRepository registration, ConsentRepository consents, CustomerProperties props) {
        this.registration = registration;
        this.consents = consents;
        this.props = props;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean onUserRegistered(UserRegisteredEvent e) {
        if (e.userId() == null) throw new IllegalArgumentException("user.registered without userId");
        String lang = e.language() != null && LANGUAGES.contains(e.language()) ? e.language() : "en";
        String name = e.fullName() == null || e.fullName().isBlank() ? null : e.fullName().strip();
        if (name != null && name.length() > 120) name = name.substring(0, 120);
        if (!registration.insertProfile(e.userId(), name, lang)) {
            log.info("Profile {} already exists; user.registered ignored", e.userId());
            return false;
        }
        consents.save(new Consent(e.userId(), "pdpa", true, props.privacyPolicyVersion(), "signup"));
        consents.save(new Consent(e.userId(), "marketing", false, props.privacyPolicyVersion(), "signup"));
        for (String topic : TOPICS) {
            for (String channel : CHANNELS) {
                registration.insertPreference(e.userId(), topic, channel, DEFAULT_ON.contains(topic + "/" + channel));
            }
        }
        return true;
    }
}
