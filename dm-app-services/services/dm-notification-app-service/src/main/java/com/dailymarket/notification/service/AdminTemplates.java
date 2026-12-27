package com.dailymarket.notification.service;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The admin console's notification templates (web app: features/admin-ops/logic.ts NOTIFICATION_TEMPLATES), used as
 * the text when notification_templates has no row for the code. Placeholders are {@code {name}}; like the web app,
 * an unknown or empty placeholder stays visible. An unknown template id is sent with the id as the title.
 */
final class AdminTemplates {

    record Text(String title, String body) {}

    static final Map<String, Text> CATALOGUE = Map.of(
            "order.out_for_delivery", new Text("Out for delivery", "Order {orderId} is on the way with {driver}."),
            "order.delivered", new Text("Delivered", "Order {orderId} was delivered. Rate your items!"),
            "order.delayed", new Text("Your order is running late", "Sorry, order {orderId} is delayed. We'll update you soon."),
            "promo.flash_sale", new Text("Flash sale: {title}", "{text}"),
            "stock.back_in_stock", new Text("Back in stock", "{product} is back in stock. Get it while it's fresh!"),
            "wallet.credit", new Text("Store credit added", "{amount} was added to your DailyMarket wallet."),
            "custom", new Text("{title}", "{text}"));

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\w+)}");

    private AdminTemplates() {}

    /** Filled text (the dispatcher's own {{x}} rendering leaves it untouched). */
    static Text text(String templateId, Map<String, String> data) {
        Text t = CATALOGUE.get(templateId);
        if (t == null) return new Text(templateId, data.getOrDefault("text", data.getOrDefault("body", "")));
        return new Text(fill(t.title(), data), fill(t.body(), data));
    }

    static String fill(String text, Map<String, String> data) {
        Matcher m = PLACEHOLDER.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String v = data.get(m.group(1));
            m.appendReplacement(out, Matcher.quoteReplacement(v != null && !v.isBlank() ? v.trim() : m.group()));
        }
        m.appendTail(out);
        return out.toString();
    }
}
