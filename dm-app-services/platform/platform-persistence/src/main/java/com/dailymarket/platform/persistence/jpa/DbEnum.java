package com.dailymarket.platform.persistence.jpa;

import jakarta.persistence.AttributeConverter;
import java.util.HashMap;
import java.util.Map;

/**
 * Enumerations are stored as {@code text + CHECK} with the API's lower-case values ('in_transit', 'as-ordered'…).
 * Java enums implement {@link DbEnum} and get a one-line converter:
 *
 * <pre>
 * public enum OrderStatus implements DbEnum {
 *     ORDERED("ordered"), IN_TRANSIT("in_transit");
 *     private final String dbValue;
 *     OrderStatus(String v) { dbValue = v; }
 *     &#64;JsonValue public String dbValue() { return dbValue; }
 *     &#64;jakarta.persistence.Converter(autoApply = true)   // fully qualified: plain @Converter resolves to DbEnum.Converter here
 *     public static class JpaConverter extends DbEnum.Converter&lt;OrderStatus&gt; { public JpaConverter() { super(OrderStatus.class); } }
 * }
 * </pre>
 */
public interface DbEnum {

    String dbValue();

    abstract class Converter<E extends Enum<E> & DbEnum> implements AttributeConverter<E, String> {
        private final Map<String, E> byValue = new HashMap<>();
        private final Class<E> type;

        protected Converter(Class<E> type) {
            this.type = type;
            for (E e : type.getEnumConstants()) byValue.put(e.dbValue(), e);
        }

        @Override
        public String convertToDatabaseColumn(E attribute) {
            return attribute == null ? null : attribute.dbValue();
        }

        @Override
        public E convertToEntityAttribute(String dbData) {
            if (dbData == null) return null;
            E e = byValue.get(dbData);
            if (e == null) throw new IllegalArgumentException("Unknown " + type.getSimpleName() + " value: " + dbData);
            return e;
        }
    }

    /** Lookup for request values (e.g. ?status=in_transit). */
    static <E extends Enum<E> & DbEnum> E fromValue(Class<E> type, String value) {
        for (E e : type.getEnumConstants()) {
            if (e.dbValue().equalsIgnoreCase(value) || e.name().equalsIgnoreCase(value)) return e;
        }
        throw new IllegalArgumentException("Unknown " + type.getSimpleName() + ": " + value);
    }
}
