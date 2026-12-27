package com.dailymarket.cart.repository;

import com.dailymarket.cart.config.CartProperties;
import com.dailymarket.cart.domain.CartData;
import com.dailymarket.cart.domain.CartLine;
import com.dailymarket.cart.domain.CartMeta;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

/**
 * Redis implementation: hash {@code cart:{cartId}} (the braces are a cluster hash tag), field {@code meta} plus one
 * field per line key, values JSON; fields starting with "__" are merge bookkeeping. Every command and script touches
 * one key, so it runs on Redis Cluster. Idempotency keys for consumed events: {@code cart:processed:{eventId}}.
 */
@Repository
public class RedisCartStore implements CartStore {

    private static final Logger log = LoggerFactory.getLogger(RedisCartStore.class);
    static final String META = "meta";

    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final CartProperties props;
    private final RedisScript<Long> mergeScript;
    @SuppressWarnings("rawtypes")
    private final RedisScript<List> claimScript;

    public RedisCartStore(StringRedisTemplate redis, ObjectMapper mapper, CartProperties props) {
        this.redis = redis;
        this.mapper = mapper;
        this.props = props;
        DefaultRedisScript<Long> merge = new DefaultRedisScript<>();
        merge.setLocation(new ClassPathResource("scripts/merge-into-customer.lua"));
        merge.setResultType(Long.class);
        this.mergeScript = merge;
        @SuppressWarnings("rawtypes")
        DefaultRedisScript<List> claim = new DefaultRedisScript<>();
        claim.setLocation(new ClassPathResource("scripts/claim-guest-cart.lua"));
        claim.setResultType(List.class);
        this.claimScript = claim;
    }

    static String key(String cartId) {
        return "cart:{" + cartId + "}";
    }

    @Override
    public CartData load(String cartId) {
        Map<Object, Object> raw = redis.opsForHash().entries(key(cartId));
        if (raw.isEmpty()) return CartData.empty(cartId);
        CartMeta meta = CartMeta.EMPTY;
        List<CartLine> lines = new ArrayList<>();
        for (Map.Entry<Object, Object> e : raw.entrySet()) {
            String field = String.valueOf(e.getKey());
            String value = String.valueOf(e.getValue());
            if (field.startsWith("__")) continue;   // merge bookkeeping (__merge claim, __merged:<guestId> markers)
            try {
                if (META.equals(field)) meta = mapper.readValue(value, CartMeta.class);
                else lines.add(mapper.readValue(value, CartLine.class));
            } catch (JsonProcessingException ex) {
                log.warn("Skipping unreadable field {} of cart {}: {}", field, cartId, ex.getOriginalMessage());
            }
        }
        return new CartData(cartId, meta, lines, true);
    }

    @Override
    public void saveLine(String cartId, CartLine line) {
        redis.opsForHash().put(key(cartId), line.key(), json(line));
        touch(cartId);
    }

    @Override
    public void removeLines(String cartId, Collection<String> keys) {
        if (keys.isEmpty()) return;
        redis.opsForHash().delete(key(cartId), keys.toArray());
        touch(cartId);
    }

    @Override
    public void saveMeta(String cartId, CartMeta meta) {
        redis.opsForHash().put(key(cartId), META, json(meta));
        touch(cartId);
    }

    @Override
    public void delete(String cartId) {
        redis.delete(key(cartId));
    }

    /**
     * Guest → customer merge on Redis Cluster. {@code cart:{g-…}} and {@code cart:{c-…}} hash to different slots (the
     * guest id exists before login, so no shared hash tag is possible), and a multi-key script or MULTI/EXEC across
     * them fails with CROSSSLOT; Spring Data Redis also refuses MULTI on cluster connections. So the merge is three
     * single-key steps, each atomic on its own slot:
     * <ol>
     *   <li>{@code claim-guest-cart.lua} on the guest key: claims it (field {@code __merge}, expires after
     *       {@value #CLAIM_TIMEOUT_MS} ms so a crashed merge can be retried) and returns its fields — concurrent logins
     *       with the same guest cart merge it once;</li>
     *   <li>{@code merge-into-customer.lua} on the customer key: applies the {@link com.dailymarket.cart.service.CartMerger}
     *       rules and records {@code __merged:<guestId>}, so a retried merge never adds quantities twice;</li>
     *   <li>DEL of the guest key.</li>
     * </ol>
     */
    @Override
    public int mergeInto(String guestCartId, String customerCartId, long customerId, int maxQtyPerLine) {
        long now = System.currentTimeMillis();
        List<?> raw = redis.execute(claimScript, List.of(key(guestCartId)), customerCartId, String.valueOf(now),
                String.valueOf(CLAIM_TIMEOUT_MS));
        if (raw == null || raw.isEmpty()) return 0;
        List<String> args = new ArrayList<>();
        args.add(guestCartId);
        args.add(String.valueOf(maxQtyPerLine));
        args.add(String.valueOf(props.customerTtl().toSeconds()));
        args.add(String.valueOf(customerId));
        args.add(Instant.now().toString());
        for (Object o : raw) args.add(String.valueOf(o));
        Long merged = redis.execute(mergeScript, List.of(key(customerCartId)), args.toArray());
        redis.delete(key(guestCartId));
        return merged == null || merged < 0 ? 0 : merged.intValue();
    }

    static final long CLAIM_TIMEOUT_MS = 30_000;

    @Override
    public boolean markProcessed(String eventId) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent("cart:processed:" + eventId, "1", props.processedEventTtl()));
    }

    @Override
    public void unmarkProcessed(String eventId) {
        redis.delete("cart:processed:" + eventId);
    }

    private void touch(String cartId) {
        redis.expire(key(cartId), props.ttlFor(cartId));
    }

    private String json(Object o) {
        try {
            return mapper.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
