package com.dailymarket.catalog.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Storefront search (frontend matchesQuery): a product matches when every word of the query appears (a trailing
 * plural "s" is optional), or the whole phrase does, in its searchable text: the name in every language (en, zh,
 * ms), description, category and subcategory names (all languages) and tags. Fuzzy name matches (pg_trgm
 * {@code <%}, GIN indexes on the names) are added for typos. Ranked by name similarity.
 */
@Repository
public class ProductSearchRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public ProductSearchRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Matching active product ids, best first. */
    public List<Long> search(String q, int limit) {
        String query = q.trim().toLowerCase(Locale.ROOT);
        String[] words = query.split("\\s+");
        MapSqlParameterSource params = new MapSqlParameterSource("q", query).addValue("limit", limit)
                .addValue("phrase", "%" + escape(query) + "%");
        List<String> conditions = new ArrayList<>();
        for (int i = 0; i < words.length && i < 10; i++) {
            String w = words[i];
            params.addValue("w" + i, "%" + escape(w) + "%");
            String c = "h.hay LIKE :w" + i;
            if (w.endsWith("s") && w.length() > 1) {
                params.addValue("s" + i, "%" + escape(w.substring(0, w.length() - 1)) + "%");
                c = "(" + c + " OR h.hay LIKE :s" + i + ")";
            }
            conditions.add(c);
        }
        String sql = """
                WITH hay AS (
                  SELECT p.id, p.name,
                         lower(concat_ws(' ', p.slug::text, p.name, p.description, c.name::text, s.name,
                           (SELECT string_agg(concat_ws(' ', t.name, t.description), ' ') FROM product_translations t WHERE t.product_id = p.id),
                           (SELECT string_agg(ct.name, ' ') FROM category_translations ct WHERE ct.category_id = c.id),
                           (SELECT string_agg(st.name, ' ') FROM subcategory_translations st WHERE st.subcategory_id = s.id),
                           (SELECT string_agg(tg.name::text, ' ') FROM product_tags pt JOIN tags tg ON tg.id = pt.tag_id WHERE pt.product_id = p.id)
                         )) AS hay,
                         (SELECT max(word_similarity(:q, t.name)) FROM product_translations t WHERE t.product_id = p.id) AS tr_score,
                         EXISTS (SELECT 1 FROM product_translations t WHERE t.product_id = p.id AND :q <%% t.name) AS tr_fuzzy
                    FROM products p
                    JOIN categories c ON c.id = p.category_id
                    JOIN subcategories s ON s.id = p.subcategory_id
                   WHERE p.status = 'active')
                SELECT h.id FROM hay h
                 WHERE (%s) OR (length(:q) > 1 AND h.hay LIKE :phrase) OR :q <%% h.name OR h.tr_fuzzy
                 ORDER BY greatest(word_similarity(:q, h.name), coalesce(h.tr_score, 0)) DESC, h.id
                 LIMIT :limit
                """.formatted(String.join(" AND ", conditions));
        return jdbc.queryForList(sql, params, Long.class);
    }

    /** Product names (in the caller's language when translated) containing the text, for search-as-you-type. */
    public List<String> suggestions(String q, String lang, int limit) {
        String sql = """
                SELECT name FROM (
                  SELECT DISTINCT coalesce(t.name, p.name) AS name,
                         greatest(word_similarity(:q, coalesce(t.name, p.name)), word_similarity(:q, p.name)) AS score
                    FROM products p
                    LEFT JOIN product_translations t ON t.product_id = p.id AND t.language_code = :lang
                   WHERE p.status = 'active'
                     AND (p.name ILIKE :like OR t.name ILIKE :like)) x
                 ORDER BY score DESC, name LIMIT :limit
                """;
        return jdbc.queryForList(sql, new MapSqlParameterSource("q", q).addValue("like", "%" + escape(q) + "%")
                .addValue("lang", lang).addValue("limit", limit), String.class);
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
