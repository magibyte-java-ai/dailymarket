package com.dailymarket.customer.service.export;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.customer.config.ExportProperties;
import com.dailymarket.customer.repository.ExportJobRepository;
import com.dailymarket.customer.repository.ExportJobRepository.Job;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DataExportWorkerTest {

    Clock clock = Clock.fixed(Instant.parse("2026-12-20T00:00:00Z"), ZoneOffset.UTC);
    ExportJobRepository jobs = mock(ExportJobRepository.class);
    DataExportAssembler assembler = mock(DataExportAssembler.class);
    ExportStorage storage = mock(ExportStorage.class);

    static ExportProperties props(boolean allowPartial) {
        return new ExportProperties(true, Duration.ofSeconds(10), 5, Duration.ofHours(24), Duration.ofMinutes(15), allowPartial,
                "local", new ExportProperties.Local(null, "http://gw/v1", "k"), new ExportProperties.S3(null, "ap-southeast-1", "exports/", null, false));
    }

    DataExportWorker worker(boolean allowPartial) {
        return new DataExportWorker(jobs, assembler, storage, props(allowPartial), new ObjectMapper().registerModule(new JavaTimeModule()), clock);
    }

    @Test
    void writesTheFileAndMarksTheRequestReady() {
        when(jobs.claim(eq(5), any())).thenReturn(List.of(new Job(7L, 1L)));
        when(assembler.assemble(1L)).thenReturn(new DataExportAssembler.Assembled(Map.of("profile", Map.of("name", "John")), List.of()));
        var stored = new ExportStorage.Stored("https://files/1/7.json", clock.instant().plus(Duration.ofHours(24)).atOffset(ZoneOffset.UTC));
        when(storage.put(eq("1/7.json"), any(), eq(Duration.ofHours(24)))).thenReturn(stored);
        when(jobs.markReady(7L, stored.url(), stored.expiresAt())).thenReturn(true);
        worker(false).run();
        verify(jobs).markReady(7L, "https://files/1/7.json", stored.expiresAt());
        verify(jobs, never()).markFailed(any());
    }

    @Test
    void missingSourcesFailTheRequestUnlessPartialIsAllowed() {
        when(jobs.claim(anyInt(), any())).thenReturn(List.of(new Job(8L, 2L)));
        when(assembler.assemble(2L)).thenReturn(new DataExportAssembler.Assembled(Map.of(), List.of("orders")));
        worker(false).run();
        verify(jobs).markFailed(8L);
        verify(storage, never()).put(any(), any(), any());
    }

    @Test
    void crashesMarkTheRequestFailedAndExpiredFilesAreRemoved() {
        when(jobs.claim(anyInt(), any())).thenReturn(List.of(new Job(9L, 3L)));
        when(assembler.assemble(3L)).thenThrow(new IllegalStateException("gone"));
        when(jobs.expired(any(), anyInt())).thenReturn(List.of(new Job(4L, 3L)));
        worker(true).run();
        verify(jobs).markFailed(9L);
        verify(storage).delete("3/4.json");
        verify(jobs).markExpired(4L);
    }

    @Test
    void localLinksAreSignedAndExpire(@TempDir Path dir) throws Exception {
        LocalExportStorage local = new LocalExportStorage(new ExportProperties.Local(dir.toString(), "http://gw/v1/", "secret"), clock);
        var stored = local.put("1/7.json", "{\"a\":1}".getBytes(StandardCharsets.UTF_8), Duration.ofHours(24));
        assertThat(stored.url()).startsWith("http://gw/v1/me/export/download?key=1%2F7.json&exp=");
        long exp = clock.instant().plus(Duration.ofHours(24)).getEpochSecond();
        String sig = local.sign("1/7.json", exp);
        assertThat(local.open("1/7.json", exp, sig)).hasValueSatisfying(p -> assertThat(p).hasContent("{\"a\":1}"));
        assertThat(local.open("1/7.json", exp, sig + "x")).isEmpty();
        assertThat(local.open("1/8.json", exp, sig)).isEmpty();
        assertThat(local.open("../1/7.json", exp, local.sign("../1/7.json", exp))).isEmpty();
        assertThat(local.open("1/7.json", clock.instant().getEpochSecond() - 1, local.sign("1/7.json", clock.instant().getEpochSecond() - 1))).isEmpty();
        local.deleteCustomer(1L);
        assertThat(Files.exists(dir.resolve("1/7.json"))).isFalse();
    }
}
