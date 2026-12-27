package com.dailymarket.identity.config;

import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code dm.identity.*} (see application.yml). Secrets come only from the environment. */
@ConfigurationProperties(prefix = "dm.identity")
@Getter
@Setter
public class IdentityProperties {

    /** Dev only: fixed OTP code; when set no SMS is requested. */
    private String devOtpCode;
    /** Dev only: log password-reset / invite links. */
    private boolean logLinks;
    /** OTP codes and rate limits: redis (default) | auto (dev: Redis if reachable, else memory) | memory. */
    private String stateStore = "redis";
    /** Prefix of identity's Redis keys. */
    private String redisKeyPrefix = "dm:identity:";

    private Jwt jwt = new Jwt();
    private Otp otp = new Otp();
    private Login login = new Login();
    private PasswordReset passwordReset = new PasswordReset();
    private Social social = new Social();

    @Getter
    @Setter
    public static class Jwt {
        private String privateKey;
        private boolean allowEphemeralKey;
        private Duration accessTokenTtl = Duration.ofMinutes(15);
        private Duration customerRefreshTtl = Duration.ofDays(30);
        private Duration staffRefreshTtl = Duration.ofDays(7);
    }

    @Getter
    @Setter
    public static class Otp {
        private Duration ttl = Duration.ofMinutes(5);
        private Duration resendAfter = Duration.ofSeconds(30);
        private int maxPerHour = 5;
        private int maxAttempts = 5;
        private int length = 6;
    }

    @Getter
    @Setter
    public static class Login {
        private int maxFailures = 5;
        private Duration window = Duration.ofMinutes(15);
        private Duration lockout = Duration.ofMinutes(15);
    }

    @Getter
    @Setter
    public static class PasswordReset {
        private Duration ttl = Duration.ofMinutes(30);
        private String linkBase = "https://www.dailymarket.com.my/reset-password?token=";
        private String inviteLinkBase = "https://www.dailymarket.com.my/reset-password?token=";
        private Duration inviteTtl = Duration.ofDays(7);
    }

    @Getter
    @Setter
    public static class Social {
        private Google google = new Google();
        private Github github = new Github();
        private Duration connectTimeout = Duration.ofSeconds(2);
        private Duration readTimeout = Duration.ofSeconds(5);
    }

    @Getter
    @Setter
    public static class Google {
        private String clientId;
        /** For the authorization-code flow (the web app redirects to Google and sends back ?code=). */
        private String clientSecret;
        private String tokenUri = "https://oauth2.googleapis.com/token";
        private String jwkSetUri = "https://www.googleapis.com/oauth2/v3/certs";
    }

    @Getter
    @Setter
    public static class Github {
        private String clientId;
        private String clientSecret;
        private String tokenUri = "https://github.com/login/oauth/access_token";
        private String apiBase = "https://api.github.com";
    }
}
