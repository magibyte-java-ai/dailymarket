package com.dailymarket.review.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PhotoServiceTest {

    @Test
    void detectsImagesByContent() {
        assertThat(PhotoService.imageType(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0})).isEqualTo("jpg");
        assertThat(PhotoService.imageType(new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0})).isEqualTo("png");
        assertThat(PhotoService.imageType("RIFF0000WEBPVP8 ".getBytes())).isEqualTo("webp");
        assertThat(PhotoService.imageType("<script>".getBytes())).isNull();
    }
}