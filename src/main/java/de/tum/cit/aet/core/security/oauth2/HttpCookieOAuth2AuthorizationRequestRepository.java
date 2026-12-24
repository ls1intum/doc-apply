package de.tum.cit.aet.core.security.oauth2;

import de.tum.cit.aet.core.security.otp.OtpUtil;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.web.util.WebUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stores the pending {@link OAuth2AuthorizationRequest} in a short-lived, HMAC-signed cookie instead of the
 * HTTP session.
 *
 * Required for Apple Sign In: Apple returns the authorization code via a cross-site {@code form_post} (a POST
 * from {@code appleid.apple.com}), on which a {@code SameSite=Strict/Lax} session cookie would not be sent —
 * so the default session-backed repository cannot find the saved request. This cookie is written with
 * {@code SameSite=None; Secure; HttpOnly}.
 *
 * Security: the cookie value is read before authentication, so it is treated as untrusted. It is signed with
 * HMAC-SHA256 using a key derived from a server-side secret, and the signature is verified (constant-time)
 * before the payload is read. The payload is plain JSON, so reading it cannot create arbitrary objects.
 */
@Slf4j
public class HttpCookieOAuth2AuthorizationRequestRepository implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    private static final String COOKIE_NAME = "oauth2_auth_request";
    private static final Duration COOKIE_TTL = Duration.ofMinutes(5);
    private static final String SEPARATOR = ".";

    /** Separates the cookie key from the other uses of the server secret. */
    private static final String KEY_PURPOSE = "oauth2-authorization-request-cookie";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final String cookieKey;

    public HttpCookieOAuth2AuthorizationRequestRepository(String hmacSecret) {
        this.cookieKey = OtpUtil.hmacSha256Base64(hmacSecret, KEY_PURPOSE);
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        return readCookie(request).map(this::verifyAndRead).orElse(null);
    }

    @Override
    public void saveAuthorizationRequest(
        OAuth2AuthorizationRequest authorizationRequest,
        HttpServletRequest request,
        HttpServletResponse response
    ) {
        if (authorizationRequest == null) {
            writeCookie(response, "", 0);
            return;
        }
        String payload = Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(JSON.writeValueAsBytes(StoredRequest.of(authorizationRequest)));
        String signed = payload + SEPARATOR + OtpUtil.hmacSha256Base64(cookieKey, payload);
        writeCookie(response, signed, (int) COOKIE_TTL.toSeconds());
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request, HttpServletResponse response) {
        OAuth2AuthorizationRequest authorizationRequest = loadAuthorizationRequest(request);
        if (authorizationRequest != null) {
            writeCookie(response, "", 0);
        }
        return authorizationRequest;
    }

    private Optional<String> readCookie(HttpServletRequest request) {
        Cookie cookie = WebUtils.getCookie(request, COOKIE_NAME);
        return cookie == null || cookie.getValue() == null || cookie.getValue().isBlank()
            ? Optional.empty()
            : Optional.of(cookie.getValue());
    }

    private void writeCookie(HttpServletResponse response, String value, int maxAgeSeconds) {
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, value)
            .httpOnly(true)
            .secure(true)
            .sameSite("None")
            .path("/")
            .maxAge(maxAgeSeconds)
            .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private OAuth2AuthorizationRequest verifyAndRead(String value) {
        int separatorIndex = value.lastIndexOf(SEPARATOR);
        if (separatorIndex <= 0 || separatorIndex == value.length() - 1) {
            return null;
        }
        String payload = value.substring(0, separatorIndex);
        String signature = value.substring(separatorIndex + 1);
        if (!OtpUtil.constantTimeEquals(OtpUtil.hmacSha256Base64(cookieKey, payload), signature)) {
            log.debug("Rejecting OAuth2 authorization-request cookie with invalid signature");
            return null;
        }
        try {
            StoredRequest stored = JSON.readValue(Base64.getUrlDecoder().decode(payload), StoredRequest.class);
            if (Instant.ofEpochSecond(stored.issuedAt()).plus(COOKIE_TTL).isBefore(Instant.now())) {
                log.debug("Rejecting expired OAuth2 authorization-request cookie");
                return null;
            }
            return stored.toRequest();
        } catch (JacksonException | IllegalArgumentException e) {
            log.debug("Discarding unreadable OAuth2 authorization-request cookie: {}", e.getMessage());
            return null;
        }
    }

    /**
     * The fields of an authorization request that the callback needs.
     */
    private record StoredRequest(
        long issuedAt,
        String authorizationUri,
        String authorizationRequestUri,
        String clientId,
        String redirectUri,
        Set<String> scopes,
        String state,
        Map<String, Object> additionalParameters,
        Map<String, Object> attributes
    ) {
        private static StoredRequest of(OAuth2AuthorizationRequest request) {
            return new StoredRequest(
                Instant.now().getEpochSecond(),
                request.getAuthorizationUri(),
                request.getAuthorizationRequestUri(),
                request.getClientId(),
                request.getRedirectUri(),
                request.getScopes(),
                request.getState(),
                request.getAdditionalParameters(),
                request.getAttributes()
            );
        }

        private OAuth2AuthorizationRequest toRequest() {
            return OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri(authorizationUri)
                .authorizationRequestUri(authorizationRequestUri)
                .clientId(clientId)
                .redirectUri(redirectUri)
                .scopes(scopes)
                .state(state)
                .additionalParameters(additionalParameters)
                .attributes(attributes)
                .build();
        }
    }
}
