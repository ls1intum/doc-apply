package de.tum.cit.aet.core.util;

import static org.assertj.core.api.Assertions.assertThat;

import de.tum.cit.aet.usermanagement.dto.auth.AuthResponseDTO;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

class CookieUtilsTest {

    /**
     * Both cookies must use SameSite=Strict so the browser never attaches them to cross-site requests.
     */
    @Test
    void shouldSetBothCookiesWithStrictSameSite() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        AuthResponseDTO tokens = new AuthResponseDTO("access-tok", "refresh-tok", 300, 1800);

        CookieUtils.setAuthCookies(response, tokens);

        List<String> setCookieHeaders = response.getHeaders("Set-Cookie");
        assertThat(setCookieHeaders).hasSize(2);

        String accessCookie = setCookieHeaders
            .stream()
            .filter(h -> h.startsWith("__Host-access_token="))
            .findFirst()
            .orElseThrow();
        String refreshCookie = setCookieHeaders
            .stream()
            .filter(h -> h.startsWith("__Host-refresh_token="))
            .findFirst()
            .orElseThrow();

        assertThat(accessCookie).contains("SameSite=Strict");
        assertThat(refreshCookie).contains("SameSite=Strict");

        assertThat(accessCookie).contains("HttpOnly");
        assertThat(accessCookie).contains("Secure");
        assertThat(refreshCookie).contains("HttpOnly");
        assertThat(refreshCookie).contains("Secure");

        assertThat(accessCookie).contains("__Host-access_token=access-tok");
        assertThat(refreshCookie).contains("__Host-refresh_token=refresh-tok");

        assertThat(accessCookie).contains("Max-Age=300");
        assertThat(refreshCookie).contains("Max-Age=1800");
    }

    @Test
    void shouldClearBothCookiesWithStrictSameSite() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        CookieUtils.setAuthCookies(response, null);

        List<String> setCookieHeaders = response.getHeaders("Set-Cookie");
        assertThat(setCookieHeaders).hasSize(2);

        String clearAccess = setCookieHeaders
            .stream()
            .filter(h -> h.startsWith("__Host-access_token="))
            .findFirst()
            .orElseThrow();
        String clearRefresh = setCookieHeaders
            .stream()
            .filter(h -> h.startsWith("__Host-refresh_token="))
            .findFirst()
            .orElseThrow();

        assertThat(clearAccess).contains("SameSite=Strict");
        assertThat(clearRefresh).contains("SameSite=Strict");

        assertThat(clearAccess).contains("Max-Age=0");
        assertThat(clearRefresh).contains("Max-Age=0");
    }
}
