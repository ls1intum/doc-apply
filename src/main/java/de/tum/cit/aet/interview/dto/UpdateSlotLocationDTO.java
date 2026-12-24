package de.tum.cit.aet.interview.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import de.tum.cit.aet.core.constants.ValidationPatterns;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * DTO for updating the location of an interview slot.
 *
 * @param location the new location string (e.g. room number or video link)
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record UpdateSlotLocationDTO(
    @NotBlank
    @Size(max = 255)
    @Pattern(regexp = ValidationPatterns.SINGLE_LINE, message = "must not contain control characters")
    String location
) {}
