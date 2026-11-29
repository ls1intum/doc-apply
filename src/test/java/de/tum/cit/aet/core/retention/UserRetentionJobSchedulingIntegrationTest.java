package de.tum.cit.aet.core.retention;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.scheduling.annotation.Scheduled;

class UserRetentionJobSchedulingIntegrationTest {

    @ParameterizedTest(name = "{0} runs on {1}")
    @CsvSource(
        delimiter = '|',
        value = { "deleteUserData | ${user.retention.cron:0 17 3 * * *}", "warnUserOfDataDeletion | ${user.retention.cron:0 0 3 * * *}" }
    )
    void shouldScheduleRetentionJobInUtc(String methodName, String expectedCron) throws NoSuchMethodException {
        Method method = UserRetentionJob.class.getMethod(methodName);
        Scheduled scheduled = method.getAnnotation(Scheduled.class);
        assertThat(scheduled).isNotNull();
        assertThat(scheduled.cron()).isEqualTo(expectedCron);
        assertThat(scheduled.zone()).isEqualTo("UTC");
    }
}
