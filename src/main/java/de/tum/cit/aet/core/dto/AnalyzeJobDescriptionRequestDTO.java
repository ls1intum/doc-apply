package de.tum.cit.aet.core.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record AnalyzeJobDescriptionRequestDTO(
    @NotNull UUID jobId,
    @Size(max = 255) String title,
    @Size(max = 50000) String jobDescriptionEN,
    @Size(max = 50000) String jobDescriptionDE
) {}
