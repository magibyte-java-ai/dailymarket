package com.dailymarket.catalog.service.media;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

class S3MediaStorageTest {

    @Test
    void putUploadsTheBytesWithTypeSizeAndLongCaching() throws Exception {
        S3Client s3 = mock(S3Client.class);
        S3MediaStorage storage = new S3MediaStorage(s3, "dm-media-test");
        byte[] bytes = "fake-webp".getBytes(StandardCharsets.UTF_8);

        storage.put("products/abc.webp", bytes, "image/webp");

        ArgumentCaptor<PutObjectRequest> req = ArgumentCaptor.forClass(PutObjectRequest.class);
        ArgumentCaptor<RequestBody> body = ArgumentCaptor.forClass(RequestBody.class);
        verify(s3).putObject(req.capture(), body.capture());
        assertThat(req.getValue().bucket()).isEqualTo("dm-media-test");
        assertThat(req.getValue().key()).isEqualTo("products/abc.webp");
        assertThat(req.getValue().contentType()).isEqualTo("image/webp");
        assertThat(req.getValue().contentLength()).isEqualTo(bytes.length);
        assertThat(req.getValue().cacheControl()).isEqualTo("public, max-age=31536000, immutable");
        assertThat(body.getValue().contentStreamProvider().newStream().readAllBytes()).isEqualTo(bytes);
    }

    @Test
    void deleteRemovesTheObject() {
        S3Client s3 = mock(S3Client.class);
        new S3MediaStorage(s3, "dm-media-test").delete("banners/x.png");
        ArgumentCaptor<DeleteObjectRequest> req = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(s3).deleteObject(req.capture());
        assertThat(req.getValue().bucket()).isEqualTo("dm-media-test");
        assertThat(req.getValue().key()).isEqualTo("banners/x.png");
    }

    @Test
    void aBucketIsRequired() {
        assertThatThrownBy(() -> new S3MediaStorage(mock(S3Client.class), " "))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("MEDIA_S3_BUCKET");
    }

    @Test
    void uploadFailuresPropagateSoMediaServiceDoesNotWriteTheRow() {
        S3Client s3 = mock(S3Client.class);
        org.mockito.Mockito.when(s3.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenThrow(software.amazon.awssdk.services.s3.model.S3Exception.builder().message("denied").build());
        assertThatThrownBy(() -> new S3MediaStorage(s3, "b").put("k", new byte[] {1}, "image/png"))
                .hasMessageContaining("denied");
    }
}
