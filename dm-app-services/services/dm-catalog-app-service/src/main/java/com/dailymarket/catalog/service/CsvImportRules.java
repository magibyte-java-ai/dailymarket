package com.dailymarket.catalog.service;

import com.dailymarket.catalog.dto.ProductInput;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Product CSV import (port of the prototype admin.js bulk upload, frontend lib/csv.ts analyseCsv): one product per
 * row, the 24 {@link #COLUMNS}; name, category, price and stock are required. {@code unit} is "weight"
 * (base_weight_g + options, 50 g steps) or "fixed" (size_label). Lists (tags, cuts, packaging, sauces, image_url)
 * use ";" (or "|") between values; option names that aren't in the library are skipped and old cut names are mapped
 * to the new ones. The messages are the frontend's, so the import page's preview and the server agree.
 */
public final class CsvImportRules {

    public static final List<String> COLUMNS = List.of(
            "id", "name", "name_zh", "name_ms", "category", "subcategory", "image_url", "unit", "base_weight_g", "options", "size_label",
            "price", "compare_at", "stock", "origin", "storage", "shelf_life", "packing", "tags", "cuts", "is_new", "description",
            "packaging", "sauces");
    public static final List<String> REQUIRED = List.of("name", "category", "price", "stock");
    public static final int MAX_ROWS = 500;
    static final Map<String, String> LEGACY_CUTS = Map.of("Fillet Cut", "Fillet", "Half Cut", "Half Fillet", "Full Fish", "Whole Fish");
    private static final Pattern YES = Pattern.compile("^(y|yes|true|1)$", Pattern.CASE_INSENSITIVE);

    private CsvImportRules() {}

    public record Sub(String id, String label) {}

    public record Cat(String id, String label, List<Sub> subcategories) {}

    /** An option library choice with its default price. */
    public record Choice(String label, BigDecimal price) {}

    /** The catalogue the rows are checked against. {@code library}: group id → choices. */
    public record Context(List<Cat> categories, Map<String, List<Choice>> library, Predicate<String> exists, boolean updateExisting) {}

    /** One checked row; {@code product} is null when it has errors. Lines are 1-based incl. the header. */
    public record Row(int line, String id, boolean update, List<String> errors, ProductInput product) {}

    /** {@code fatal}: the whole file is refused (empty, missing columns, too many rows). */
    public record Analysis(String fatal, List<Row> rows) {}

    public static Analysis analyse(String text, Context ctx) {
        List<List<String>> table = parse(text);
        if (table.isEmpty()) return new Analysis("The file is empty.", List.of());
        List<String> header = table.getFirst().stream().map(h -> h.trim().toLowerCase(Locale.ROOT)).toList();
        List<String> missing = REQUIRED.stream().filter(c -> !header.contains(c)).toList();
        if (!missing.isEmpty()) {
            return new Analysis("Missing required column" + (missing.size() > 1 ? "s" : "") + ": " + String.join(", ", missing)
                    + ". Download the template to see the format.", List.of());
        }
        if (table.size() > MAX_ROWS + 1) return new Analysis("Up to " + MAX_ROWS + " products per upload.", List.of());
        Set<String> seen = new HashSet<>();
        List<Row> rows = new ArrayList<>();
        for (int i = 1; i < table.size(); i++) {
            List<String> cells = table.get(i);
            Map<String, String> rec = new LinkedHashMap<>();
            for (int k = 0; k < header.size(); k++) rec.put(header.get(k), k < cells.size() ? cells.get(k).trim() : "");
            Cat cat = findCategory(ctx.categories(), get(rec, "category"));
            List<String> errors = new ArrayList<>();
            if (cat == null) {
                errors.add("Unknown category “" + get(rec, "category") + "”. Use: "
                        + String.join(", ", ctx.categories().stream().map(Cat::id).toList()) + ".");
            }
            String id = ProductRules.slugify(get(rec, "id"), 48);
            if (id.isEmpty()) id = ProductRules.slugify(get(rec, "name"), 48);
            boolean exists = !id.isEmpty() && ctx.exists().test(id);
            if (!seen.add(id)) errors.add("Duplicate ID “" + id + "” in this file.");
            if (exists && !ctx.updateExisting()) errors.add("ID “" + id + "” already exists (tick “update existing” to overwrite).");
            ProductInput product = null;
            if (cat != null) {
                List<String> rowErrors = new ArrayList<>();
                product = buildRow(rec, cat, id, ctx, rowErrors);
                errors.addAll(rowErrors);
            }
            List<String> unique = new ArrayList<>(new LinkedHashSet<>(errors));
            rows.add(new Row(i + 1, id, exists, unique, unique.isEmpty() ? product : null));
        }
        return new Analysis(null, rows);
    }

    /** One record (category known) → the product to save, or the prototype's messages in {@code errors}. */
    static ProductInput buildRow(Map<String, String> rec, Cat cat, String id, Context ctx, List<String> errors) {
        String subRaw = get(rec, "subcategory").toLowerCase(Locale.ROOT);
        Sub sub = cat.subcategories().stream().filter(s -> s.id().equals(subRaw) || s.label().equalsIgnoreCase(subRaw)).findFirst().orElse(null);
        String unit = get(rec, "unit").isEmpty() ? "weight" : get(rec, "unit").toLowerCase(Locale.ROOT);
        boolean fixed = unit.equals("fixed") || unit.equals("pack");
        String name = get(rec, "name");
        Map<String, String> e = new LinkedHashMap<>();
        if (name.length() < 3) e.put("name", "Name is required (3+ characters).");
        if (sub == null) e.put("subcategory", "Choose a subcategory.");
        Double price = num(get(rec, "price"));
        Double stock = num(get(rec, "stock"));
        List<ProductInput.VariantInput> variants = new ArrayList<>();
        Integer maxOptions = null;
        if (!fixed) {
            Double g = num(get(rec, "base_weight_g"));
            Double opts = num(get(rec, "options").isEmpty() ? "20" : get(rec, "options"));
            if (!(g != null && g >= 50 && g <= 10_000 && g % 50 == 0)) e.put("baseWeight", "Starting weight must be 50–10,000 g in 50 g steps.");
            if (!(price != null && price > 0)) e.put("basePrice", "Price must be more than 0.");
            if (!(isInt(stock) && stock >= 0)) e.put("stock", "Stock must be a whole number (0 or more).");
            if (!(isInt(opts) && opts >= 1 && opts <= WeightRules.MAX_OPTIONS)) e.put("options", "Options must be 1–20.");
            if (e.isEmpty()) {
                int grams = g.intValue();
                maxOptions = opts.intValue();
                variants.add(new ProductInput.VariantInput(grams + "g", WeightRules.label(grams), grams, money(price), null, stock.intValue(), true));
            }
        } else {
            String label = get(rec, "size_label");
            if (label.isEmpty()) e.put("fLabel0", "label is required.");
            if (!(price != null && price > 0)) e.put("fPrice0", "price must be more than 0.");
            if (!(isInt(stock) && stock >= 0)) e.put("fStock0", "stock must be a whole number.");
            if (e.isEmpty()) {
                String vid = ProductRules.slugify(label, 48);
                variants.add(new ProductInput.VariantInput(vid.isEmpty() ? "size-1" : vid, label, null, money(price), null, stock.intValue(), true));
            }
        }
        String compareRaw = get(rec, "compare_at");
        if (!compareRaw.isEmpty() && !variants.isEmpty()) {
            Double cmp = num(compareRaw);
            if (!(cmp != null && cmp > variants.getFirst().price().doubleValue())) e.put("compareAt", "Compare-at price must be higher than the first size's price.");
        }
        if (!e.isEmpty()) {
            errors.addAll(e.values());
            return null;
        }
        Map<String, String> specs = new LinkedHashMap<>();
        if (!get(rec, "origin").isEmpty()) specs.put("Origin", get(rec, "origin"));
        if (!get(rec, "storage").isEmpty()) specs.put("Storage", get(rec, "storage"));
        if (!get(rec, "shelf_life").isEmpty()) specs.put("Shelf life", get(rec, "shelf_life"));
        if (!get(rec, "packing").isEmpty()) specs.put("Packing", get(rec, "packing"));
        Map<String, ProductInput.Translation> i18n = new LinkedHashMap<>();
        if (!get(rec, "name_zh").isEmpty()) i18n.put("zh", new ProductInput.Translation(get(rec, "name_zh"), null));
        if (!get(rec, "name_ms").isEmpty()) i18n.put("ms", new ProductInput.Translation(get(rec, "name_ms"), null));
        Double compare = num(compareRaw);
        List<ProductInput.OptionGroupInput> groups = new ArrayList<>();
        addGroup(groups, ctx, "cutting", list(get(rec, "cuts")));
        addGroup(groups, ctx, "packaging", list(get(rec, "packaging")));
        addGroup(groups, ctx, "sauces", list(get(rec, "sauces")));
        String description = get(rec, "description").isEmpty() ? name + ", freshly packed by DailyMarket." : get(rec, "description");
        return new ProductInput(id, name, i18n, description, cat.id(), sub.id(), null, list(get(rec, "tags")), specs,
                new ProductInput.Info(null, null, null), list(get(rec, "image_url")), Map.of(), !fixed, maxOptions, variants,
                !compareRaw.isEmpty() && compare != null && compare > 0 ? money(compare) : null, groups,
                YES.matcher(get(rec, "is_new")).matches(), "active");
    }

    /** cuts / packaging / sauces: library labels (legacy cut names mapped), at the library's default price. */
    private static void addGroup(List<ProductInput.OptionGroupInput> out, Context ctx, String groupId, List<String> labels) {
        List<Choice> library = ctx.library().get(groupId);
        if (library == null || labels.isEmpty()) return;
        List<ProductInput.ChoiceInput> picked = new ArrayList<>();
        for (Choice c : library) {
            boolean wanted = labels.stream().anyMatch(raw -> LEGACY_CUTS.getOrDefault(raw, raw).equalsIgnoreCase(c.label()));
            if (wanted) picked.add(new ProductInput.ChoiceInput(null, c.label(), c.price()));
        }
        if (!picked.isEmpty()) out.add(new ProductInput.OptionGroupInput(groupId, null, null, picked));
    }

    private static Cat findCategory(List<Cat> categories, String v) {
        String s = v.trim().toLowerCase(Locale.ROOT);
        return categories.stream().filter(c -> c.id().equals(s) || c.label().equalsIgnoreCase(s)).findFirst().orElse(null);
    }

    static List<String> list(String s) {
        return Arrays.stream((s == null ? "" : s).split("[;|]")).map(String::trim).filter(x -> !x.isEmpty()).toList();
    }

    private static String get(Map<String, String> rec, String key) {
        String v = rec.get(key);
        return v == null ? "" : v.trim();
    }

    /** JavaScript Number(): "" and junk → null (NaN). */
    static Double num(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            double d = Double.parseDouble(s.trim());
            return Double.isFinite(d) ? d : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean isInt(Double d) {
        return d != null && d == Math.rint(d);
    }

    private static BigDecimal money(double d) {
        return BigDecimal.valueOf(d).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /** CSV text → rows of cells: quoted fields, "" escapes, commas and new lines inside quotes, CRLF, BOM. Blank rows dropped. */
    public static List<List<String>> parse(String text) {
        String src = text == null ? "" : text.startsWith("\uFEFF") ? text.substring(1) : text;
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < src.length(); i++) {
            char ch = src.charAt(i);
            if (quoted) {
                if (ch == '"' && i + 1 < src.length() && src.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else if (ch == '"') {
                    quoted = false;
                } else {
                    cell.append(ch);
                }
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == ',') {
                row.add(cell.toString());
                cell.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < src.length() && src.charAt(i + 1) == '\n') i++;
                row.add(cell.toString());
                rows.add(row);
                row = new ArrayList<>();
                cell.setLength(0);
            } else {
                cell.append(ch);
            }
        }
        if (cell.length() > 0 || !row.isEmpty()) {
            row.add(cell.toString());
            rows.add(row);
        }
        rows.removeIf(r -> r.stream().allMatch(String::isBlank));
        return rows;
    }
}
