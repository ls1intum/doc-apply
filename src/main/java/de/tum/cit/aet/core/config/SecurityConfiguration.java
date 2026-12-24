package de.tum.cit.aet.core.config;

import de.tum.cit.aet.core.security.CookieRequestOriginFilter;
import de.tum.cit.aet.core.security.CustomJwtAuthenticationConverter;
import de.tum.cit.aet.core.security.SpaWebFilter;
import de.tum.cit.aet.core.security.UnrecoverableTokenCookieClearingEntryPoint;
import de.tum.cit.aet.core.util.CookieUtils;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.CsrfConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.filter.CorsFilter;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;

@Configuration
@EnableMethodSecurity(securedEnabled = true)
public class SecurityConfiguration {

    private final CustomJwtAuthenticationConverter customJwtAuthenticationConverter;
    private final CorsFilter corsFilter;
    private final Set<String> allowedOrigins;
    private final String contentSecurityPolicy;
    private final boolean apiDocsEnabled;

    public SecurityConfiguration(
        CustomJwtAuthenticationConverter customJwtAuthenticationConverter,
        CorsFilter corsFilter,
        @Value("${app.webauthn.allowed-origins:http://localhost:4200,http://localhost:8080}") Set<String> allowedOrigins,
        @Value("${keycloak.url}") String keycloakUrl,
        @Value("${springdoc.api-docs.enabled:false}") boolean apiDocsEnabled
    ) {
        this.customJwtAuthenticationConverter = customJwtAuthenticationConverter;
        this.corsFilter = corsFilter;
        this.allowedOrigins = allowedOrigins;
        this.contentSecurityPolicy = contentSecurityPolicy(keycloakUrl);
        this.apiDocsEnabled = apiDocsEnabled;
    }

    /**
     * Builds the policy the client runs under. It loads everything from its own origin, except that staff sign in
     * through Keycloak and uploaded files are shown from memory. Styles stay inline because Angular and the
     * editor set them at runtime.
     *
     * @param keycloakUrl base URL of the Keycloak instance
     * @return the policy directives
     */
    private static String contentSecurityPolicy(String keycloakUrl) {
        UriComponents keycloak = UriComponentsBuilder.fromUriString(keycloakUrl).build();
        String keycloakOrigin =
            keycloak.getScheme() + "://" + keycloak.getHost() + (keycloak.getPort() == -1 ? "" : ":" + keycloak.getPort());
        return String.join(
            "; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self' 'unsafe-inline'",
            "img-src 'self' data: blob:",
            "font-src 'self' data:",
            "connect-src 'self' " + keycloakOrigin,
            "frame-src 'self' blob: " + keycloakOrigin,
            "object-src 'none'",
            "base-uri 'self'",
            "form-action 'self'",
            "frame-ancestors 'self'"
        );
    }

