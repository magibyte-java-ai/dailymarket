package com.dailymarket.notification.mapper;

import com.dailymarket.notification.domain.Notification;
import com.dailymarket.notification.domain.NotificationType;
import com.dailymarket.notification.dto.NotificationDtos.NotificationView;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface NotificationMapper {

    @Mapping(target = "id", expression = "java(n.getPublicId().toString())")
    @Mapping(target = "type", expression = "java(bellType(n.getType()))")
    @Mapping(target = "link", expression = "java(appLink(n.getLinkUrl()))")
    @Mapping(target = "orderId", source = "n.orderNumber")
    @Mapping(target = "at", source = "n.createdAt")
    @Mapping(target = "read", expression = "java(n.getReadAt() != null)")
    @Mapping(target = "channels", source = "channels")
    NotificationView toView(Notification n, List<String> channels);

    /** The bell knows order | promo | stock (web app): wallet notices show as order, review prompts as promo. */
    default String bellType(NotificationType t) {
        if (t == null) return "order";
        return switch (t) {
            case WALLET -> "order";
            case REVIEW -> "promo";
            default -> t.dbValue();
        };
    }

    /** In-app paths are router paths ("/account/orders/DM-1"); older rows stored hash links ("#/account/..."). */
    default String appLink(String link) {
        if (link == null || link.isBlank()) return null;
        return link.startsWith("#/") ? link.substring(1) : link;
    }
}
