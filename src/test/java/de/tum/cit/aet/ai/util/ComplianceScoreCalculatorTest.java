package de.tum.cit.aet.ai.util;

import static org.assertj.core.api.Assertions.assertThat;

import de.tum.cit.aet.ai.constants.ComplianceCategory;
import de.tum.cit.aet.ai.util.ComplianceScoreCalculator.ComplianceScoreIssue;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ComplianceScoreCalculatorTest {

    /**
     * Counting the finding once gives legal = 100 * 0.85 = 85 and overall = sqrt(100 * 85) = 92.
     */
    @Test
    void shouldCountMappedLanguageCopiesOnlyOnce() {
        ComplianceScoreIssue english = new ComplianceScoreIssue("finding-1", ComplianceCategory.TRANSPARENCY);
        ComplianceScoreIssue german = new ComplianceScoreIssue("finding-1", ComplianceCategory.TRANSPARENCY);

        int score = ComplianceScoreCalculator.calculateCombinedAiScore(100, List.of(english, german));

        assertThat(score).isEqualTo(92);
    }

    @Nested
    class CalculateLegalScoreTests {

        @ParameterizedTest(name = "{0} should result in legal score {2}")
        @MethodSource("provideScoreTestCases")
        void shouldCalculateLegalScoreCorrectly(String scenario, List<ComplianceCategory> categories, int expectedScore) {
            int score = ComplianceScoreCalculator.calculateLegalScore(categories);

            assertThat(score).isEqualTo(expectedScore);
        }

        private static Stream<Arguments> provideScoreTestCases() {
            return Stream.of(
                Arguments.of("Empty issues", List.of(), 100),
                Arguments.of("Critical AGG issue", List.of(ComplianceCategory.CRITICAL_AGG), 50),
                Arguments.of("DSGVO issue", List.of(ComplianceCategory.DSGVO_MINIMIZATION), 70),
                Arguments.of(
                    "Mixed issues",
                    List.of(ComplianceCategory.CRITICAL_AGG, ComplianceCategory.DSGVO_MINIMIZATION, ComplianceCategory.TRANSPARENCY),
                    30
                ),
                Arguments.of("Transparency penalties", List.of(ComplianceCategory.TRANSPARENCY, ComplianceCategory.TRANSPARENCY), 72),
                Arguments.of("Public sector penalty", List.of(ComplianceCategory.PUBLIC_SECTOR), 85)
            );
        }
    }
}
