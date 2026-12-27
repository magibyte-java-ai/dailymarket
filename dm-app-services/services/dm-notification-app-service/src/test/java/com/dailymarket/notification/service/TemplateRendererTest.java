package com.dailymarket.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class TemplateRendererTest {

    TemplateRenderer renderer = new TemplateRenderer();

    @Test
    void replacesPlaceholdersAndDropsUnknownOnes() {
        assertThat(renderer.render("Order {{orderId}} is on the way with {{ driver }}.", Map.of("orderId", "DM-1", "driver", "Lee")))
                .isEqualTo("Order DM-1 is on the way with Lee.");
        assertThat(renderer.render("Order {{orderId}} was canceled. {{refundText}}", Map.of("orderId", "DM-1")))
                .isEqualTo("Order DM-1 was canceled.");
        assertThat(renderer.render("Cost {{amount}}", Map.of("amount", "RM$5\\1"))).isEqualTo("Cost RM$5\\1");
    }

    @Test
    void languagesAreNormalised() {
        assertThat(TemplateRenderer.normaliseLanguage("zh-CN")).isEqualTo("zh");
        assertThat(TemplateRenderer.normaliseLanguage("fr")).isEqualTo("en");
        assertThat(TemplateRenderer.normaliseLanguage(null)).isEqualTo("en");
    }
}
