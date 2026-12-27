package com.dailymarket.platform.config;

import com.dailymarket.platform.error.DatabaseErrors;
import com.dailymarket.platform.error.GlobalExceptionHandler;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.CurrentUserArgumentResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import java.util.Map;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Error handling, the CurrentUser parameter and the OpenAPI description for every servlet service. */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(PlatformWebConfiguration.ErrorProperties.class)
public class PlatformWebConfiguration implements WebMvcConfigurer {

    static {
        SpringDocUtils.getConfig().addRequestWrapperToIgnore(CurrentUser.class);
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new CurrentUserArgumentResolver());
    }

    @Bean
    @ConditionalOnMissingBean
    public DatabaseErrors databaseErrors(ErrorProperties props) {
        return new DatabaseErrors(props.getConstraints());
    }

    @Bean
    @ConditionalOnMissingBean
    public GlobalExceptionHandler globalExceptionHandler(DatabaseErrors databaseErrors, ObjectMapper objectMapper) {
        return new GlobalExceptionHandler(databaseErrors, objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    public OpenAPI dmOpenApi(@Value("${spring.application.name}") String name,
                             @Value("${dm.api.public-url:https://api.dailymarket.com.my/v1}") String publicUrl) {
        return new OpenAPI()
                .info(new Info().title("DailyMarket DM 2.0: " + name).version("v1")
                        .description("Errors are RFC 7807 problem details with code, reason and fields. "
                                + "Money is MYR with 2 decimals. Lists take page (1-based), pageSize and sort."))
                .servers(List.of(new Server().url(publicUrl).description("Through the API gateway")))
                .components(new Components().addSecuritySchemes("bearer",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearer"));
    }

    /** {@code dm.errors.constraints.<constraint_name>: "REASON|Message"}, see {@link DatabaseErrors}. */
    @ConfigurationProperties(prefix = "dm.errors")
    public static class ErrorProperties {
        private Map<String, String> constraints = Map.of();

        public Map<String, String> getConstraints() {
            return constraints;
        }

        public void setConstraints(Map<String, String> constraints) {
            this.constraints = constraints;
        }
    }
}
