package com.dailymarket.delivery.dto;

import jakarta.validation.constraints.Size;

/** { name, area?, postcode }. The postcode is checked in the service (400 "Postcode should be 5 digits"). */
public record SetLocationRequest(@Size(max = 120) String name, @Size(max = 120) String area, String postcode) {}