package com.dailymarket.care.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.dailymarket.care.config.S3StorageProperties;
import com.dailymarket.care.config.StorageProperties;
import com.dailymarket.care.exception.FileTooLargeException;
import com.dailymarket.platform.error.ApiException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

class PhotoStorageTest {

    static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10};

    @Test
    void localStoresUnderTheFolderAndReturnsThePublicUrl(@TempDir Path dir) throws Exception {
        var storage = new LocalPhotoStorage(new StorageProperties("local", dir.toString(), "http://localhost:8093/media/", 1024L));
        String url = storage.store("claims", "tmp_abc.jpg", "image/jpeg", JPEG);
        assertThat(url).isEqualTo("http://localhost:8093/media/claims/tmp_abc.jpg");
        assertThat(Files.readAllBytes(dir.resolve("claims/tmp_abc.jpg"))).isEqualTo(JPEG);
        assertThat(storage.location()).startsWith("file:").endsWith("/");
    }

    @Test
    void localValidatesTypeSizeAndNames(@TempDir Path dir) {
        var storage = new LocalPhotoStorage(new StorageProperties("local", dir.toString(), null, 4L));
        assertThatThrownBy(() -> storage.store("claims", "a.gif", "image/gif", new byte[] {1})).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> storage.store("claims", "a.jpg", "image/jpeg", JPEG)).isInstanceOf(FileTooLargeException.class);
        assertThatThrownBy(() -> storage.store("../etc", "a.jpg", "image/jpeg", new byte[] {1})).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.store("claims", "../a.jpg", "image/jpeg", new byte[] {1})).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void s3PutsTheObjectAndReturnsTheCdnUrl() throws Exception {
        S3Client s3 = mock(S3Client.class);
        when(s3.putObject(any(PutObjectRequest.class), any(RequestBody.class))).thenReturn(PutObjectResponse.builder().build());
        var storage = new S3PhotoStorage(s3, new S3StorageProperties("dm-media", "ap-southeast-1", "https://cdn.example.com/", "/care/", null), 1024);

        String url = storage.store("claims", "tmp_abc.jpg", "image/jpeg", JPEG);

        assertThat(url).isEqualTo("https://cdn.example.com/care/claims/tmp_abc.jpg");
        ArgumentCaptor<PutObjectRequest> req = ArgumentCaptor.forClass(PutObjectRequest.class);
        ArgumentCaptor<RequestBody> body = ArgumentCaptor.forClass(RequestBody.class);
        verify(s3).putObject(req.capture(), body.capture());
        assertThat(req.getValue().bucket()).isEqualTo("dm-media");
        assertThat(req.getValue().key()).isEqualTo("care/claims/tmp_abc.jpg");
        assertThat(req.getValue().contentType()).isEqualTo("image/jpeg");
        assertThat(req.getValue().contentLength()).isEqualTo(JPEG.length);
        assertThat(req.getValue().cacheControl()).contains("immutable");
        try (var in = body.getValue().contentStreamProvider().newStream()) {
            assertThat(in.readAllBytes()).isEqualTo(JPEG);
        }
    }

    @Test
    void s3UrlWithoutCdn() {
        assertThat(new S3StorageProperties("b", "ap-southeast-1", null, null, null).publicBaseUrl())
                .isEqualTo("https://b.s3.ap-southeast-1.amazonaws.com");
        assertThat(new S3StorageProperties("b", "us-east-1", "", "", "http://localhost:9000/").publicBaseUrl())
                .isEqualTo("http://localhost:9000/b");
        assertThat(new S3StorageProperties("b", "r", null, "x", null).keyPrefix()).isEqualTo("x/");
    }

    @Test
    void s3ValidatesBeforeUploadingAndMapsFailuresTo503() {
        S3Client s3 = mock(S3Client.class);
        var storage = new S3PhotoStorage(s3, new S3StorageProperties("dm-media", "ap-southeast-1", null, null, null), 4);
        assertThatThrownBy(() -> storage.store("claims", "a.txt", "text/plain", "hi".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> storage.store("claims", "a.jpg", "image/jpeg", JPEG)).isInstanceOf(FileTooLargeException.class);
        verifyNoInteractions(s3);

        when(s3.putObject(any(PutObjectRequest.class), any(RequestBody.class))).thenThrow(SdkClientException.create("down"));
        assertThatThrownBy(() -> storage.store("claims", "a.jpg", "image/jpeg", new byte[] {1, 2}))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("DEPENDENCY_UNAVAILABLE");
    }

    @Test
    void s3NeedsABucket() {
        assertThatThrownBy(() -> new S3PhotoStorage(mock(S3Client.class), new S3StorageProperties(" ", "r", null, null, null), 1))
                .isInstanceOf(IllegalStateException.class);
    }
}
