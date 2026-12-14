package de.tum.cit.aet.core.config;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import de.tum.cit.aet.core.security.oauth2.AppleAuthorizationRequestResolver;
import de.tum.cit.aet.core.security.oauth2.AppleUserAttributesFilter;
import de.tum.cit.aet.core.security.oauth2.HttpCookieOAuth2AuthorizationRequestRepository;
import de.tum.cit.aet.core.security.oauth2.OAuth2LoginSuccessHandler;
import de.tum.cit.aet.core.service.AppTokenService;
import de.tum.cit.aet.usermanagement.service.UserService;
import java.security.KeyFactory;
import java.security.interfaces.ECPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.client.endpoint.DefaultOAuth2TokenRequestParametersConverter;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.util.MultiValueMap;
import tools.jackson.databind.ObjectMapper;

/**
 * Security chain that lets DocApply perform Google/Apple sign-in directly (replacing Keycloak IdP
 * brokering for the decommissioned external-login realm). It is a separate, higher-priority filter chain
 * matching only the OAuth2 endpoints, so the stateless resource-server chain ({@code /api/**}) is untouched.
 *
 * Activated only under the {@code social-login} profile: this keeps the {@code ClientRegistrationRepository}
 * auto-configuration (and this chain) out of dev/test/CI, where no OAuth2 client credentials are configured.
 * Enable in deployments via {@code SPRING_PROFILES_ACTIVE=...,social-login} together with the Google and
 * Apple client credentials.
 */
@Configuration
@Profile("social-login")
public class OAuth2LoginSecurityConfiguration {

    private static final String APPLE_REGISTRATION_ID = "apple";
    private static final String APPLE_AUDIENCE = "https://appleid.apple.com";

    private final String clientUrl;
    private final String appleTeamId;
    private final String appleKeyId;
    private final String appleClientId;
    private final String applePrivateKeyPem;

    public OAuth2LoginSecurityConfiguration(
        @Value("${aet.client.url}") String clientUrl,
        @Value("${aet.apple.team-id:}") String appleTeamId,
        @Value("${aet.apple.key-id:}") String appleKeyId,
        @Value("${aet.apple.client-id:}") String appleClientId,
        @Value("${aet.apple.private-key:}") String applePrivateKeyPem
    ) {
        this.clientUrl = clientUrl;
        this.appleTeamId = appleTeamId;
        this.appleKeyId = appleKeyId;
        this.appleClientId = appleClientId;
        this.applePrivateKeyPem = applePrivateKeyPem;
    }

    /**
     * Success handler that turns a completed Google/Apple sign-in into an app-issued cookie session.
     *
     * @param userService     provisions the local user from the verified provider identity
     * @param appTokenService mints the app access/refresh tokens
     * @return the configured success handler
     */
    @Bean
    public OAuth2LoginSuccessHandler oauth2LoginSuccessHandler(UserService userService, AppTokenService appTokenService) {
        return new OAuth2LoginSuccessHandler(userService, appTokenService, clientUrl);
    }

    /**
     * Stores the pending authorization request in a {@code SameSite=None}, HMAC-signed cookie so Apple's
     * cross-site {@code form_post} callback can recover it.
     *
     * @param hmacSecret server-side secret used to sign and verify the cookie
     * @return the cookie-based authorization request repository
     */
    @Bean
    public HttpCookieOAuth2AuthorizationRequestRepository authorizationRequestRepository(
        @Value("${security.otp.hmac-secret}") String hmacSecret
    ) {
        return new HttpCookieOAuth2AuthorizationRequestRepository(hmacSecret);
    }

    /**
     * Captures the name Apple returns only on first consent (as a {@code user} form field).
     *
     * @param objectMapper JSON mapper used to parse the payload
     * @return the Apple name-capturing filter
     */
    @Bean
    public AppleUserAttributesFilter appleUserAttributesFilter(ObjectMapper objectMapper) {
        return new AppleUserAttributesFilter(objectMapper);
    }

    /**
     * Adds {@code response_mode=form_post} to Apple authorization requests.
     *
     * @param clientRegistrationRepository the configured client registrations
     * @return the Apple-aware authorization request resolver
     */
    @Bean
    public AppleAuthorizationRequestResolver appleAuthorizationRequestResolver(ClientRegistrationRepository clientRegistrationRepository) {
        return new AppleAuthorizationRequestResolver(clientRegistrationRepository);
    }

