package com.dailymarket.notification.service.channel;

import com.dailymarket.notification.domain.Channel;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Dev sender: writes the message to the log instead of calling a provider. Recipients are masked. */
public class LoggingChannelSender implements ChannelSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingChannelSender.class);

    private final Channel channel;

    public LoggingChannelSender(Channel channel) {
        this.channel = channel;
    }

    @Override
    public Channel channel() {
        return channel;
    }

    @Override
    public String provider() {
        return "log";
    }

    @Override
    public String send(OutboundMessage m) {
        String id = "log-" + UUID.randomUUID();
        log.info("[{}] to customer {} ({}): {} | {} [{}]", channel.dbValue(), m.customerId(), mask(m.to(), m.deviceTokenIds()),
                m.subject(), m.body(), id);
        return id;
    }

    static String mask(String to, java.util.List<Long> devices) {
        if (to == null) return devices == null ? "-" : devices.size() + " device(s)";
        int at = to.indexOf('@');
        if (at > 1) return to.charAt(0) + "***" + to.substring(at);
        return to.length() > 4 ? "***" + to.substring(to.length() - 4) : "***";
    }
}
