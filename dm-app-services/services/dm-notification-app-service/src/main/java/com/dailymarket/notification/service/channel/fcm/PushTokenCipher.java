package com.dailymarket.notification.service.channel.fcm;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Seals / opens device_tokens.token_encrypted: AES-256-GCM, stored as 12-byte IV || ciphertext+tag.
 * The key (NOTIFY_PUSH_TOKEN_KEY, base64 of 32 bytes) comes from the environment / secret store.
 */
public final class PushTokenCipher {

    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKeySpec key;

    private PushTokenCipher(byte[] key) {
        if (key.length != 32) throw new IllegalStateException("NOTIFY_PUSH_TOKEN_KEY must be 32 bytes (base64)");
        this.key = new SecretKeySpec(key, "AES");
    }

    public static PushTokenCipher fromBase64Key(String base64) {
        return new PushTokenCipher(Base64.getDecoder().decode(base64.trim()));
    }

    public byte[] seal(String token) {
        try {
            byte[] iv = new byte[IV_BYTES];
            RANDOM.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ct = c.doFinal(token.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public String open(byte[] sealed) {
        if (sealed == null || sealed.length <= IV_BYTES) throw new IllegalArgumentException("Not a sealed token");
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES));
            return new String(c.doFinal(sealed, IV_BYTES, sealed.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("Device token can't be decrypted with NOTIFY_PUSH_TOKEN_KEY", e);
        }
    }
}
