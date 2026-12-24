package de.tum.cit.aet.usermanagement.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.core.constants.RateLimit;
import de.tum.cit.aet.core.service.AppTokenService;
import de.tum.cit.aet.core.service.JwtService;
import de.tum.cit.aet.usermanagement.constants.OtpPurpose;
import de.tum.cit.aet.usermanagement.constants.UserRole;
import de.tum.cit.aet.usermanagement.domain.EmailVerificationOtp;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.domain.UserResearchGroupRole;
import de.tum.cit.aet.usermanagement.dto.UpdateUserNameDTO;
import de.tum.cit.aet.usermanagement.dto.auth.AuthSessionInfoDTO;
import de.tum.cit.aet.usermanagement.dto.auth.LoginRequestDTO;
import de.tum.cit.aet.usermanagement.dto.auth.OtpCompleteDTO;
import de.tum.cit.aet.usermanagement.repository.EmailVerificationOtpRepository;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.usermanagement.repository.UserResearchGroupRoleRepository;
import de.tum.cit.aet.usermanagement.service.KeycloakAuthenticationService;
import de.tum.cit.aet.usermanagement.service.KeycloakUserService;
import de.tum.cit.aet.usermanagement.service.UserService;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.MvcTestClient;
import de.tum.cit.aet.utility.security.JwtPostProcessors;
import de.tum.cit.aet.utility.testdata.EmailVerificationOtpTestData;
import de.tum.cit.aet.utility.testdata.ResearchGroupTestData;
import de.tum.cit.aet.utility.testdata.UserTestData;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Integration tests for {@link de.tum.cit.aet.usermanagement.web.AuthenticationResource} that exercise the local
 * email/password sign-in and the OTP registration end to end.
 *
 * {@code UserService} is a spy in the test security context, so the user lookup for the password sign-in is
 * stubbed; the password encoder, OTP verification and app-token minting are the real beans.
 */
public class AuthenticationResourceTest extends AbstractResourceTest {

    private static final String LOGIN_PATH = "/api/auth/login";
    private static final String EMAIL = "applicant@example.org";
    private static final String PASSWORD = "secret-password";
    private static final String OTP_COMPLETE_PATH = "/api/auth/otp-complete";
    private static final String CURRENT_USER_PATH = "/api/users/me";
    private static final String PASSKEYS_PATH = "/api/auth/passkeys";
    private static final String OTP_CODE = "12345678";

    @Autowired
    MvcTestClient api;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    UserService userService;

    @Autowired
    DatabaseCleaner databaseCleaner;

    @Autowired
    UserRepository userRepository;

    @Autowired
    ResearchGroupRepository researchGroupRepository;

    @Autowired
    UserResearchGroupRoleRepository roleRepository;

    @Autowired
    EmailVerificationOtpRepository otpRepository;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    AppTokenService appTokenService;

    @Autowired
    JwtService jwtService;

    @Autowired
    KeycloakUserService keycloakUserService;

    @Autowired
    AuthenticationResource authenticationResource;

    @Value("${app.token.issuer}")
    String appIssuer;

    @Value("${security.otp.hmac-secret}")
    String otpHmacSecret;

    private User user;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
        api.withoutPostProcessors();
        Mockito.reset(userService);

