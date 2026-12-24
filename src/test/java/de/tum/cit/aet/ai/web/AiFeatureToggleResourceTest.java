package de.tum.cit.aet.ai.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.ai.dto.AiFeatureStatusDTO;
import de.tum.cit.aet.ai.service.AiFeatureToggleService;
import de.tum.cit.aet.core.domain.SystemSetting;
import de.tum.cit.aet.core.repository.SystemSettingRepository;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.MvcTestClient;
import de.tum.cit.aet.utility.security.JwtPostProcessors;
import java.net.ConnectException;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.client.RestClientResponseException;

class AiFeatureToggleResourceTest extends AbstractResourceTest {

    private static final String BASE_URL = "/api/ai/feature-toggle";

    @Autowired
    private MvcTestClient api;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private SystemSettingRepository systemSettingRepository;

    @Autowired
    private AiFeatureToggleService aiFeatureToggleService;

    private final UUID adminUserId = UUID.randomUUID();
    private final UUID regularUserId = UUID.randomUUID();

    @BeforeEach
    void setup() {
        databaseCleaner.clean();
        aiFeatureToggleService.setEnabled(true);
        aiFeatureToggleService.resetCircuitBreaker();
    }

    @AfterEach
    void closeCircuitBreaker() {
        aiFeatureToggleService.resetCircuitBreaker();
    }

    static Stream<Arguments> failures() {
        return Stream.of(
            Arguments.of(new IllegalStateException("Unreadable answer"), true),
            Arguments.of(new RestClientResponseException("Content filter", 400, "Bad Request", null, null, null), true),
            Arguments.of(new RuntimeException(new RestClientResponseException("Overloaded", 503, "Unavailable", null, null, null)), false),
            Arguments.of(new RuntimeException(new ConnectException("Refused")), false)
        );
    }

    @Nested
    class GetAiStatus {

        @Test
        void shouldReturnStatusWhenAuthenticated() {
            AiFeatureStatusDTO result = api
                .with(JwtPostProcessors.jwtUser(regularUserId, "ROLE_APPLICANT"))
                .getAndRead(BASE_URL + "/status", null, AiFeatureStatusDTO.class, 200);

            assertThat(result).isNotNull();
            assertThat(result.aiEnabled()).isTrue();
            assertThat(result.manuallyDisabled()).isFalse();
            assertThat(result.circuitBreakerOpen()).isFalse();
        }
    }

    @Nested
    class ToggleAi {

        @Test
        void shouldEnableAiWhenAdmin() {
            api
                .with(JwtPostProcessors.jwtUser(adminUserId, "ROLE_ADMIN"))
                .putAndRead(BASE_URL + "/toggle?enabled=false", null, AiFeatureStatusDTO.class, 200);

            AiFeatureStatusDTO result = api
                .with(JwtPostProcessors.jwtUser(adminUserId, "ROLE_ADMIN"))
                .putAndRead(BASE_URL + "/toggle?enabled=true", null, AiFeatureStatusDTO.class, 200);

            assertThat(result).isNotNull();
            assertThat(result.aiEnabled()).isTrue();
            assertThat(result.manuallyDisabled()).isFalse();
        }

        @Test
        void shouldPersistToggleStateToDatabase() {
            api
                .with(JwtPostProcessors.jwtUser(adminUserId, "ROLE_ADMIN"))
                .putAndRead(BASE_URL + "/toggle?enabled=false", null, AiFeatureStatusDTO.class, 200);

            Optional<SystemSetting> setting = systemSettingRepository.findById("ai.enabled");
            assertThat(setting).isPresent();
            assertThat(setting.get().getValue()).isEqualTo("false");
        }

        @Test
        void shouldReturn403WhenNonAdmin() {
            api
                .with(JwtPostProcessors.jwtUser(regularUserId, "ROLE_APPLICANT"))
                .putAndRead(BASE_URL + "/toggle?enabled=false", null, Void.class, 403);
        }
    }

    @Nested
    class ResetCircuitBreaker {

        @ParameterizedTest
        @MethodSource("de.tum.cit.aet.ai.web.AiFeatureToggleResourceTest#failures")
        void shouldOnlyDisableAiWhenProviderKeepsFailing(Exception failure, boolean aiEnabled) {
            for (int i = 0; i < 5; i++) {
                aiFeatureToggleService.recordFailure(failure);
            }

            AiFeatureStatusDTO status = api
                .with(JwtPostProcessors.jwtUser(regularUserId, "ROLE_APPLICANT"))
                .getAndRead(BASE_URL + "/status", null, AiFeatureStatusDTO.class, 200);

            assertThat(status.aiEnabled()).isEqualTo(aiEnabled);
        }

        @Test
        void shouldResetCircuitBreakerWhenAdmin() {
            AiFeatureStatusDTO result = api
                .with(JwtPostProcessors.jwtUser(adminUserId, "ROLE_ADMIN"))
                .postAndRead(BASE_URL + "/reset-circuit-breaker", null, AiFeatureStatusDTO.class, 200);

            assertThat(result).isNotNull();
            assertThat(result.circuitBreakerOpen()).isFalse();
        }
    }

    @Nested
    class StatusReflectsToggle {

        @Test
        void shouldReflectDisabledStateInStatus() {
            api
                .with(JwtPostProcessors.jwtUser(adminUserId, "ROLE_ADMIN"))
                .putAndRead(BASE_URL + "/toggle?enabled=false", null, AiFeatureStatusDTO.class, 200);

            AiFeatureStatusDTO status = api
                .with(JwtPostProcessors.jwtUser(regularUserId, "ROLE_APPLICANT"))
                .getAndRead(BASE_URL + "/status", null, AiFeatureStatusDTO.class, 200);

            assertThat(status.aiEnabled()).isFalse();
            assertThat(status.manuallyDisabled()).isTrue();
        }
    }
}
