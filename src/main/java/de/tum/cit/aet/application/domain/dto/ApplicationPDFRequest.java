package de.tum.cit.aet.application.domain.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApplicationPDFRequest(
    @NotNull ApplicationDetailDTO application,
    @NotNull @Size(max = 200) Map<@Size(max = 100) String, @Size(max = 1000) String> labels
) {}
