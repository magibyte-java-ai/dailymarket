package com.dailymarket.delivery.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * delivery.quote. Without a postcode only {postcode: "", zone: null, methods} is sent (default fees, nothing bookable
 * for delivery); with one, the zone's areas, weekdays, notice, threshold, cut-off and next delivery day as well.
 */
@JsonInclude(JsonInclude.Include.NON_ABSENT)
public record QuoteResponse(String postcode, @JsonInclude(JsonInclude.Include.ALWAYS) ZoneRef zone, String areas,
                            List<Integer> days, Integer leadDays,
                            @JsonInclude(JsonInclude.Include.ALWAYS) BigDecimal freeOver, Integer orderCutoffHour,
                            @JsonInclude(JsonInclude.Include.ALWAYS) LocalDate nextAvailable, List<MethodOption> methods) {

    public static QuoteResponse withoutPostcode(List<MethodOption> methods) {
        return new QuoteResponse("", null, null, null, null, null, null, null, methods);
    }
}