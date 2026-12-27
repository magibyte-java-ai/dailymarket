package com.dailymarket.delivery.dto;

import jakarta.validation.constraints.NotBlank;

public record AssignDriverRequest(@NotBlank(message = "Choose a driver") String driverId) {}