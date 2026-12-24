package de.tum.cit.aet.core.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.mock.env.MockEnvironment;

class ProductionSecretsGuardTest {

    private static final String DEFAULT_OTP_SECRET = "3vWK1lE1FnrjAovOmWwn8O9xqq5WTtNOY/NUdSAKmoQ=";
    private static final String DEFAULT_KEYCLOAK_ADMIN_CLIENT_SECRET = "docapply-admin-api-secret";

    private static final String GOOD_OTP_SECRET = "a-unique-production-otp-secret";
    private static final String GOOD_RP_ID = "docapply.aet.cit.tum.de";
    private static final String GOOD_KEYCLOAK_CLIENT_SECRET = "a-unique-admin-secret";

    private static Environment environment(boolean prod) {
        Environment environment = mock(Environment.class);
        when(environment.acceptsProfiles(any(Profiles.class))).thenReturn(prod);
        return environment;
    }

    private static ProductionSecretsGuard guard(Environment environment, String otp, String rpId, String kcSecret) {
        return new ProductionSecretsGuard(environment, otp, rpId, kcSecret, true, false);
    }

    @Nested
    class OutsideProduction {

        @Test
        void shouldNotThrowWhenProfileIsNotProdEvenWithBuiltInDefaults() {
            assertThatCode(() ->
                guard(environment(false), DEFAULT_OTP_SECRET, "localhost", DEFAULT_KEYCLOAK_ADMIN_CLIENT_SECRET)
            ).doesNotThrowAnyException();
        }
    }

    @Nested
    class WithSocialLogin {

        @Test
        void shouldThrowWhenOnlySocialLoginIsActiveAndOtpSecretIsBuiltIn() {
            MockEnvironment environment = new MockEnvironment();
            environment.setActiveProfiles("dev", "social-login");

            assertThatThrownBy(() -> guard(environment, DEFAULT_OTP_SECRET, "localhost", DEFAULT_KEYCLOAK_ADMIN_CLIENT_SECRET))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("OTP_HMAC_SECRET")
                .hasMessageNotContaining("APP_WEBAUTHN_RP_ID");
        }
    }

    @Nested
    class InProduction {

        @Test
        void shouldNotThrowWhenAllSecretsAreOverridden() {
            assertThatCode(() ->
                guard(environment(true), GOOD_OTP_SECRET, GOOD_RP_ID, GOOD_KEYCLOAK_CLIENT_SECRET)
            ).doesNotThrowAnyException();
        }

        @ParameterizedTest
        @CsvSource({ "false, false", "true, true" })
        void shouldThrowWhenEmailsAreNotSentOrAreLogged(boolean emailEnabled, boolean emailBodyLogged) {
            assertThatThrownBy(() ->
                new ProductionSecretsGuard(
                    environment(true),
                    GOOD_OTP_SECRET,
                    GOOD_RP_ID,
                    GOOD_KEYCLOAK_CLIENT_SECRET,
                    emailEnabled,
                    emailBodyLogged
                )
            )
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("aet.email");
        }

        @ParameterizedTest(name = "should name {3}")
        @CsvSource(
            {
                "3vWK1lE1FnrjAovOmWwn8O9xqq5WTtNOY/NUdSAKmoQ=, docapply.aet.cit.tum.de, a-unique-admin-secret,     OTP_HMAC_SECRET",
                "a-unique-production-otp-secret,               localhost,               a-unique-admin-secret,     APP_WEBAUTHN_RP_ID",
                "a-unique-production-otp-secret,               docapply.aet.cit.tum.de, docapply-admin-api-secret, KEYCLOAK_ADMIN_TUM_CLIENT_SECRET",
            }
        )
        void shouldThrowWhenASecretKeepsItsBuiltInDefault(String otp, String rpId, String kcSecret, String expectedVariable) {
            assertThatThrownBy(() -> guard(environment(true), otp, rpId, kcSecret))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(expectedVariable);
        }
    }
}
