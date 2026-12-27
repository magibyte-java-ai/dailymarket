package com.dailymarket.identity.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** HTTP client for the identity providers (Google JWKS, GitHub OAuth/API), with explicit timeouts. */
@Configuration
public class SocialHttpConfiguration {

    @Bean
    @Qualifier("social")
    public SimpleClientHttpRequestFactory socialRequestFactory(IdentityProperties props) {
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(props.getSocial().getConnectTimeout());
        f.setReadTimeout(props.getSocial().getReadTimeout());
        return f;
    }

    @Bean
    @Qualifier("social")
    public RestClient socialRestClient(RestClient.Builder builder, @Qualifier("social") SimpleClientHttpRequestFactory factory) {
        return builder.clone()
                .requestFactory(factory)
                .defaultHeader("User-Agent", "DailyMarket-Identity")
                .build();
    }
}
