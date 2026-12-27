package com.dailymarket.customer.service.export;

import com.dailymarket.customer.config.ExportProperties;
import com.dailymarket.customer.repository.ExportJobRepository;
import com.dailymarket.customer.repository.ExportJobRepository.Job;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * PDPA data-export worker. Every EXPORT_POLL_INTERVAL it claims queued {@code data_export_requests} (FOR UPDATE SKIP
 * LOCKED, so several instances can run it), gathers the customer's data ({@link DataExportAssembler}), writes a JSON
 * file to {@link ExportStorage} and stores the download URL and its expiry (status ready). Requests that can't be
 * completed become 'failed' (GET /me/export then starts a new one). Expired files are deleted (status expired).
 * Disable with EXPORT_WORKER_ENABLED=false (e.g. to run it in a single instance only).
 */
@Component
@ConditionalOnProperty(prefix = "dm.customer.export", name = "worker-enabled", havingValue = "true", matchIfMissing = true)
public class DataExportWorker {

    private static final Logger log = LoggerFactory.getLogger(DataExportWorker.class);

    private final ExportJobRepository jobs;
    private final DataExportAssembler assembler;
    private final ExportStorage storage;
    private final ExportProperties props;
    private final ObjectMapper json;
    private final Clock clock;

    public DataExportWorker(ExportJobRepository jobs, DataExportAssembler assembler, ExportStorage storage, ExportProperties props,
                            ObjectMapper objectMapper, Clock clock) {
        this.jobs = jobs;
        this.assembler = assembler;
        this.storage = storage;
        this.props = props;
        this.json = objectMapper.copy().enable(SerializationFeature.INDENT_OUTPUT).disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${dm.customer.export.poll-interval:PT10S}", initialDelayString = "${dm.customer.export.initial-delay:PT15S}")
    public void run() {
        OffsetDateTime now = OffsetDateTime.now(clock);
        List<Job> claimed = jobs.claim(Math.max(1, props.batchSize()), now.minus(props.staleAfter()));
        for (Job job : claimed) process(job);
        for (Job job : jobs.expired(now, 50)) {
            try {
                storage.delete(ExportStorage.key(job.customerId(), job.id()));
                jobs.markExpired(job.id());
            } catch (RuntimeException e) {
                log.warn("Can't remove expired export {}: {}", job.id(), e.toString());
            }
        }
    }

    /** One request: gather → write → ready, or failed. */
    void process(Job job) {
        try {
            DataExportAssembler.Assembled a = assembler.assemble(job.customerId());
            if (!a.unavailable().isEmpty() && !props.allowPartial()) {
                log.warn("Export {} of customer {} failed: {} unavailable", job.id(), job.customerId(), a.unavailable());
                jobs.markFailed(job.id());
                return;
            }
            byte[] bytes = json.writeValueAsBytes(a.data());
            String key = ExportStorage.key(job.customerId(), job.id());
            ExportStorage.Stored stored = storage.put(key, bytes, props.urlTtl());
            if (!jobs.markReady(job.id(), stored.url(), stored.expiresAt())) {
                storage.delete(key);   // the account was deleted (or the request removed) meanwhile
                return;
            }
            log.info("Export {} of customer {} ready ({} bytes{})", job.id(), job.customerId(), bytes.length,
                    a.unavailable().isEmpty() ? "" : ", partial: " + a.unavailable());
        } catch (Exception e) {
            log.warn("Export {} of customer {} failed: {}", job.id(), job.customerId(), e.toString());
            jobs.markFailed(job.id());
        }
    }
}
