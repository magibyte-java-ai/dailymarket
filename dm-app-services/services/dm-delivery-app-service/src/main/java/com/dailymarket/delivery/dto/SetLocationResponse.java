package com.dailymarket.delivery.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;

/** SetLocationResult { name, area?, postcode, zone, standardFee: number | null, freeOver: number | null }. */
public record SetLocationResponse(String name, String area, String postcode, ZoneRef zone,
                                  @JsonInclude(JsonInclude.Include.ALWAYS) BigDecimal standardFee,
                                  @JsonInclude(JsonInclude.Include.ALWAYS) BigDecimal freeOver) {}