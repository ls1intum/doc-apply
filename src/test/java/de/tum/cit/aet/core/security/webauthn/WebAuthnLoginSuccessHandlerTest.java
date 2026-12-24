package de.tum.cit.aet.core.security.webauthn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tum.cit.aet.core.exception.EntityNotFoundException;
import de.tum.cit.aet.core.service.AppTokenService;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.dto.auth.AuthResponseDTO;
import de.tum.cit.aet.usermanagement.dto.auth.AuthSessionInfoDTO;
import de.tum.cit.aet.usermanagement.service.UserService;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.TestingAuthenticationToken;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class WebAuthnLoginSuccessHandlerTest {

    @Mock
    private UserService userService;

    @Mock
    private AppTokenService appTokenService;

    @Mock
    private ObjectMapper objectMapper;

    private WebAuthnLoginSuccessHandler handler;

    @BeforeEach
    void setUp() {
        handler = new WebAuthnLoginSuccessHandler(userService, appTokenService, objectMapper);
    }

    @Test
    void issuesAppSessionCookiesOnSuccessfulPasskeyAuthentication() throws Exception {
        UUID userId = UUID.randomUUID();
        User user = new User();
        user.setUserId(userId);
        doReturn(user).when(userService).findById(userId.toString());
        when(appTokenService.issueFor(user)).thenReturn(new AuthResponseDTO("access", "refresh", 300, 2_592_000));

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession ceremonySession = new MockHttpSession();
        request.setSession(ceremonySession);
        MockHttpServletResponse response = new MockHttpServletResponse();
        handler.onAuthenticationSuccess(request, response, new TestingAuthenticationToken(userId.toString(), null));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(ceremonySession.isInvalid()).isTrue();
        assertThat(response.getHeaders("Set-Cookie")).anyMatch(c -> c.startsWith("__Host-access_token="));
        assertThat(response.getHeaders("Set-Cookie")).anyMatch(c -> c.startsWith("__Host-refresh_token="));
        verify(appTokenService).issueFor(user);
        verify(objectMapper).writeValue(any(java.io.OutputStream.class), any(AuthSessionInfoDTO.class));
    }

    @Test
    void returnsUnauthorizedWhenNoUserMatchesPrincipal() throws Exception {
        doThrow(new EntityNotFoundException("not found")).when(userService).findById("ghost");

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        handler.onAuthenticationSuccess(request, response, new TestingAuthenticationToken("ghost", null));

        assertThat(response.getStatus()).isEqualTo(401);
        verify(appTokenService, org.mockito.Mockito.never()).issueFor(any());
    }
}