        user = new User();
        user.setUserId(UUID.randomUUID());
        user.setEmail(EMAIL);
        user.setFirstName("Max");
        user.setLastName("Applicant");
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        user.setEmailVerified(true);
    }

    @Test
    void shouldSendStrictContentSecurityPolicyWhenAnyPageIsRequested() {
        MockHttpServletResponse response = api.getAndReturnResponse("/api/schools", null, 200);

        assertThat(response.getHeader("Content-Security-Policy"))
            .contains("script-src 'self';", "object-src 'none'", "base-uri 'self'", "frame-ancestors 'self'")
            .doesNotContain("script-src 'self' 'unsafe-inline'");
    }

    @ParameterizedTest
    @ValueSource(strings = { "/management/env", "/management/prometheus", "/management/loggers" })
    void shouldRefuseManagementEndpointWhenUserIsNoAdmin(String path) {
        api.getAndRead(path, null, Void.class, 401);
        api.with(JwtPostProcessors.jwtUser(UUID.randomUUID(), "ROLE_APPLICANT")).getAndRead(path, null, Void.class, 403);
    }

    @Test
    void shouldIssueSessionCookiesWhenCredentialsAreValid() {
        doReturn(Optional.of(user)).when(userService).findByEmail(EMAIL);

        MockHttpServletResponse response = api.postAndReturnResponse(LOGIN_PATH, new LoginRequestDTO(EMAIL, PASSWORD), 200);

        List<String> setCookies = response.getHeaders("Set-Cookie");
        assertThat(setCookies).anyMatch(header -> header.startsWith("__Host-access_token="));
        assertThat(setCookies).anyMatch(header -> header.startsWith("__Host-refresh_token="));
    }

    @Test
    void shouldRejectLoginWhenPasswordIsWrong() {
        doReturn(Optional.of(user)).when(userService).findByEmail(EMAIL);

        api.postAndRead(LOGIN_PATH, new LoginRequestDTO(EMAIL, "wrong-password"), Void.class, 401);
    }

    @Test
    void shouldRejectLoginWhenEmailIsUnverified() {
        user.setEmailVerified(false);
        doReturn(Optional.of(user)).when(userService).findByEmail(EMAIL);

        api.postAndRead(LOGIN_PATH, new LoginRequestDTO(EMAIL, PASSWORD), Void.class, 401);
    }

    @Test
    void shouldRefuseValidCredentialsWhenAccountCollectedTooManyFailures() {
        doReturn(Optional.of(user)).when(userService).findByEmail(EMAIL);
        for (int i = 0; i < RateLimit.LOGIN_FAILURES_PER_ACCOUNT.getMaxRequests(); i++) {
            api.postAndRead(LOGIN_PATH, new LoginRequestDTO(EMAIL, "wrong-password"), Void.class, 401);
        }

        api.postAndRead(LOGIN_PATH, new LoginRequestDTO(EMAIL, PASSWORD), Void.class, 429);
    }

    @Test
    void shouldRejectValidCodeWhenEmailCollectedTooManyWrongAttempts() {
        UserTestData.savedUserAll(userRepository, UUID.randomUUID(), EMAIL, "Max", "Applicant");
        EmailVerificationOtp burned = EmailVerificationOtpTestData.savedActiveOtp(otpRepository, EMAIL, "87654321", otpHmacSecret);
        burned.setAttempts(10);
        burned.setUsed(true);
        otpRepository.saveAndFlush(burned);
        EmailVerificationOtpTestData.savedActiveOtp(otpRepository, EMAIL, OTP_CODE, otpHmacSecret);

        api.postAndRead(OTP_COMPLETE_PATH, new OtpCompleteDTO(EMAIL, OTP_CODE, OtpPurpose.LOGIN, null), Void.class, 401);
    }

    @Nested
    class AppSession {

        @BeforeEach
        void saveUser() {
            user = userRepository.save(user);
        }

        private void makeEmployee() {
            ResearchGroup group = ResearchGroupTestData.saved(researchGroupRepository);
            UserResearchGroupRole role = new UserResearchGroupRole();
            role.setUser(user);
            role.setResearchGroup(group);
            role.setRole(UserRole.EMPLOYEE);
            roleRepository.save(role);
        }

        private Cookie[] login() {
            return api.postAndReturnResponse(LOGIN_PATH, new LoginRequestDTO(EMAIL, PASSWORD), 200).getCookies();
        }

        private void useSession(Cookie[] cookies) {
            api.with(request -> {
                request.setCookies(cookies);
                return request;
            });
        }

        @Test
        void shouldRejectEveryAppLoginWhenAccountHoldsStaffRole() {
            makeEmployee();
            EmailVerificationOtpTestData.savedActiveOtp(otpRepository, EMAIL, OTP_CODE, otpHmacSecret);

            api.postAndRead(LOGIN_PATH, new LoginRequestDTO(EMAIL, PASSWORD), Void.class, 401);
            api.postAndRead(OTP_COMPLETE_PATH, new OtpCompleteDTO(EMAIL, OTP_CODE, OtpPurpose.LOGIN, null), Void.class, 401);
        }

        @Test
        void shouldEndSessionWhenAccountReceivesStaffRole() {
            useSession(login());
            api.getAndRead(CURRENT_USER_PATH, null, Void.class, 200);

            makeEmployee();

            api.getAndRead(CURRENT_USER_PATH, null, Void.class, 401);
        }

        private Cookie[] setPassword(Cookie[] cookies) throws Exception {
            return mockMvc
                .perform(
                    put("/api/users/password")
                        .cookie(cookies)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"StrongPassword123!\"}")
                )
                .andExpect(status().isNoContent())
                .andReturn()
                .getResponse()
                .getCookies();
        }

        /**
         * Runs a request against the real passkey service, which the test context otherwise replaces by a mock.
         *
         * @param request the request to run
         */
        private void withRealKeycloakAuthentication(Runnable request) {
            Object mock = ReflectionTestUtils.getField(authenticationResource, "keycloakAuthenticationService");
            ReflectionTestUtils.setField(
                authenticationResource,
                "keycloakAuthenticationService",
                new KeycloakAuthenticationService("realm", "client", appIssuer, jwtService, keycloakUserService)
            );
            try {
                request.run();
            } finally {
                ReflectionTestUtils.setField(authenticationResource, "keycloakAuthenticationService", mock);
            }
        }

        private boolean refresh(Cookie[] cookies) {
            useSession(cookies);
            return api.postAndRead("/api/auth/refresh", null, AuthSessionInfoDTO.class, 200).authenticated();
        }

        @Test
        void shouldEndEverySessionWhenRefreshTokenIsUsedAgain() {
            Cookie[] first = login();
            useSession(first);
            Cookie[] successor = api.postAndReturnResponse("/api/auth/refresh", null, 200).getCookies();
            Map<?, ?> recentRotations = (Map<?, ?>) ReflectionTestUtils.getField(appTokenService, "inFlightRefreshes");
            recentRotations.clear();

            assertThat(refresh(first)).isFalse();
            assertThat(refresh(successor)).isFalse();
        }

        @ParameterizedTest
        @CsvSource({ "Origin, https://other.tum.de, 403", "Sec-Fetch-Site, same-site, 403", "Origin, http://localhost:4200, 204" })
        void shouldRejectChangeWhenCookieRequestComesFromOtherOrigin(String header, String value, int expectedStatus) {
            Cookie[] cookies = login();
            api.with(request -> {
                request.setCookies(cookies);
                request.addHeader(header, value);
                return request;
            });

            api.putAndRead("/api/users/name", new UpdateUserNameDTO("Ada", "Lovelace"), Void.class, expectedStatus);
        }

        @Test
        void shouldEndOtherSessionsWhenFirstPasswordIsSet() throws Exception {
            Cookie[] other = login();
            Cookie[] current = login();
            User withoutPassword = userRepository.findById(user.getUserId()).orElseThrow();
            withoutPassword.setPasswordHash(null);
            userRepository.save(withoutPassword);

            Cookie[] renewed = setPassword(current);

            assertThat(refresh(other)).isFalse();
            assertThat(refresh(renewed)).isTrue();
        }

        @Test
        void shouldNotHandOutTokenWhenSessionIsNoKeycloakSession() {
            useSession(login());
            withRealKeycloakAuthentication(() -> api.getAndRead(PASSKEYS_PATH + "/action-token", null, Void.class, 404));
        }

        @Test
        void shouldKeepCredentialWhenItIsNoPasskey() {
            CredentialRepresentation otp = new CredentialRepresentation();
            otp.setId("otp-1");
            otp.setType("otp");
            when(keycloakUserService.getCredentials(user.getUserId().toString())).thenReturn(List.of(otp));

            useSession(login());
            withRealKeycloakAuthentication(() -> api.deleteAndRead(PASSKEYS_PATH + "/otp-1", null, Void.class, 404));

            verify(keycloakUserService, never()).removeCredential(any(), any());
        }

        @Test
        void shouldKeepStoredEmailWhenSessionTokenCarriesEarlierOne() {
            useSession(login());
            User changed = userRepository.findById(user.getUserId()).orElseThrow();
            changed.setEmail("changed@example.org");
            userRepository.save(changed);

            api.getAndRead(CURRENT_USER_PATH, null, Void.class, 200);

            assertThat(userRepository.findById(user.getUserId()).orElseThrow().getEmail()).isEqualTo("changed@example.org");
        }
    }

    @Nested
    class OtpRegistration {

        private AuthSessionInfoDTO completeRegistration() {
            EmailVerificationOtpTestData.savedActiveOtp(otpRepository, EMAIL, OTP_CODE, otpHmacSecret);
            OtpCompleteDTO body = new OtpCompleteDTO(EMAIL, OTP_CODE, OtpPurpose.REGISTER, null);
            return api.postAndRead(OTP_COMPLETE_PATH, body, AuthSessionInfoDTO.class, 200);
        }

        @Test
        void shouldReportExistingAccountWhenEmailAlreadyRegistered() {
            UserTestData.savedUserAll(userRepository, UUID.randomUUID(), EMAIL, "Max", "Applicant");

            AuthSessionInfoDTO session = completeRegistration();

            assertThat(session.accountExisted()).as("account should be reported as existing").isTrue();
            assertThat(session.profileRequired()).as("existing account with a name needs no profile").isFalse();
        }

        @Test
        void shouldReportNewAccountWhenEmailNotRegistered() {
            AuthSessionInfoDTO session = completeRegistration();

            assertThat(session.accountExisted()).as("account should be reported as new").isFalse();
            assertThat(session.profileRequired()).as("new account without a name needs a profile").isTrue();
            assertThat(userRepository.findTopByEmailIgnoreCaseOrderByCreatedAtAsc(EMAIL)).isPresent();
        }
    }
}
