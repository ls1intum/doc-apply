package de.tum.cit.aet.core.security;

import de.tum.cit.aet.core.util.CookieUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;

/**
 * Refuses a state-changing request that carries a session cookie but was sent by a page of another origin.
 * Browsers attach the cookies by themselves, and {@code SameSite} still allows other hosts of the same domain.
 * Requests without a session cookie authenticate by a header that no foreign page can set and pass through.
 */
public class CookieRequestOriginFilter extends OncePerRequestFilter {

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");
    private static final Set<String> OWN_FETCH_SITES = Set.of("same-origin", "none");

    private final Set<String> allowedOrigins;

    public CookieRequestOriginFilter(Set<String> allowedOrigins) {
        this.allowedOrigins = Set.copyOf(allowedOrigins);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        boolean hasSessionCookie =
            WebUtils.getCookie(request, CookieUtils.ACCESS_TOKEN_COOKIE) != null ||
            WebUtils.getCookie(request, CookieUtils.REFRESH_TOKEN_COOKIE) != null;
        return SAFE_METHODS.contains(request.getMethod()) || !hasSessionCookie;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
        throws ServletException, IOException {
        if (!isOwnOrigin(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean isOwnOrigin(HttpServletRequest request) {
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin == null) {
            String fetchSite = request.getHeader("Sec-Fetch-Site");
            return fetchSite == null || OWN_FETCH_SITES.contains(fetchSite);
        }
        return allowedOrigins.contains(origin) || isRequestedHost(origin, request.getHeader(HttpHeaders.HOST));
    }

    private static boolean isRequestedHost(String origin, String host) {
        try {
            String authority = URI.create(origin).getAuthority();
            return authority != null && authority.equalsIgnoreCase(host);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
