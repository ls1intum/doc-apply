package de.tum.cit.aet.usermanagement.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.core.constants.RateLimit;
import de.tum.cit.aet.usermanagement.constants.OtpPurpose;
import de.tum.cit.aet.usermanagement.constants.UserRole;
import de.tum.cit.aet.usermanagement.domain.EmailVerificationOtp;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.domain.UserResearchGroupRole;
import de.tum.cit.aet.usermanagement.dto.auth.AuthSessionInfoDTO;
import de.tum.cit.aet.usermanagement.dto.auth.LoginRequestDTO;
import de.tum.cit.aet.usermanagement.dto.auth.OtpCompleteDTO;
import de.tum.cit.aet.usermanagement.repository.EmailVerificationOtpRepository;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.usermanagement.repository.UserResearchGroupRoleRepository;
import de.tum.cit.aet.usermanagement.service.UserService;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.MvcTestClient;
import de.tum.cit.aet.utility.testdata.EmailVerificationOtpTestData;
import de.tum.cit.aet.utility.testdata.ResearchGroupTestData;
import de.tum.cit.aet.utility.testdata.UserTestData;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;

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
    void shouldIssueSessionCookiesWhenCredentialsAreValid() {
        doReturn(Optional.of(user)).when(userService).findByEmail(EMAIL);

        MockHttpServletResponse response = api.postAndReturnResponse(LOGIN_PATH, new LoginRequestDTO(EMAIL, PASSWORD), 200);

        List<String> setCookies = response.getHeaders("Set-Cookie");
        assertThat(setCookies).anyMatch(header -> header.startsWith("access_token="));
        assertThat(setCookies).anyMatch(header -> header.startsWith("refresh_token="));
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
