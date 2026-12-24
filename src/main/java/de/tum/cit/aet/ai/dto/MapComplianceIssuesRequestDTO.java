package de.tum.cit.aet.ai.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import de.tum.cit.aet.core.constants.ValidationPatterns;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MapComplianceIssuesRequestDTO(
    @NotNull @Pattern(regexp = ValidationPatterns.LANGUAGE) String toLang,
    @NotNull UUID jobId,
    @NotBlank @Size(max = 50000) String text,
    @NotBlank @Size(max = 50000) String translatedText,
    @NotNull @Size(max = 100) List<@NotNull @Valid ComplianceIssueDTO> complianceIssues
) {}
