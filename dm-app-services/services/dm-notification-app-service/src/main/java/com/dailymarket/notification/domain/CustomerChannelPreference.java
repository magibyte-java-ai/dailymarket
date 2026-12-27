package com.dailymarket.notification.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import com.dailymarket.platform.persistence.jpa.DbEnum;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;

/**
 * Whether a customer wants a topic (order, promo, stock) on a channel. Written with an upsert, read with JPA.
 * The key columns are plain strings because JPA does not apply attribute converters to {@code @Id} fields.
 */
@Entity
@Table(name = "customer_channel_preferences")
@IdClass(CustomerChannelPreference.Key.class)
public class CustomerChannelPreference extends AuditedEntity {

    @Id
    @Column(name = "customer_id")
    private Long customerId;

    @Id
    @Column(name = "topic")
    private String topic;

    @Id
    @Column(name = "channel")
    private String channel;

    @Column(name = "is_enabled", nullable = false)
    private boolean enabled;

    @Column(name = "source_version", nullable = false)
    private long sourceVersion;

    protected CustomerChannelPreference() {}

    public CustomerChannelPreference(Long customerId, Topic topic, Channel channel, boolean enabled) {
        this.customerId = customerId;
        this.topic = topic.dbValue();
        this.channel = channel.dbValue();
        this.enabled = enabled;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public Topic getTopic() {
        return DbEnum.fromValue(Topic.class, topic);
    }

    public Channel getChannel() {
        return Channel.of(channel);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public long getSourceVersion() {
        return sourceVersion;
    }

    @lombok.Data
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class Key implements Serializable {
        private Long customerId;
        private String topic;
        private String channel;
    }
}
