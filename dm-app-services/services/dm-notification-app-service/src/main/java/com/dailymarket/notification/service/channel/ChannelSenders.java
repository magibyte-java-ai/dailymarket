package com.dailymarket.notification.service.channel;

import com.dailymarket.notification.domain.Channel;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * The sender for each channel: a provider bean when one is configured, otherwise the logging sender.
 * Asking for a provider that has no implementation fails at startup (rather than silently dropping messages).
 */
@Component
public class ChannelSenders {

    private static final Logger log = LoggerFactory.getLogger(ChannelSenders.class);

    private final Map<Channel, ChannelSender> byChannel = new EnumMap<>(Channel.class);

    public ChannelSenders(List<ChannelSender> providers, Environment env) {
        for (ChannelSender s : providers) byChannel.put(s.channel(), s);
        for (Channel c : Channel.values()) {
            String configured = env.getProperty("dm.notification.channels." + c.dbValue() + ".provider", "log");
            if (byChannel.containsKey(c)) continue;
            if (!"log".equalsIgnoreCase(configured)) {
                throw new IllegalStateException("No ChannelSender implementation for " + c.dbValue() + " provider '" + configured + "'");
            }
            byChannel.put(c, new LoggingChannelSender(c));
        }
        byChannel.forEach((c, s) -> log.info("Channel {} → provider {}", c.dbValue(), s.provider()));
    }

    public ChannelSender forChannel(Channel channel) {
        return byChannel.get(channel);
    }
}
