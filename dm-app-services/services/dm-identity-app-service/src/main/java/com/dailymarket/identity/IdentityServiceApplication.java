package com.dailymarket.identity;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** dm-identity-app-service: Login (password, OTP, Google/GitHub), JWT issuing + JWKS, staff, roles and permissions. */
@SpringBootApplication
public class IdentityServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(IdentityServiceApplication.class, args);
    }
}