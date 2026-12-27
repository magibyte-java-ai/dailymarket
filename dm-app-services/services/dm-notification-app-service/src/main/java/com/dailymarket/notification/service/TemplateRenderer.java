package com.dailymarket.notification.service;

import com.dailymarket.notification.domain.NotificationTemplateContent;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Mustache-style {{placeholder}} substitution and content selection by channel and language. */
@Component
public class TemplateRenderer {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([A-Za-z0-9_.]+)\\s*}}");
    public static final String DEFAULT_LANGUAGE = "en";

    /** Unknown placeholders render as empty text; the result is trimmed and double spaces collapsed. */
    public String render(String template, Map<String, String> params) {
        if (template == null) return null;
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String value = params == null ? null : params.get(m.group(1));
            m.appendReplacement(out, Matcher.quoteReplacement(value == null ? "" : value));
        }
        m.appendTail(out);
        return out.toString().replaceAll(" {2,}", " ").replace(" .", ".").trim();
    }

    /** Best content for a channel: exact language, then English, then in-app in that language, then in-app English. */
    public Optional<NotificationTemplateContent> pick(List<NotificationTemplateContent> contents, String channel, String language) {
        String lang = language == null ? DEFAULT_LANGUAGE : language;
        return find(contents, channel, lang)
                .or(() -> find(contents, channel, DEFAULT_LANGUAGE))
                .or(() -> find(contents, NotificationTemplateContent.IN_APP, lang))
                .or(() -> find(contents, NotificationTemplateContent.IN_APP, DEFAULT_LANGUAGE));
    }

    private static Optional<NotificationTemplateContent> find(List<NotificationTemplateContent> contents, String channel, String lang) {
        return contents.stream().filter(c -> c.getChannel().equals(channel) && c.getLanguageCode().equals(lang)).findFirst();
    }

    /** "zh-CN" → "zh"; anything unsupported → "en". */
    public static String normaliseLanguage(String language) {
        if (language == null || language.isBlank()) return DEFAULT_LANGUAGE;
        String l = language.trim().toLowerCase();
        if (l.length() > 2) l = l.substring(0, 2);
        return switch (l) {
            case "zh", "ms", "en" -> l;
            default -> DEFAULT_LANGUAGE;
        };
    }
}
