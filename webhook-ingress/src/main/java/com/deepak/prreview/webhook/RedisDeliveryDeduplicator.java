package com.deepak.prreview.webhook;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

public final class RedisDeliveryDeduplicator {

    private static final Logger LOGGER = LoggerFactory.getLogger(RedisDeliveryDeduplicator.class);
    private static final Duration DELIVERY_TTL = Duration.ofDays(7);
    private static final String KEY_PREFIX = "github:delivery:";

    private final StringRedisTemplate redisTemplate;

    public RedisDeliveryDeduplicator(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public boolean isKnown(String deliveryId) {
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(KEY_PREFIX + deliveryId));
        } catch (RuntimeException exception) {
            LOGGER.warn("Redis delivery dedup lookup failed; falling back to PostgreSQL deliveryId={}",
                    deliveryId, exception);
            return false;
        }
    }

    public void remember(String deliveryId) {
        try {
            redisTemplate.opsForValue().set(KEY_PREFIX + deliveryId, "1", DELIVERY_TTL);
        } catch (RuntimeException exception) {
            LOGGER.warn("Redis delivery dedup update failed; PostgreSQL remains authoritative deliveryId={}",
                    deliveryId, exception);
        }
    }
}
