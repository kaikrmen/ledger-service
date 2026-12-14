package io.github.kaikrmen.ledger.security;

import io.github.kaikrmen.ledger.security.ApiKeys.Caller;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication
@EnableConfigurationProperties(ApiKeys.class)
class SecurityConfig {

    private static final String CONTENT_SECURITY_POLICY =
            "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' data:; "
                    + "connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'";

    @Bean
    SecurityFilterChain security(HttpSecurity http, ApiKeys keys, HandlerExceptionResolver handlerExceptionResolver) {
        String writer = Caller.WRITER.name();
        String reader = Caller.READER.name();
        return http.authorizeHttpRequests(requests -> requests
                        // The page, its data and the API documentation. Everything else needs a key.
                        .requestMatchers(
                                HttpMethod.GET,
                                "/",
                                "/index.html",
                                "/ledger.css",
                                "/ledger.js",
                                "/icon.svg",
                                "/overview",
                                "/docs",
                                "/swagger-ui/**",
                                "/openapi.json",
                                "/openapi.json/swagger-config",
                                "/actuator/health")
                        .permitAll()
                        .requestMatchers("/internal/**")
                        .hasAuthority(Caller.CRON.name())
                        .requestMatchers(HttpMethod.GET, "/api/v1/**")
                        .hasAnyAuthority(writer, reader)
                        .requestMatchers("/api/v1/**")
                        .hasAuthority(writer)
                        .anyRequest()
                        .denyAll())
                .addFilterBefore(new ApiKeyFilter(keys), AuthorizationFilter.class)
                // No cookies and no sessions, so there is nothing for a forged request to use.
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .headers(headers -> headers.contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                        .referrerPolicy(referrer -> {}))
                .exceptionHandling(errors -> errors.authenticationEntryPoint((request, response, failure) ->
                                handlerExceptionResolver.resolveException(request, response, null, failure))
                        .accessDeniedHandler((request, response, failure) ->
                                handlerExceptionResolver.resolveException(request, response, null, failure)))
                .build();
    }
}
