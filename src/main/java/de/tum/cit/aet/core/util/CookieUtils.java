package de.tum.cit.aet.core.util;

import de.tum.cit.aet.usermanagement.dto.auth.AuthResponseDTO;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.web.util.WebUtils;

/**
 * Helpers for writing and clearing cookies.
 */
public class CookieUtils {

    /**
     * Name of the access-token cookie. The prefix makes browsers accept it only from this exact host, so a
     * neighbouring host cannot set one.
     */
    public static final String ACCESS_TOKEN_COOKIE = "__Host-access_token";

    /**
     * Name of the refresh-token cookie, with the same host prefix.
     */
    public static final String REFRESH_TOKEN_COOKIE = "__Host-refresh_token";

    private CookieUtils() {}

    /**
     * Resolves the bearer token from the access-token cookie of an app session, or from the Authorization
     * header that TUM staff send with their Keycloak token. It never refreshes a token: rotation is single-use,
     * so doing it here would race the concurrent requests of a page load and end the session.
     *
     * @return a read-only resolver
     */
    public static BearerTokenResolver bearerTokenResolver() {
        DefaultBearerTokenResolver headerResolver = new DefaultBearerTokenResolver();
        return request -> {
            Cookie accessCookie = WebUtils.getCookie(request, ACCESS_TOKEN_COOKIE);
            if (accessCookie != null && accessCookie.getValue() != null && !accessCookie.getValue().isBlank()) {
                return accessCookie.getValue();
            }
            return headerResolver.resolve(request);
        };
    }

    /**
     * Sets or clears authentication cookies. If {@code tokens} is non-null, new cookies are set;
     * if {@code null}, existing cookies are cleared.
     *
     * @param response the HTTP response to append {@code Set-Cookie} headers to
     * @param tokens   token payload (access & refresh); {@code null} clears cookies
     */
    public static void setAuthCookies(HttpServletResponse response, AuthResponseDTO tokens) {
        if (tokens != null) {
            ResponseCookie accessCookie = ResponseCookie.from(ACCESS_TOKEN_COOKIE, tokens.accessToken())
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path("/")
                .maxAge(Duration.ofSeconds(tokens.expiresIn()))
                .build();
            ResponseCookie refreshCookie = ResponseCookie.from(REFRESH_TOKEN_COOKIE, tokens.refreshToken())
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path("/")
                .maxAge(Duration.ofSeconds(tokens.refreshExpiresIn()))
                .build();
            response.addHeader(HttpHeaders.SET_COOKIE, accessCookie.toString());
            response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
        } else {
            ResponseCookie clearAccess = ResponseCookie.from(ACCESS_TOKEN_COOKIE, "")
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path("/")
                .maxAge(0)
                .build();
            ResponseCookie clearRefresh = ResponseCookie.from(REFRESH_TOKEN_COOKIE, "")
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path("/")
                .maxAge(0)
                .build();
            response.addHeader(HttpHeaders.SET_COOKIE, clearAccess.toString());
            response.addHeader(HttpHeaders.SET_COOKIE, clearRefresh.toString());
        }
    }
}
