package com.dailymarket.content.service;

import com.dailymarket.content.config.Lang;
import com.dailymarket.content.domain.FaqItem;
import com.dailymarket.content.dto.FaqSaveRequest;
import com.dailymarket.content.dto.FaqSaveResult;
import com.dailymarket.content.dto.FaqView;
import com.dailymarket.content.repository.FaqItemRepository;
import com.dailymarket.content.repository.TranslationRepository;
import com.dailymarket.content.repository.TranslationRepository.Table;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** content.faq and admin.faq.save. */
@Service
public class FaqService {

    private final FaqItemRepository faq;
    private final TranslationRepository translations;
    private final AdminAudit audit;

    public FaqService(FaqItemRepository faq, TranslationRepository translations, AdminAudit audit) {
        this.faq = faq;
        this.translations = translations;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<FaqView> list(String lang) {
        List<FaqItem> items = faq.findByActiveTrueOrderBySortOrderAscIdAsc();
        Map<Long, Map<String, String>> tr = translations.find(Table.FAQ, items.stream().map(FaqItem::getId).toList(), lang);
        return items.stream().map(i -> {
            Map<String, String> t = tr.getOrDefault(i.getId(), Map.of());
            return new FaqView(Lang.pick(t.get("question"), i.getQuestion()), Lang.pick(t.get("answer"), i.getAnswer()));
        }).toList();
    }

    /** Replaces the FAQ: upserts by English question, sort = list order, removes the rest. */
    @Transactional
    public FaqSaveResult save(FaqSaveRequest req) {
        Map<String, FaqItem> existing = new LinkedHashMap<>();
        faq.findAllByOrderBySortOrderAscIdAsc().forEach(i -> existing.putIfAbsent(key(i.getQuestion()), i));
        Set<String> seen = new HashSet<>();
        List<FaqItem> kept = new ArrayList<>();
        int sort = 1;
        // prototype saveFaq: rows without a question are dropped; an answer may be empty
        List<FaqSaveRequest.Item> items = req.items().stream().filter(i -> i != null && i.q() != null && !i.q().isBlank()).toList();
        for (FaqSaveRequest.Item in : items) {
            String k = key(in.q());
            if (!seen.add(k)) throw ApiException.validation("items", "“" + in.q().trim() + "” is listed twice.");
            FaqItem item = existing.remove(k);
            if (item == null) item = new FaqItem();
            item.setQuestion(in.q().trim());
            item.setAnswer(in.a() == null ? "" : in.a().trim());
            item.setActive(in.active() == null || in.active());
            item.setSortOrder(sort++);
            kept.add(item);
        }
        faq.deleteAll(existing.values());
        List<FaqItem> saved = faq.saveAllAndFlush(kept);
        for (int i = 0; i < saved.size(); i++) {
            Map<String, FaqSaveRequest.Translation> i18n = items.get(i).i18n();
            Long id = saved.get(i).getId();
            for (String lang : TranslationRepository.LANGUAGES) {
                FaqSaveRequest.Translation t = i18n == null ? null : i18n.get(lang);
                Map<String, String> v = new HashMap<>();
                if (t != null) {
                    v.put("question", t.q() == null ? null : t.q().trim());
                    v.put("answer", t.a() == null ? "" : t.a().trim());
                }
                translations.upsert(Table.FAQ, id, lang, v);   // a blank question removes the translation
            }
        }
        audit.record("faq.update", "faq", "all", "Updated the help centre FAQ (" + saved.size() + " questions)",
                Map.of("count", saved.size(), "removed", existing.size()));
        return new FaqSaveResult(saved.size(), OffsetDateTime.now(), all());
    }

    /** content.faq?all=1 (admin editor): every question in English with its zh/ms translations. */
    @Transactional(readOnly = true)
    public List<FaqView> all() {
        List<FaqItem> items = faq.findAllByOrderBySortOrderAscIdAsc();
        Map<Long, Map<String, Map<String, String>>> tr = translations.findAll(Table.FAQ, items.stream().map(FaqItem::getId).toList());
        return items.stream().map(i -> {
            Map<String, FaqSaveRequest.Translation> i18n = new LinkedHashMap<>();
            tr.getOrDefault(i.getId(), Map.of()).forEach((lang, cols) -> i18n.put(lang, new FaqSaveRequest.Translation(cols.get("question"), cols.get("answer"))));
            return new FaqView(i.getQuestion(), i.getAnswer(), i18n);
        }).toList();
    }

    private static String key(String q) {
        return q.trim().toLowerCase(Locale.ROOT);
    }
}