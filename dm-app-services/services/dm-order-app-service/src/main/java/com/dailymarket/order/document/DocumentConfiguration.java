package com.dailymarket.order.document;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Picks the document storage: {@code DM_DOCUMENTS_STORAGE=local} (default) or {@code s3}. */
@Configuration
@EnableConfigurationProperties(DocumentProperties.class)
public class DocumentConfiguration {

    @Bean
    public DocumentStorage documentStorage(DocumentProperties props, Clock clock) {
        return "s3".equalsIgnoreCase(props.storage()) ? new S3DocumentStorage(props.s3()) : new LocalDocumentStorage(props, clock);
    }
}
