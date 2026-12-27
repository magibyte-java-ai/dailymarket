package com.dailymarket.catalog.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code dm.catalog.*}: merchandising lists for the search box (prototype catalog seed popularSearches and
 * searchTerms), and the default low-stock threshold of the admin products list.
 */
@ConfigurationProperties(prefix = "dm.catalog")
public record CatalogProperties(
        @DefaultValue({"Salmon", "Prawns", "Chicken", "Grouper", "Spinach", "Mud crab"}) List<String> popularSearches,
        @DefaultValue({"Salmon", "Salmon fillet", "Smoked salmon", "Frozen salmon", "Fresh salmon", "Atlantic salmon",
                "Salmon head", "Prawns", "Tiger prawns", "Chicken breast", "Chicken wings", "Whole chicken", "Grouper",
                "Sea bass", "Red snapper", "Mud crab", "Mussels", "Clams", "Scallops", "Spinach", "Kangkung", "Tomatoes",
                "Potatoes", "Carrots", "Banana", "Apples", "Grapes", "Strawberries", "Tilapia"}) List<String> searchTerms,
        @DefaultValue("10") int lowStockThreshold) {}