    /**
     * Spring Security configuration.
     *
     * Spring's CSRF tokens are off. Staff authenticate by a header that no foreign page can set, and for
     * applicants, whose session is a cookie, {@link CookieRequestOriginFilter} refuses state-changing requests
     * from another origin. HTTP Strict Transport Security is off because the reverse proxy,
     * typically nginx, sets that header itself.
     *
     * The authorization rules are evaluated in the order they are declared. Two of the endpoints opened
     * there are not actually public and are guarded elsewhere: a reference letter authenticates by the
     * token in its own path, and the reverse proxy does not forward the Prometheus endpoint. Which URLs reach
     * the client rather than a controller is decided by {@link SpaWebFilter}, worth reading alongside
     * these rules.
     *
     * @param http the {@link HttpSecurity} to modify
     * @return the {@link SecurityFilterChain}
     * @throws Exception if an error occurs
     */
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(CsrfConfigurer::disable)
            .addFilterBefore(corsFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterAfter(new CookieRequestOriginFilter(allowedOrigins), CorsFilter.class)
            .addFilterAfter(new SpaWebFilter(), BasicAuthenticationFilter.class)
            .headers(headers ->
                headers
                    .contentSecurityPolicy(csp -> csp.policyDirectives(contentSecurityPolicy))
                    .frameOptions(HeadersConfigurer.FrameOptionsConfig::sameOrigin)
                    .referrerPolicy(referrer -> referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                    .httpStrictTransportSecurity((HeadersConfigurer.HstsConfig::disable))
                    .permissionsPolicyHeader(permissions ->
                        permissions.policy(
                            "camera=(), fullscreen=(*), geolocation=(), gyroscope=(), magnetometer=(), microphone=(), midi=(), payment=(), sync-xhr=()"
                        )
                    )
            )
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(requests ->
                requests
                    .requestMatchers("/", "/index.html", "/public/**")
                    .permitAll()
                    .requestMatchers("/*.js", "/*.css", "/*.map", "/*.json")
                    .permitAll()
                    .requestMatchers("/manifest.webapp", "/robots.txt")
                    .permitAll()
                    .requestMatchers("/googledd0b8a13f86d0918.html")
                    .permitAll()
                    .requestMatchers("/sitemap.xml")
                    .permitAll()
                    .requestMatchers("/assets/**")
                    .permitAll()
                    .requestMatchers("/content/**", "/i18n/*.json", "/logo/*")
                    .permitAll()
                    .requestMatchers("/media/**")
                    .permitAll()
                    .requestMatchers("/images/**")
                    .permitAll()
                    .requestMatchers("/favicon.ico")
                    .permitAll()
                    .requestMatchers("/management/info", "/management/health")
                    .permitAll()
                    .requestMatchers("/api/admin/**", "/api/*/admin/**")
                    .hasRole("ADMIN")
                    .requestMatchers("/api/public/config")
                    .permitAll()
                    .requestMatchers(org.springframework.http.HttpMethod.GET, "/api/public/address-suggestions")
                    .permitAll()
                    .requestMatchers("/api/jobs/available", "/api/jobs/filters", "/api/jobs/available/**", "/api/jobs/detail/**")
                    .permitAll()
                    .requestMatchers("/api/auth/login")
                    .permitAll()
                    .requestMatchers("/api/auth/send-code")
                    .permitAll()
                    .requestMatchers("/api/auth/otp-complete")
                    .permitAll()
                    .requestMatchers("/api/auth/logout")
                    .permitAll()
                    .requestMatchers("/api/auth/refresh")
                    .permitAll()
                    .requestMatchers("/api/export/job/preview/pdf")
                    .authenticated()
                    .requestMatchers("/api/export/job/*/pdf")
                    .permitAll()
                    .requestMatchers("/api/reference-letters/**")
                    .permitAll()
                    .requestMatchers(
                        org.springframework.http.HttpMethod.GET,
                        "/api/schools",
                        "/api/schools/with-departments",
                        "/api/schools/*"
                    )
                    .permitAll()
                    .requestMatchers(org.springframework.http.HttpMethod.GET, "/api/departments", "/api/departments/*")
                    .permitAll()
                    .requestMatchers("/api/**")
                    .authenticated()
                    .requestMatchers("/login/webauthn")
                    .permitAll()
                    .requestMatchers("/.well-known/jwks.json")
                    .permitAll()
                    .requestMatchers("/.well-known/assetlinks.json")
                    .permitAll()
                    .requestMatchers("/management/**")
                    .hasRole("ADMIN")
                    .requestMatchers("/api-docs/**", "/api-docs.yaml", "/swagger-ui/**")
                    .access((authentication, context) -> new AuthorizationDecision(apiDocsEnabled))
                    .anyRequest()
                    .denyAll()
            )
            .oauth2ResourceServer(oauth2 ->
                oauth2
                    .authenticationEntryPoint(new UnrecoverableTokenCookieClearingEntryPoint())
                    .bearerTokenResolver(CookieUtils.bearerTokenResolver())
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(customJwtAuthenticationConverter))
            );
        return http.build();
    }
}
