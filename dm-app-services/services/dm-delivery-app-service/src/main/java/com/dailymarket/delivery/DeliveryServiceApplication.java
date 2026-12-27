package com.dailymarket.delivery;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** dm-delivery-app-service: Locations, zones, fees, calendar and slots, pickup stores, drivers, shipments and tracking. */
@SpringBootApplication
public class DeliveryServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(DeliveryServiceApplication.class, args);
    }
}