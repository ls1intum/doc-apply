package de.tum.cit.aet.usermanagement.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.core.constants.RateLimit;
import de.tum.cit.aet.notification.service.AsyncEmailSender;
import de.tum.cit.aet.notification.service.EmailService;
import de.tum.cit.aet.notification.service.mail.Email;
import de.tum.cit.aet.usermanagement.domain.EmailVerificationOtp;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.repository.EmailVerificationOtpRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.usermanagement.service.EmailVerificationService;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.MvcTestClient;
import de.tum.cit.aet.utility.security.JwtPostProcessors;
import de.tum.cit.aet.utility.testdata.UserTestData;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Integration tests for the {@link de.tum.cit.aet.usermanagement.web.EmailVerificationResource}. The send-code flow
 * asserts the resend cooldown through the persisted OTP rows, since the code itself is only delivered by email. The
 * registration confirmation flow verifies the queued {@link Email} through a mocked {@link AsyncEmailSender}, since it
 * has no database side effect.
 */
@ExtendWith(OutputCaptureExtension.class)
public class EmailVerificationResourceTest extends AbstractResourceTest {

    private static final String SEND_CODE_PATH = "/api/auth/send-code";
    private static final String SEND_REGISTRATION_PATH = "/api/auth/send-registration-email";
    private static final String EMAIL = "applicant@example.org";
    private static final int ACCEPTED = 202;
    private static final int UNAUTHORIZED = 401;

    @Autowired
    MvcTestClient api;

    @Autowired
    EmailVerificationOtpRepository otpRepository;

    @Autowired
    EmailVerificationService emailVerificationService;

    @Autowired
    UserRepository userRepository;

    @Autowired
    DatabaseCleaner databaseCleaner;

    @Autowired
    EmailService emailService;

    private AsyncEmailSender asyncEmailSenderMock;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
        asyncEmailSenderMock = Mockito.mock(AsyncEmailSender.class);
        ReflectionTestUtils.setField(emailVerificationService, "asyncEmailSender", asyncEmailSenderMock);
        api.withoutPostProcessors();
    }

    @Nested
    class SendCode {

        private void sendCode(String email, boolean registration) {
            api.postAndRead(SEND_CODE_PATH, new EmailVerificationResource.SendCodeRequest(email, registration), Void.class, ACCEPTED);
        }

        @Test
        void shouldNotPersistNewCodeWhenWithinResendCooldown() {
            sendCode(EMAIL, true);
            sendCode(EMAIL, true);

            assertThat(otpRepository.count()).isEqualTo(1);
        }

        @Test
        void shouldPersistNewCodeWhenCooldownElapsed() {
            sendCode(EMAIL, true);
            EmailVerificationOtp otp = otpRepository.findAll().getFirst();
            otp.setCreatedAt(Instant.now().minusSeconds(120));
            otpRepository.saveAndFlush(otp);

            sendCode(EMAIL, true);

            assertThat(otpRepository.count()).isEqualTo(2);
        }

        @ParameterizedTest
        @CsvSource({ "30, 6", "600, 10" })
        void shouldNotPersistNewCodeWhenWrongAttemptsBlockTheEmail(long ageInSeconds, int attempts) {
            sendCode(EMAIL, true);
            EmailVerificationOtp otp = otpRepository.findAll().getFirst();
            otp.setCreatedAt(Instant.now().minusSeconds(ageInSeconds));
            otp.setAttempts(attempts);
            otp.setUsed(true);
            otpRepository.saveAndFlush(otp);

            sendCode(EMAIL, true);

            assertThat(otpRepository.count()).isEqualTo(1);
        }

        @Test
        void shouldRejectRequestWhenClientExceedsLimit() {
            for (int i = 0; i < RateLimit.SEND_CODE_PER_CLIENT.getMaxRequests(); i++) {
                sendCode("nobody@example.org", false);
            }

            api.postAndRead(SEND_CODE_PATH, new EmailVerificationResource.SendCodeRequest(EMAIL, true), Void.class, 429);

            assertThat(otpRepository.count()).isZero();
        }

        @Test
        void shouldKeepTheEmailOutOfTheLogWhenSendingIsDisabled(CapturedOutput output) {
            ReflectionTestUtils.setField(emailVerificationService, "asyncEmailSender", new AsyncEmailSender(emailService));
            ReflectionTestUtils.setField(emailService, "emailEnabled", false);

            try {
                sendCode(EMAIL, true);
            } finally {
                ReflectionTestUtils.setField(emailService, "emailEnabled", true);
            }

            assertThat(output).contains("Email sending is disabled").doesNotContain(EMAIL).doesNotContain("Simulated Email");
        }

        @Test
        void shouldNotPersistCodeWhenLoginEmailIsUnknown() {
            sendCode("nobody@example.org", false);

            assertThat(otpRepository.count()).isZero();
        }
    }

    @Nested
    class SendRegistrationEmail {

        @Test
        void shouldQueueConfirmationEmailOnlyForCurrentUserWhenBodyNamesAnotherAddress() {
            User user = UserTestData.savedUserAll(userRepository, UUID.randomUUID(), EMAIL, "Max", "Applicant");

            api
                .with(JwtPostProcessors.jwtUser(user.getUserId(), "ROLE_APPLICANT"))
                .postAndRead(SEND_REGISTRATION_PATH, Map.of("email", "someone.else@example.org"), Void.class, ACCEPTED);

            ArgumentCaptor<Email> emailCaptor = ArgumentCaptor.forClass(Email.class);
            verify(asyncEmailSenderMock, times(1)).sendAsync(emailCaptor.capture());
            Email actual = emailCaptor.getValue();
            assertThat(actual.getRecipients()).isEqualTo(EMAIL);
            assertThat(actual.getCustomSubject()).isEqualTo("Welcome to DocApply!");
            assertThat(actual.getCustomBody()).contains("Welcome to DocApply");
            assertThat(actual.isSendAlways()).isTrue();
        }

        @Test
        void shouldRejectAndNotQueueEmailWhenRequestIsUnauthenticated() {
            api.postAndRead(SEND_REGISTRATION_PATH, null, Void.class, UNAUTHORIZED);

            verify(asyncEmailSenderMock, never()).sendAsync(any());
        }
    }
}
