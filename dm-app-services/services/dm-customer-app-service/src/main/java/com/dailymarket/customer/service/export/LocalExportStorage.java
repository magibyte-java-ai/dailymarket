package com.dailymarket.customer.service.export;

import com.dailymarket.customer.config.ExportProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Comparator;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Dev storage: files under EXPORT_LOCAL_DIR, downloaded through dm-customer-app-service's
 * {@code GET /me/export/download?key=&exp=&sig=} (an HMAC-signed, expiring link, so the browser can open it without
 * the access token, like an S3 presigned URL).
 */
public class LocalExportStorage implements ExportStorage {

    private static final Logger log = LoggerFactory.getLogger(LocalExportStorage.class);
    private static final Pattern SAFE_KEY = Pattern.compile("^\\d{1,19}/\\d{1,19}\\.json$");

    private final Path root;
    private final String baseUrl;
    private final byte[] signingKey;
    private final Clock clock;

    public LocalExportStorage(ExportProperties.Local cfg, Clock clock) {
        String dir = cfg.dir() == null || cfg.dir().isBlank()
                ? Path.of(System.getProperty("java.io.tmpdir"), "dm-exports").toString() : cfg.dir();
        this.root = Path.of(dir).toAbsolutePath().normalize();
        this.baseUrl = cfg.publicBaseUrl().replaceAll("/+$", "");
        if (cfg.signingKey() == null || cfg.signingKey().isBlank()) {
            log.warn("EXPORT_SIGNING_KEY not set: export download links are signed with a random key and stop working after a restart (dev only)");
            byte[] k = new byte[32];
            new SecureRandom().nextBytes(k);
            this.signingKey = k;
        } else {
            this.signingKey = cfg.signingKey().getBytes(StandardCharsets.UTF_8);
        }
        this.clock = clock;
        log.info("PDPA export files are stored on local disk in {}", root);
    }

    @Override
    public Stored put(String key, byte[] json, Duration ttl) {
        Path file = resolve(key).orElseThrow(() -> new IllegalArgumentException("Bad export key " + key));
        try {
            Files.createDirectories(file.getParent());
            Path tmp = Files.createTempFile(file.getParent(), "export", ".tmp");
            Files.write(tmp, json);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't write export " + key, e);
        }
        long exp = clock.instant().plus(ttl).getEpochSecond();
        String url = baseUrl + "/me/export/download?key=" + URLEncoder.encode(key, StandardCharsets.UTF_8) + "&exp=" + exp
                + "&sig=" + sign(key, exp);
        return new Stored(url, OffsetDateTime.ofInstant(Instant.ofEpochSecond(exp), ZoneOffset.UTC));
    }

    /** The file behind a download link, if the signature is valid and the link hasn't expired. */
    public Optional<Path> open(String key, long exp, String sig) {
        if (key == null || sig == null || exp < clock.instant().getEpochSecond()) return Optional.empty();
        if (!MessageDigest.isEqual(sign(key, exp).getBytes(StandardCharsets.UTF_8), sig.getBytes(StandardCharsets.UTF_8))) {
            return Optional.empty();
        }
        return resolve(key).filter(Files::isRegularFile);
    }

    @Override
    public void delete(String key) {
        resolve(key).ifPresent(p -> {
            try {
                Files.deleteIfExists(p);
            } catch (IOException e) {
                log.warn("Can't delete export {}: {}", key, e.toString());
            }
        });
    }

    @Override
    public void deleteCustomer(Long customerId) {
        Path dir = root.resolve(String.valueOf(customerId)).normalize();
        if (!dir.startsWith(root) || !Files.isDirectory(dir)) return;
        try (Stream<Path> files = Files.walk(dir)) {
            files.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    log.warn("Can't delete {}: {}", p, e.toString());
                }
            });
        } catch (IOException e) {
            log.warn("Can't delete exports of customer {}: {}", customerId, e.toString());
        }
    }

    String sign(String key, long exp) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingKey, "HmacSHA256"));
            byte[] h = mac.doFinal((key + "|" + exp).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(h);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Optional<Path> resolve(String key) {
        if (key == null || !SAFE_KEY.matcher(key).matches()) return Optional.empty();
        Path p = root.resolve(key).normalize();
        return p.startsWith(root) ? Optional.of(p) : Optional.empty();
    }
}
