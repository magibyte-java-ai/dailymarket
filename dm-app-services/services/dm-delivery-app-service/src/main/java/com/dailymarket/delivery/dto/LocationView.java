package com.dailymarket.delivery.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** LocationOption { name, area, postcode, popular, zone: Zone | null, available }. */
public record LocationView(String name, String area, String postcode, boolean popular,
                           @JsonInclude(JsonInclude.Include.ALWAYS) ZoneRef zone, boolean available) {}