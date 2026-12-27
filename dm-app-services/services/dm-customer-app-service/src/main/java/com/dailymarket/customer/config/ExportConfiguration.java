package com.dailymarket.customer.config;

import com.dailymarket.customer.service.export.ExportStorage;
import com.dailymarket.customer.service.export.LocalExportStorage;
import com.dailymarket.customer.service.export.S3ExportStorage;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** PDPA export storage (EXPORT_STORAGE = local | s3) and the scheduler for the export worker. */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(ExportProperties.class)
public class ExportConfiguration {

    @Bean
    public ExportStorage exportStorage(ExportProperties props, Clock clock) {
        return switch (props.storage() == null ? "local" : props.storage().strip().toLowerCase()) {
            case "s3" -> S3ExportStorage.create(props.s3(), clock);
            case "local" -> new LocalExportStorage(props.local(), clock);
            default -> throw new IllegalStateException("EXPORT_STORAGE should be local or s3, not " + props.storage());
        };
    }
}
