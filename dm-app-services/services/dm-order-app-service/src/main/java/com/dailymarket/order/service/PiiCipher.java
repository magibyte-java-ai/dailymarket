package com.dailymarket.order.service;

import com.dailymarket.order.config.OrderProperties;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * AES-256-GCM for e-Invoice TIN / ID numbers (einvoice_requests.*_encrypted). The key is SHA-256 of
 * {@code dm.order.pii-key} (env DM_ORDER_PII_KEY); without a key, e-Invoice requests are refused.
 * Stored layout: 12-byte IV followed by ciphertext+tag.
 */
@Component
public class PiiCipher {

    private static final String SAMPLE_PREFIX = "SAMPLE-ENCRYPTED:";
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public PiiCipher(OrderProperties props) {
        this.key = props.piiKey() == null || props.piiKey().isBlank() ? null : new SecretKeySpec(sha256(props.piiKey()), "AES");
    }

    public boolean enabled() {
        return key != null;
    }

    public byte[] encrypt(String plain) {
        if (key == null) throw new IllegalStateException("dm.order.pii-key (DM_ORDER_PII_KEY) is not set");
        try {
            byte[] iv = new byte[12];
            random.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array();
        } catch (Exception e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    /** Decrypts; sample rows ("SAMPLE-ENCRYPTED:...") are read as is. Null if it can't be read. */
    public String decrypt(byte[] data) {
        if (data == null) return null;
        String asText = new String(data, StandardCharsets.UTF_8);
        if (asText.startsWith(SAMPLE_PREFIX)) return asText.substring(SAMPLE_PREFIX.length());
        if (key == null || data.length < 13) return null;
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, data, 0, 12));
            return new String(c.doFinal(data, 12, data.length - 12), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    /** "C1234567890" → "•••••••7890". */
    public static String mask(String v) {
        if (v == null) return null;
        if (v.length() <= 4) return "••••";
        return "•".repeat(v.length() - 4) + v.substring(v.length() - 4);
    }

    private static byte[] sha256(String s) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
