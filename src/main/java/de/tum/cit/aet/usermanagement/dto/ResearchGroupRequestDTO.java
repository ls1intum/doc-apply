package de.tum.cit.aet.usermanagement.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * DTO for professor research group creation requests during onboarding.
 * Contains all fields that a professor can fill in the onboarding form.
 * The personal details, research group head and name, and department are required; the abbreviation,
 * contact email, website, description and address are optional.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ResearchGroupRequestDTO(
    @Size(max = 255) String title,
    @Size(max = 255) String firstName,
    @Size(max = 255) String lastName,
    @NotBlank @Size(max = 7) String universityId,

    @NotBlank @Size(max = 255) String researchGroupHead,
    @NotBlank @Size(max = 255) String researchGroupName,

    @NotNull UUID departmentId,

    @Size(max = 255) String abbreviation,
    @Size(max = 255) String contactEmail,
    @Size(max = 255) String website,
    @Size(max = 10000) String description,

    @Size(max = 255) String street,
    @Size(max = 10) String postalCode,
    @Size(max = 255) String city
) {}
