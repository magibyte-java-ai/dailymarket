package com.dailymarket.care;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** dm-care-app-service: Contact form tickets and order claims (refund/replacement requests). */
@SpringBootApplication
public class CareServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CareServiceApplication.class, args);
    }
}