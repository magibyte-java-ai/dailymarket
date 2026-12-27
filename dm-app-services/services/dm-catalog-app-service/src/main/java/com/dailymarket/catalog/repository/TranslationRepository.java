package com.dailymarket.catalog.repository;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The *_translations tables (zh / ms; English lives on the base row). One generic JDBC repository instead of five
 * entities: reads are batch lookups by id + language, writes are upserts. Table and column names come from the
 * {@link Table} enum only, never from input.
 */
@Repository
public class TranslationRepository {

    public enum Table {
        CATEGORY("category_translations", "category_id", List.of("name")),
        SUBCATEGORY("subcategory_translations", "subcategory_id", List.of("name")),
        PRODUCT("product_translations", "product_id", List.of("name", "description", "nutrition_info", "serving_suggestion", "storage_info")),
        OPTION_GROUP("option_group_translations", "option_group_id", List.of("name")),
        OPTION_CHOICE("option_choice_translations", "option_choice_id", List.of("name"));

        final String table;
        final String idColumn;
        final List<String> columns;

        Table(String table, String idColumn, List<String> columns) {
            this.table = table;
            this.idColumn = idColumn;
            this.columns = columns;
        }

        public List<String> columns() {
            return columns;
        }
    }

    public static final List<String> TRANSLATED_LANGUAGES = List.of("zh", "ms");

    private final NamedParameterJdbcTemplate jdbc;

    public TranslationRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** id → {column → value} for one language. English (or an empty id list) returns an empty map. */
    public Map<Long, Map<String, String>> find(Table t, Collection<Long> ids, String lang) {
        if (ids == null || ids.isEmpty() || !TRANSLATED_LANGUAGES.contains(lang)) return Map.of();
        String sql = "SELECT " + t.idColumn + " AS id, " + String.join(", ", t.columns) + " FROM " + t.table
                + " WHERE language_code = :lang AND " + t.idColumn + " IN (:ids)";
        Map<Long, Map<String, String>> out = new HashMap<>();
        jdbc.query(sql, new MapSqlParameterSource("lang", lang).addValue("ids", ids), rs -> {
            Map<String, String> row = new HashMap<>();
            for (String c : t.columns) row.put(c, rs.getString(c));
            out.put(rs.getLong("id"), row);
        });
        return out;
    }

    /** Convenience: id → translated name for one language. */
    public Map<Long, String> names(Table t, Collection<Long> ids, String lang) {
        return find(t, ids, lang).entrySet().stream()
                .filter(e -> e.getValue().get("name") != null)
                .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().get("name")));
    }

    /**
     * Option library labels in one language keyed by code: {@code "g:<group>"} and {@code "c:<group>/<choice>"}.
     * The library is small (tens of rows), so it is read whole.
     */
    public Map<String, String> optionLabels(String lang) {
        if (!TRANSLATED_LANGUAGES.contains(lang)) return Map.of();
        String sql = """
                SELECT 'g:' || g.code::text AS k, t.name FROM option_group_translations t
                  JOIN option_groups g ON g.id = t.option_group_id WHERE t.language_code = :lang
                UNION ALL
                SELECT 'c:' || g.code::text || '/' || c.code::text AS k, t.name FROM option_choice_translations t
                  JOIN option_choices c ON c.id = t.option_choice_id
                  JOIN option_groups g ON g.id = c.option_group_id WHERE t.language_code = :lang
                """;
        Map<String, String> out = new HashMap<>();
        jdbc.query(sql, new MapSqlParameterSource("lang", lang), rs -> {
            out.put(rs.getString("k"), rs.getString("name"));
        });
        return out;
    }

    /** id → lang → {column → value}, for admin editors. */
    public Map<Long, Map<String, Map<String, String>>> findAll(Table t, Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) return Map.of();
        String sql = "SELECT " + t.idColumn + " AS id, language_code, " + String.join(", ", t.columns) + " FROM " + t.table
                + " WHERE " + t.idColumn + " IN (:ids)";
        Map<Long, Map<String, Map<String, String>>> out = new HashMap<>();
        jdbc.query(sql, new MapSqlParameterSource("ids", ids), rs -> {
            Map<String, String> row = new LinkedHashMap<>();
            for (String c : t.columns) row.put(c, rs.getString(c));
            out.computeIfAbsent(rs.getLong("id"), k -> new LinkedHashMap<>()).put(rs.getString("language_code"), row);
        });
        return out;
    }

    /**
     * Inserts or updates one translation. {@code values} keys are column names of the table; a blank or missing
     * name deletes the translation (the API falls back to English).
     */
    public void upsert(Table t, Long id, String lang, Map<String, String> values) {
        if (!TRANSLATED_LANGUAGES.contains(lang)) return;
        String name = values == null ? null : values.get("name");
        if (name == null || name.isBlank()) {
            delete(t, id, lang);
            return;
        }
        MapSqlParameterSource params = new MapSqlParameterSource("id", id).addValue("lang", lang);
        for (String c : t.columns) params.addValue(c, values.get(c));
        String cols = String.join(", ", t.columns);
        String vals = t.columns.stream().map(c -> ":" + c).collect(Collectors.joining(", "));
        String updates = t.columns.stream().map(c -> c + " = EXCLUDED." + c).collect(Collectors.joining(", "));
        jdbc.update("INSERT INTO " + t.table + " (" + t.idColumn + ", language_code, " + cols + ") VALUES (:id, :lang, " + vals + ")"
                + " ON CONFLICT (" + t.idColumn + ", language_code) DO UPDATE SET " + updates, params);
    }

    public void delete(Table t, Long id, String lang) {
        jdbc.update("DELETE FROM " + t.table + " WHERE " + t.idColumn + " = :id AND language_code = :lang",
                new MapSqlParameterSource("id", id).addValue("lang", lang));
    }
}
