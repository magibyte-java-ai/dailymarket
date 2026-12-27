package com.dailymarket.platform.config;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;

/**
 * Adds the platform defaults ({@code dm-platform.yml}, plus {@code dm-platform-<profile>.yml} for each active
 * profile) with the LOWEST precedence. So each service's own application[-profile].yml, environment variables and
 * command-line arguments always win (DRY defaults, Twelve-Factor overrides).
 */
public class PlatformDefaultsPostProcessor implements EnvironmentPostProcessor, Ordered {

    private final YamlPropertySourceLoader loader = new YamlPropertySourceLoader();

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication application) {
        List<String> names = new ArrayList<>();
        String[] profiles = env.getActiveProfiles();
        for (int i = profiles.length - 1; i >= 0; i--) {   // later profiles win, like Spring's own files
            names.add("dm-platform-" + profiles[i] + ".yml");
        }
        names.add("dm-platform.yml");
        for (String name : names) {
            Resource resource = new ClassPathResource(name);
            if (!resource.exists()) continue;
            try {
                for (PropertySource<?> source : loader.load("platform-defaults:" + name, resource)) {
                    env.getPropertySources().addLast(source);
                }
            } catch (IOException e) {
                throw new IllegalStateException("Can't read " + name, e);
            }
        }
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;   // after ConfigDataEnvironmentPostProcessor, so profiles are known
    }
}
