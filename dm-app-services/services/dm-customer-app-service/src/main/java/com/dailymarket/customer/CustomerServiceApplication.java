package com.dailymarket.customer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** dm-customer-app-service: Customer profile, addresses, wishlist, consents (PDPA), cookie consent, e-Invoice profile, saved cards, data export/deletion, admin customer views. */
@SpringBootApplication
public class CustomerServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CustomerServiceApplication.class, args);
    }
}