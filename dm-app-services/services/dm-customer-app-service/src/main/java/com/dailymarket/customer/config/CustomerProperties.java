package com.dailymarket.customer.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code dm.customer.*}.
 *
 * @param privacyPolicyVersion version recorded with PDPA/marketing consents
 * @param cookiePolicyVersion  version recorded with cookie choices
 * @param encryptionKey        base64 AES-256 key for e-Invoice TIN/ID numbers (env DM_CUSTOMER_ENCRYPTION_KEY)
 * @param encryptionRequired   fail at startup when the key is missing (staging/prod)
 */
@ConfigurationProperties(prefix = "dm.customer")
public record CustomerProperties(
        @DefaultValue("privacy-v2") String privacyPolicyVersion,
        @DefaultValue("cookies-v1") String cookiePolicyVersion,
        String encryptionKey,
        @DefaultValue("false") boolean encryptionRequired) {
}
