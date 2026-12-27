package com.dailymarket.catalog.config;

import com.dailymarket.platform.error.ApiException;
import graphql.GraphQLError;
import graphql.GraphqlErrorBuilder;
import graphql.analysis.MaxQueryComplexityInstrumentation;
import graphql.analysis.MaxQueryDepthInstrumentation;
import graphql.schema.DataFetchingEnvironment;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.graphql.execution.DataFetcherExceptionResolverAdapter;
import org.springframework.graphql.execution.ErrorType;
import org.springframework.graphql.server.WebGraphQlInterceptor;
import org.springframework.http.HttpHeaders;

/**
 * GraphQL for the storefront: language from Accept-Language into the GraphQL context, query depth and complexity
 * limits (deeply nested queries are cheap to write and expensive to run), and ApiException → GraphQL error mapping.
 */
@Configuration
public class GraphQlConfig {

    public static final String LANG = "lang";

    /** Puts the resolved language into the GraphQLContext (read by every resolver, including batch loaders). */
    @Bean
    public WebGraphQlInterceptor languageInterceptor() {
        return (request, chain) -> {
            String lang = Lang.resolve(request.getHeaders().getFirst(HttpHeaders.ACCEPT_LANGUAGE));
            request.configureExecutionInput((input, builder) -> builder.graphQLContext(Map.of(LANG, lang)).build());
            return chain.next(request);
        };
    }

    @Bean
    public MaxQueryDepthInstrumentation maxQueryDepth(@Value("${dm.graphql.max-depth:10}") int depth) {
        return new MaxQueryDepthInstrumentation(depth);
    }

    @Bean
    public MaxQueryComplexityInstrumentation maxQueryComplexity(@Value("${dm.graphql.max-complexity:500}") int complexity) {
        return new MaxQueryComplexityInstrumentation(complexity);
    }

    @Bean
    public DataFetcherExceptionResolverAdapter apiExceptionResolver() {
        return new DataFetcherExceptionResolverAdapter() {
            @Override
            protected GraphQLError resolveToSingleError(Throwable ex, DataFetchingEnvironment env) {
                if (!(ex instanceof ApiException api)) return null;
                ErrorType type = switch (api.code()) {
                    case NOT_FOUND -> ErrorType.NOT_FOUND;
                    case UNAUTHENTICATED -> ErrorType.UNAUTHORIZED;
                    case FORBIDDEN -> ErrorType.FORBIDDEN;
                    case SERVER_ERROR, SERVICE_UNAVAILABLE -> ErrorType.INTERNAL_ERROR;
                    default -> ErrorType.BAD_REQUEST;
                };
                return GraphqlErrorBuilder.newError(env).errorType(type).message(api.getMessage())
                        .extensions(Map.of("code", api.code().name(), "reason", api.reason() == null ? "" : api.reason(),
                                "fields", api.fields()))
                        .build();
            }
        };
    }
}
