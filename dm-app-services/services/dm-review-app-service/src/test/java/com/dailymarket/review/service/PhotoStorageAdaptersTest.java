package com.dailymarket.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.dailymarket.platform.error.ApiException;
import com.dailymarket.review.config.StorageProperties;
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

class PhotoStorageAdaptersTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x01, 0x02};

    private static StorageProperties s3Props(String cdn, String prefix, String endpoint) {
        return new StorageProperties("s3", null, cdn, 1024L, new StorageProperties.S3("dm-media", "ap-southeast-1", prefix, endpoint, endpoint != null));
    }

    @Test
    void s3PutsThePhotoWithTypeAndCacheHeadersAndReturnsTheCdnUrl() {
        S3Client s3 = mock(S3Client.class);
        when(s3.putObject(any(PutObjectRequest.class), any(RequestBody.class))).thenReturn(PutObjectResponse.builder().build());
        S3PhotoStorage storage = new S3PhotoStorage(s3, s3Props("https://cdn.dailymarket.com.my/", "/media/", null));

        String url = storage.store("reviews", "tmp_abc.jpg", "image/jpeg", JPEG);

        assertThat(url).isEqualTo("https://cdn.dailymarket.com.my/media/reviews/tmp_abc.jpg");
        ArgumentCaptor<PutObjectRequest> req = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3).putObject(req.capture(), any(RequestBody.class));
        assertThat(req.getValue().bucket()).isEqualTo("dm-media");
        assertThat(req.getValue().key()).isEqualTo("media/reviews/tmp_abc.jpg");
        assertThat(req.getValue().contentType()).isEqualTo("image/jpeg");
        assertThat(req.getValue().contentLength()).isEqualTo(JPEG.length);
        assertThat(req.getValue().cacheControl()).contains("immutable");
    }

    @Test
    void s3WithoutCdnUsesTheBucketUrl() {
        S3Client s3 = mock(S3Client.class);
        assertThat(new S3PhotoStorage(s3, s3Props(null, null, null)).store("reviews", "a.png", "image/png", JPEG))
                .isEqualTo("https://dm-media.s3.ap-southeast-1.amazonaws.com/reviews/a.png");
        assertThat(new S3PhotoStorage(s3, s3Props("", "", "http://localhost:9000/")).store("reviews", "a.png", "image/png", JPEG))
                .isEqualTo("http://localhost:9000/dm-media/reviews/a.png");
    }

    @Test
    void s3RefusesWrongTypesOversizedFilesAndUnsafeNames() {
        S3Client s3 = mock(S3Client.class);
        S3PhotoStorage storage = new S3PhotoStorage(s3, s3Props(null, null, null));
        assertThatThrownBy(() -> storage.store("reviews", "a.svg", "image/svg+xml", JPEG)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.store("reviews", "a.jpg", "image/jpeg", new byte[2048])).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.store("..", "a.jpg", "image/jpeg", JPEG)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.store("reviews", "../a.jpg", "image/jpeg", JPEG)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(s3);
    }

    @Test
    void s3FailureIsA503AndABucketIsRequired() {
        S3Client s3 = mock(S3Client.class);
        when(s3.putObject(any(PutObjectRequest.class), any(RequestBody.class))).thenThrow(SdkClientException.create("no route"));
        assertThatThrownBy(() -> new S3PhotoStorage(s3, s3Props(null, null, null)).store("reviews", "a.jpg", "image/jpeg", JPEG))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("DEPENDENCY_UNAVAILABLE");
        assertThatThrownBy(() -> new S3PhotoStorage(s3, new StorageProperties("s3", null, null, null, null)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("MEDIA_S3_BUCKET");
    }

    @Test
    void keyPrefixIsNormalised() {
        assertThat(S3PhotoStorage.prefix(null)).isEmpty();
        assertThat(S3PhotoStorage.prefix(" / ")).isEmpty();
        assertThat(S3PhotoStorage.prefix("/dm/media//")).isEqualTo("dm/media/");
    }

    @Test
    void localWritesTheFileAndReturnsItsUrl(@TempDir Path dir) throws Exception {
        LocalPhotoStorage storage = new LocalPhotoStorage(new StorageProperties("local", dir.toString(), "http://localhost:8092/media/", null, null));
        String url = storage.store("reviews", "tmp_1.jpg", "image/jpeg", JPEG);
        assertThat(url).isEqualTo("http://localhost:8092/media/reviews/tmp_1.jpg");
        assertThat(Files.readAllBytes(dir.resolve("reviews").resolve("tmp_1.jpg"))).isEqualTo(JPEG);
        assertThatThrownBy(() -> storage.store("reviews", "x.gif", "image/gif", JPEG)).isInstanceOf(IllegalArgumentException.class);
    }
}
