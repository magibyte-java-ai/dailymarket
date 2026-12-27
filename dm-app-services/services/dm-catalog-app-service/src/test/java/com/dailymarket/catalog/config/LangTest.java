package com.dailymarket.catalog.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LangTest {
    @Test
    void resolvesFirstSupportedLanguageAndFallsBackToEnglish() {
        assertThat(Lang.resolve(null)).isEqualTo("en");
        assertThat(Lang.resolve("zh-CN,zh;q=0.9,en;q=0.8")).isEqualTo("zh");
        assertThat(Lang.resolve("fr-FR, ms;q=0.5")).isEqualTo("ms");
        assertThat(Lang.resolve("de")).isEqualTo("en");
        assertThat(Lang.pick(null, "Fish")).isEqualTo("Fish");
        assertThat(Lang.pick("Ikan", "Fish")).isEqualTo("Ikan");
    }
}