package com.dailymarket.pricing;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** dm-pricing-app-service: Coupons, automatic promotions, SST and price quotes. */
@SpringBootApplication
@ConfigurationPropertiesScan
public class PricingServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PricingServiceApplication.class, args);
    }
}
