package de.tum.cit.aet.usermanagement.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * DTO for professor research group creation requests during onboarding.
 * Contains all fields that a professor can fill in the onboarding form.
 * The personal details, research group head and name, and department are required; the abbreviation,
 * contact email, website, description and address are optional.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ResearchGroupRequestDTO(
    String title,
    String firstName,
    String lastName,
    String universityId,

    String researchGroupHead,
    String researchGroupName,

    @NotNull UUID departmentId,

    String abbreviation,
    String contactEmail,
    String website,
    String description,

    String street,
    String postalCode,
    String city
) {}