    /**
     * Token-response client that authenticates Apple's token request with a client secret. Apple accepts only
     * {@code client_secret_post} whose secret is an ES256 JWT ({@code iss}=team id, {@code sub}=services id,
     * {@code aud=https://appleid.apple.com}); it rejects the standard {@code client_assertion} of
     * {@code private_key_jwt} with {@code invalid_client}. Other providers (e.g. Google) keep the default parameters.
     *
     * @return the access-token response client
     */
    @Bean
    public RestClientAuthorizationCodeTokenResponseClient accessTokenResponseClient() {
        ECPrivateKey applePrivateKey = applePrivateKey();
        DefaultOAuth2TokenRequestParametersConverter<OAuth2AuthorizationCodeGrantRequest> defaultConverter =
            new DefaultOAuth2TokenRequestParametersConverter<>();
        RestClientAuthorizationCodeTokenResponseClient client = new RestClientAuthorizationCodeTokenResponseClient();
        client.setParametersConverter(grantRequest -> {
            MultiValueMap<String, String> parameters = defaultConverter.convert(grantRequest);
            if (APPLE_REGISTRATION_ID.equals(grantRequest.getClientRegistration().getRegistrationId())) {
                parameters.set(OAuth2ParameterNames.CLIENT_SECRET, appleClientSecret(applePrivateKey));
            }
            return parameters;
        });
        return client;
    }

    /**
     * Signs the short-lived client secret JWT that Apple expects in the {@code client_secret} parameter.
     *
     * @param privateKey the Apple sign-in private key
     * @return the serialized ES256 client secret
     */
    String appleClientSecret(ECPrivateKey privateKey) {
        Instant now = Instant.now();
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(appleKeyId).build();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
            .issuer(appleTeamId)
            .subject(appleClientId)
            .audience(APPLE_AUDIENCE)
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plus(5, ChronoUnit.MINUTES)))
            .build();
        try {
            SignedJWT jwt = new SignedJWT(header, claims);
            jwt.sign(new ECDSASigner(privateKey));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException("Could not sign the Apple sign-in client secret", e);
        }
    }

    /**
     * Reads Apple's PKCS#8 private key, accepting line breaks that an environment variable escaped as {@code \n}.
     *
     * @return the Apple sign-in private key
     */
    ECPrivateKey applePrivateKey() {
        try {
            String base64 = applePrivateKeyPem
                .replace("\\n", "\n")
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
            return (ECPrivateKey) KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
        } catch (Exception e) {
            throw new IllegalStateException("Invalid Apple sign-in private key (aet.apple.private-key)", e);
        }
    }

    /**
     * Higher-priority filter chain that handles only the OAuth2 login endpoints via redirect-based
     * {@code oauth2Login}, leaving the stateless resource-server chain to serve {@code /api/**}.
     * CSRF protection stays on for every endpoint except Apple's callback. Apple returns the authorization
     * code with {@code response_mode=form_post}, a cross-site POST from appleid.apple.com that cannot carry
     * a DocApply CSRF token, so the token check would reject every Apple sign-in. That single POST is still
     * protected against forgery: the OAuth2 {@code state} parameter must match the authorization request
     * stored in the HMAC-signed cookie, and the code is only redeemed with the signed Apple client secret.
     * Google uses a GET callback, which CSRF protection does not check. Apple posts the name as a
     * {@code user} form field on first consent, so it is captured before authentication.
     *
     * @param http                          the HTTP security builder
     * @param oauth2LoginSuccessHandler     handler that issues the app session on success
     * @param authorizationRequestRepository cookie-based repository for the pending authorization request
     * @param appleAuthorizationRequestResolver resolver adding {@code form_post} for Apple
     * @param accessTokenResponseClient     token client that sends Apple's signed client secret
     * @param appleUserAttributesFilter     captures Apple's first-login name
     * @return the OAuth2 login security filter chain
     * @throws Exception if the chain cannot be built
     */
    @Bean
    @Order(1)
    public SecurityFilterChain oauth2LoginFilterChain(
        HttpSecurity http,
        OAuth2LoginSuccessHandler oauth2LoginSuccessHandler,
        HttpCookieOAuth2AuthorizationRequestRepository authorizationRequestRepository,
        AppleAuthorizationRequestResolver appleAuthorizationRequestResolver,
        RestClientAuthorizationCodeTokenResponseClient accessTokenResponseClient,
        AppleUserAttributesFilter appleUserAttributesFilter
    ) throws Exception {
        String redirectBase = clientUrl.endsWith("/") ? clientUrl.substring(0, clientUrl.length() - 1) : clientUrl;
        AuthenticationFailureHandler failureHandler = (request, response, exception) ->
            response.sendRedirect(redirectBase + "/?login_error=oauth");

        http
            .securityMatcher("/oauth2/**", "/login/oauth2/**")
            .csrf(csrf ->
                csrf.ignoringRequestMatchers(
                    PathPatternRequestMatcher.pathPattern(HttpMethod.POST, AppleUserAttributesFilter.CALLBACK_PATH)
                )
            )
            .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
            .addFilterBefore(appleUserAttributesFilter, OAuth2LoginAuthenticationFilter.class)
            .oauth2Login(oauth ->
                oauth
                    .authorizationEndpoint(authorization ->
                        authorization
                            .authorizationRequestResolver(appleAuthorizationRequestResolver)
                            .authorizationRequestRepository(authorizationRequestRepository)
                    )
                    .tokenEndpoint(token -> token.accessTokenResponseClient(accessTokenResponseClient))
                    .successHandler(oauth2LoginSuccessHandler)
                    .failureHandler(failureHandler)
            );
        return http.build();
    }
}
