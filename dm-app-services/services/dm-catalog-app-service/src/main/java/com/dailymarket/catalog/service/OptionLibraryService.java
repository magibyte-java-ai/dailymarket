package com.dailymarket.catalog.service;

import com.dailymarket.catalog.domain.OptionChoice;
import com.dailymarket.catalog.domain.OptionGroup;
import com.dailymarket.catalog.dto.OptionLibraryGroup;
import com.dailymarket.catalog.dto.OptionsSaveRequest;
import com.dailymarket.catalog.repository.OptionGroupRepository;
import com.dailymarket.catalog.repository.ProductOptionChoiceRepository;
import com.dailymarket.catalog.repository.ProductOptionGroupRepository;
import com.dailymarket.catalog.repository.TranslationRepository;
import com.dailymarket.catalog.repository.TranslationRepository.Table;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** admin.options.get / admin.options.save: the option library (groups, choices, default prices). */
@Service
public class OptionLibraryService {

    private final OptionGroupRepository groups;
    private final ProductOptionGroupRepository productGroups;
    private final ProductOptionChoiceRepository productChoices;
    private final TranslationRepository translations;
    private final AdminAudit audit;

    public OptionLibraryService(OptionGroupRepository groups, ProductOptionGroupRepository productGroups,
                                ProductOptionChoiceRepository productChoices, TranslationRepository translations,
                                AdminAudit audit) {
        this.groups = groups;
        this.productGroups = productGroups;
        this.productChoices = productChoices;
        this.translations = translations;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<OptionLibraryGroup> get() {
        List<OptionGroup> all = groups.findAllWithChoices();
        Map<Long, Map<String, Map<String, String>>> gi = translations.findAll(Table.OPTION_GROUP, all.stream().map(OptionGroup::getId).toList());
        List<Long> choiceIds = all.stream().flatMap(g -> g.getChoices().stream()).map(OptionChoice::getId).toList();
        Map<Long, Map<String, Map<String, String>>> ci = translations.findAll(Table.OPTION_CHOICE, choiceIds);
        return all.stream().map(g -> new OptionLibraryGroup(
                g.getCode(), g.getName(), g.getSelectionType(), g.isCut(), names(gi.get(g.getId())),
                g.getChoices().stream().map(c -> new OptionLibraryGroup.Choice(
                        c.getCode(), c.getName(), c.getDefaultPrice(), c.isActive(), names(ci.get(c.getId())),
                        productChoices.countByOptionChoiceId(c.getId()))).toList(),
                productGroups.countByOptionGroupId(g.getId())))
                .toList();
    }

    /**
     * Saves the whole library. Groups and choices are matched by id (code); new ones get a code from their label.
     * Removing a group or choice that products still offer is refused with 409 IN_USE.
     */
    @Transactional
    public List<OptionLibraryGroup> save(OptionsSaveRequest req) {
        Map<String, String> fields = OptionRules.validate(req.groups());
        if (!fields.isEmpty()) throw ApiException.validation(fields);
        List<OptionGroup> before = groups.findAllWithChoices();
        Set<String> requested = new HashSet<>();
        req.groups().forEach(g -> { if (!OptionRules.isNew(g.id())) requested.add(g.id().trim().toLowerCase(Locale.ROOT)); });
        for (OptionGroup g : before) {
            if (g.isCut() && !requested.contains(g.getCode().toLowerCase(Locale.ROOT))) {
                throw ApiException.conflict("IN_USE", g.getName() + " is used for cut selection and can't be deleted.");
            }
        }
        Set<String> taken = new HashSet<>(requested);
        before.forEach(g -> taken.add(g.getCode().toLowerCase(Locale.ROOT)));
        List<String> codes = new ArrayList<>();
        for (OptionLibraryGroup in : req.groups()) {
            if (!OptionRules.isNew(in.id())) {
                codes.add(in.id().trim().toLowerCase(Locale.ROOT));
            } else {
                String code = ProductRules.uniqueId(in.label(), taken::contains, "group");
                taken.add(code);
                codes.add(code);
            }
        }
        long cutGroups = req.groups().stream().filter(g -> Boolean.TRUE.equals(g.isCut())).count();
        if (cutGroups > 1) throw ApiException.validation("groups", "Only one group can be the cutting type.");

        Map<String, OptionGroup> existing = new LinkedHashMap<>();
        groups.findAllWithChoices().forEach(g -> existing.put(g.getCode().toLowerCase(Locale.ROOT), g));
        Set<String> seen = new HashSet<>();
        List<OptionGroup> kept = new ArrayList<>();
        OptionGroup cutGroup = null;
        int sort = 1;
        for (int gi = 0; gi < req.groups().size(); gi++) {
            OptionLibraryGroup in = req.groups().get(gi);
            String code = codes.get(gi);
            if (!seen.add(code)) throw ApiException.validation("groups", "Group “" + code + "” is listed twice.");
            OptionGroup g = existing.remove(code);
            if (g == null) {
                g = new OptionGroup();
                g.setCode(code);
            }
            g.setName(in.label().trim());
            g.setSelectionType(in.type());
            boolean wantsCut = in.isCut() != null ? in.isCut() : g.isCut() && cutGroups == 0;
            if (wantsCut) cutGroup = g;
            g.setCut(false);                 // set after a flush, see below (one cut group: partial unique index)
            g.setSortOrder(sort++);
            applyChoices(g, in.choices() == null ? List.of() : in.choices());
            kept.add(g);
        }
        for (OptionGroup removed : existing.values()) {
            long used = productGroups.countByOptionGroupId(removed.getId());
            if (used > 0) {
                throw ApiException.conflict("IN_USE", removed.getName() + " is used on " + used + " product(s). Untick its options on those products first.");
            }
            groups.delete(removed);
        }
        groups.saveAllAndFlush(kept);
        if (cutGroup != null) {
            cutGroup.setCut(true);
            groups.flush();
        }
        for (int i = 0; i < kept.size(); i++) {
            OptionGroup g = kept.get(i);
            OptionLibraryGroup in = req.groups().get(i);
            if (in.i18n() != null) in.i18n().forEach((lang, name) -> translations.upsert(Table.OPTION_GROUP, g.getId(), lang, Map.of("name", name == null ? "" : name)));
            List<OptionLibraryGroup.Choice> choiceInputs = in.choices() == null ? List.of() : in.choices();
            for (OptionLibraryGroup.Choice c : choiceInputs) {
                if (c.i18n() == null) continue;
                g.getChoices().stream().filter(x -> x.getName().equalsIgnoreCase(c.label().trim())).findFirst().ifPresent(choice ->
                        c.i18n().forEach((lang, name) -> translations.upsert(Table.OPTION_CHOICE, choice.getId(), lang, Map.of("name", name == null ? "" : name))));
            }
        }
        audit.record("options.update", "option_library", "all", "Updated the product option library",
                Map.of("groups", kept.stream().map(OptionGroup::getCode).toList()));
        return get();
    }

    private void applyChoices(OptionGroup g, List<OptionLibraryGroup.Choice> inputs) {
        Map<String, OptionChoice> existing = new LinkedHashMap<>();
        g.getChoices().forEach(c -> existing.put(c.getCode().toLowerCase(Locale.ROOT), c));
        Set<String> seen = new HashSet<>();
        List<OptionChoice> result = new ArrayList<>();
        int sort = 1;
        for (OptionLibraryGroup.Choice in : inputs) {
            // choices are matched by label (the admin sends labels), then by id
            String label = in.label().trim();
            String code = existing.values().stream().filter(x -> x.getName().equalsIgnoreCase(label)).map(x -> x.getCode().toLowerCase(Locale.ROOT))
                    .findFirst().orElse(in.id() != null && existing.containsKey(in.id().toLowerCase(Locale.ROOT)) ? in.id().toLowerCase(Locale.ROOT) : null);
            if (code == null) {
                Set<String> used = new HashSet<>(existing.keySet());
                used.addAll(seen);
                g.getChoices().forEach(x -> used.add(x.getCode().toLowerCase(Locale.ROOT)));
                code = ProductRules.uniqueId(label, used::contains, "choice");
            }
            if (!seen.add(code)) throw ApiException.validation("choices", "Choice “" + in.label() + "” is listed twice in " + g.getName() + ".");
            OptionChoice c = existing.remove(code);
            if (c == null) {
                c = new OptionChoice();
                c.setGroup(g);
                c.setCode(code);
            }
            c.setName(in.label().trim());
            c.setDefaultPrice(in.price() == null ? BigDecimal.ZERO : ProductRules.money(in.price()));
            c.setActive(in.active() == null || in.active());
            c.setSortOrder(sort++);
            result.add(c);
        }
        for (OptionChoice removed : existing.values()) {
            long used = productChoices.countByOptionChoiceId(removed.getId());
            if (used > 0) {
                throw ApiException.conflict("IN_USE", removed.getName() + " is offered on " + used + " product(s). Untick it on those products first.");
            }
        }
        g.getChoices().clear();
        g.getChoices().addAll(result);
    }

    private static Map<String, String> names(Map<String, Map<String, String>> byLang) {
        Map<String, String> out = new LinkedHashMap<>();
        if (byLang != null) byLang.forEach((lang, cols) -> out.put(lang, cols.get("name")));
        return out;
    }
}
