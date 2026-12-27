package com.dailymarket.catalog.service;

import com.dailymarket.catalog.dto.OptionLibraryGroup;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Option library checks (frontend admin-catalog mock admin.options.save, prototype store rules), with the same
 * field keys ({@code groups.0.choices.1.price}) and messages. Option labels identify options in carts and orders,
 * so a choice label must be unique across all groups.
 */
public final class OptionRules {

    static final BigDecimal MAX_PRICE = new BigDecimal("999");

    private OptionRules() {}

    static boolean isNew(String id) {
        return id == null || id.isBlank() || "new".equalsIgnoreCase(id.trim());
    }

    public static Map<String, String> validate(List<OptionLibraryGroup> groups) {
        Map<String, String> e = new LinkedHashMap<>();
        Set<String> ids = new HashSet<>();
        Set<String> groupNames = new HashSet<>();
        Map<String, String> owner = new HashMap<>();
        for (int gi = 0; gi < groups.size(); gi++) {
            OptionLibraryGroup g = groups.get(gi);
            String name = g.label() == null ? "" : g.label().trim();
            String key = "groups." + gi + ".label";
            boolean dupId = !isNew(g.id()) && !ids.add(g.id().trim().toLowerCase(Locale.ROOT));
            if (name.isEmpty()) e.put(key, "Group name is required.");
            else if (name.length() > 40) e.put(key, "Group name must be 40 characters or fewer.");
            else if (!groupNames.add(name.toLowerCase(Locale.ROOT)) || dupId) e.put(key, "“" + name + "” already exists.");
            if (!isNew(g.id()) && !g.id().trim().toLowerCase(Locale.ROOT).matches("^[a-z0-9-]+$")) e.put("groups." + gi + ".id", "Use lower-case letters, digits and dashes.");
            if (!"single".equals(g.type()) && !"multi".equals(g.type())) e.put("groups." + gi + ".type", "Choose how shoppers pick.");
            List<OptionLibraryGroup.Choice> choices = g.choices() == null ? List.of() : g.choices();
            for (int ci = 0; ci < choices.size(); ci++) {
                OptionLibraryGroup.Choice c = choices.get(ci);
                String label = c.label() == null ? "" : c.label().trim();
                String ck = "groups." + gi + ".choices." + ci;
                if (label.isEmpty()) e.put(ck + ".label", "Option name is required.");
                else if (label.length() > 40) e.put(ck + ".label", "Option name must be 40 characters or fewer.");
                else if (owner.containsKey(label.toLowerCase(Locale.ROOT))) {
                    e.put(ck + ".label", "“" + label + "” already exists in " + owner.get(label.toLowerCase(Locale.ROOT)) + ".");
                } else {
                    owner.put(label.toLowerCase(Locale.ROOT), name);
                }
                BigDecimal price = c.price() == null ? BigDecimal.ZERO : c.price();
                if (price.signum() < 0 || price.compareTo(MAX_PRICE) > 0) e.put(ck + ".price", "Price must be between RM0 and RM999.");
            }
        }
        return e;
    }
}
