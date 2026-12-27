package com.dailymarket.customer.service;

import com.dailymarket.customer.config.CustomerProperties;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Application-level encryption of sensitive columns (e-Invoice TIN and ID/BRN numbers): AES-256-GCM,
 * stored as {@code 0x01 | 12-byte IV | ciphertext+tag}. The key comes from {@code DM_CUSTOMER_ENCRYPTION_KEY}
 * (base64, 32 bytes). Without a key (local dev only) an ephemeral key is generated, so values written in one run
 * can't be read after a restart; those are shown masked.
 */
@Component
public class FieldCipher {

    private static final Logger log = LoggerFactory.getLogger(FieldCipher.class);
    private static final byte VERSION = 1;
    private static final String SAMPLE_PREFIX = "SAMPLE-ENCRYPTED:";   // database/seed sample rows
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKey key;

    public FieldCipher(CustomerProperties props) {
        String configured = props.encryptionKey();
        if (configured != null && !configured.isBlank()) {
            byte[] raw = Base64.getDecoder().decode(configured.trim());
            if (raw.length != 32) throw new IllegalStateException("DM_CUSTOMER_ENCRYPTION_KEY must be 32 bytes (base64)");
            this.key = new SecretKeySpec(raw, "AES");
        } else if (props.encryptionRequired()) {
            throw new IllegalStateException("DM_CUSTOMER_ENCRYPTION_KEY is required in this environment");
        } else {
            log.warn("DM_CUSTOMER_ENCRYPTION_KEY not set: using an ephemeral key (dev only)");
            this.key = generate();
        }
    }

    public byte[] encrypt(String plain) {
        try {
            byte[] iv = new byte[12];
            RANDOM.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(1 + iv.length + ct.length).put(VERSION).put(iv).put(ct).array();
        } catch (Exception e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    /** @return the plain value, or a masked placeholder when it can't be decrypted with the current key. */
    public String decrypt(byte[] stored) {
        if (stored == null) return null;
        String asText = new String(stored, StandardCharsets.UTF_8);
        if (asText.startsWith(SAMPLE_PREFIX)) return asText.substring(SAMPLE_PREFIX.length());
        try {
            if (stored.length < 1 + 12 + 16 || stored[0] != VERSION) return "••••";
            byte[] iv = Arrays.copyOfRange(stored, 1, 13);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
            return new String(c.doFinal(stored, 13, stored.length - 13), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("Can't decrypt a stored value (key rotated?)");
            return "••••";
        }
    }

    private static SecretKey generate() {
        try {
            KeyGenerator g = KeyGenerator.getInstance("AES");
            g.init(256);
            return g.generateKey();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
