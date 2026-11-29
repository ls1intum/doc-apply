package de.tum.cit.aet.usermanagement.dto;

import static org.assertj.core.api.Assertions.assertThat;

import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ResearchGroupSummaryDTOTest {

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = {
            "<p>Safe content</p><script>alert(1)</script> | Safe content | <script",
            "<p class=\"malicious ql-align-right\">Text</p> | ql-align-right | malicious",
        }
    )
    void shouldSanitizeDescriptionWhenMappingFromEntity(String storedDescription, String expectedFragment, String forbiddenFragment) {
        ResearchGroup group = new ResearchGroup();
        group.setResearchGroupId(UUID.randomUUID());
        group.setName("Test Group");
        group.setDescription(storedDescription);

        ResearchGroupSummaryDTO dto = ResearchGroupSummaryDTO.getFromEntity(group);

        assertThat(dto.description()).contains(expectedFragment).doesNotContain(forbiddenFragment);
    }
}
