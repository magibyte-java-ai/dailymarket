package com.dailymarket.order.document;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Development storage: files under {@code localDir}, served by {@link DocumentController} at
 * {@code {publicBaseUrl}/documents/{key}?expires=...&sig=...} (HMAC-SHA256 of key + expiry, so a link can't be
 * guessed or reused after it expires).
 */
public class LocalDocumentStorage implements DocumentStorage {

    private static final Pattern KEY = Pattern.compile("^(receipts|slips)/DM-[0-9]{6,}\\.pdf$");

    private final Path root;
    private final String publicBaseUrl;
    private final byte[] signingKey;
    private final Clock clock;

    public LocalDocumentStorage(DocumentProperties props, Clock clock) {
        this.root = Path.of(props.localDir()).toAbsolutePath().normalize();
        this.publicBaseUrl = props.publicBaseUrl().replaceAll("/+$", "");
        String key = props.signingKey() == null || props.signingKey().isBlank() ? "dev-only-documents-key" : props.signingKey();
        this.signingKey = key.getBytes(StandardCharsets.UTF_8);
        this.clock = clock;
    }

    public static boolean validKey(String key) {
        return key != null && KEY.matcher(key).matches();
    }

    @Override
    public void put(String key, byte[] content, String contentType) {
        Path file = resolve(key);
        try {
            Files.createDirectories(file.getParent());
            Path tmp = Files.createTempFile(file.getParent(), "doc", ".tmp");
            Files.write(tmp, content);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not store " + key, e);
        }
    }

    @Override
    public String url(String key, Duration ttl) {
        long expires = clock.instant().plus(ttl).getEpochSecond();
        return publicBaseUrl + "/documents/" + key + "?expires=" + expires + "&sig=" + sign(key, expires);
    }

    /** The file if the link is genuine and not expired. */
    public Optional<byte[]> read(String key, long expires, String sig) {
        if (!validKey(key) || sig == null || expires < clock.instant().getEpochSecond()) return Optional.empty();
        if (!MessageDigest.isEqual(sign(key, expires).getBytes(StandardCharsets.UTF_8), sig.getBytes(StandardCharsets.UTF_8))) {
            return Optional.empty();
        }
        Path file = resolve(key);
        try {
            return Files.exists(file) ? Optional.of(Files.readAllBytes(file)) : Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    String sign(String key, long expires) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingKey, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((key + "|" + expires).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Path resolve(String key) {
        if (!validKey(key)) throw new IllegalArgumentException("Bad document key " + key);
        Path file = root.resolve(key).normalize();
        if (!file.startsWith(root)) throw new IllegalArgumentException("Bad document key " + key);
        return file;
    }
}
