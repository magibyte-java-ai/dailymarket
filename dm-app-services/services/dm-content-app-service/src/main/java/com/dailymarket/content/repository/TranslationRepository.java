package com.dailymarket.content.repository;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** banner_translations and faq_item_translations (zh / ms; English is on the base row). Names come from the enum only. */
@Repository
public class TranslationRepository {

    public enum Table {
        BANNER("banner_translations", "banner_id", List.of("title", "body_text", "cta_label"), "title"),
        FAQ("faq_item_translations", "faq_item_id", List.of("question", "answer"), "question");

        final String table;
        final String idColumn;
        final List<String> columns;
        final String required;

        Table(String table, String idColumn, List<String> columns, String required) {
            this.table = table;
            this.idColumn = idColumn;
            this.columns = columns;
            this.required = required;
        }
    }

    public static final List<String> LANGUAGES = List.of("zh", "ms");

    private final NamedParameterJdbcTemplate jdbc;

    public TranslationRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** id → {column → value} in one language; empty for English. */
    public Map<Long, Map<String, String>> find(Table t, Collection<Long> ids, String lang) {
        if (ids == null || ids.isEmpty() || !LANGUAGES.contains(lang)) return Map.of();
        Map<Long, Map<String, String>> out = new HashMap<>();
        jdbc.query("SELECT " + t.idColumn + " AS id, " + String.join(", ", t.columns) + " FROM " + t.table
                        + " WHERE language_code = :lang AND " + t.idColumn + " IN (:ids)",
                new MapSqlParameterSource("lang", lang).addValue("ids", ids), rs -> {
                    Map<String, String> row = new HashMap<>();
                    for (String c : t.columns) row.put(c, rs.getString(c));
                    out.put(rs.getLong("id"), row);
                });
        return out;
    }

    /** id → lang → {column → value} (admin). */
    public Map<Long, Map<String, Map<String, String>>> findAll(Table t, Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) return Map.of();
        Map<Long, Map<String, Map<String, String>>> out = new HashMap<>();
        jdbc.query("SELECT " + t.idColumn + " AS id, language_code, " + String.join(", ", t.columns) + " FROM " + t.table
                        + " WHERE " + t.idColumn + " IN (:ids)",
                new MapSqlParameterSource("ids", ids), rs -> {
                    Map<String, String> row = new HashMap<>();
                    for (String c : t.columns) row.put(c, rs.getString(c));
                    out.computeIfAbsent(rs.getLong("id"), k -> new HashMap<>()).put(rs.getString("language_code"), row);
                });
        return out;
    }

    /** Upsert; a blank required column (title / question) deletes the translation instead. */
    public void upsert(Table t, Long id, String lang, Map<String, String> values) {
        if (!LANGUAGES.contains(lang)) return;
        String req = values == null ? null : values.get(t.required);
        if (req == null || req.isBlank()) {
            jdbc.update("DELETE FROM " + t.table + " WHERE " + t.idColumn + " = :id AND language_code = :lang",
                    new MapSqlParameterSource("id", id).addValue("lang", lang));
            return;
        }
        MapSqlParameterSource p = new MapSqlParameterSource("id", id).addValue("lang", lang);
        for (String c : t.columns) p.addValue(c, values.get(c));
        jdbc.update("INSERT INTO " + t.table + " (" + t.idColumn + ", language_code, " + String.join(", ", t.columns) + ") VALUES (:id, :lang, "
                + t.columns.stream().map(c -> ":" + c).collect(Collectors.joining(", ")) + ") ON CONFLICT (" + t.idColumn
                + ", language_code) DO UPDATE SET " + t.columns.stream().map(c -> c + " = EXCLUDED." + c).collect(Collectors.joining(", ")), p);
    }
}