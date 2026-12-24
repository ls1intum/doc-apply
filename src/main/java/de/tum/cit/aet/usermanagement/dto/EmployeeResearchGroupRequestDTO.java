package de.tum.cit.aet.usermanagement.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * DTO for employee research group access requests during onboarding.
 * Contains the professor name that the employee is working for.
 * This is a temporary solution until the employee role is added.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record EmployeeResearchGroupRequestDTO(@NotBlank(message = "Professor name is required") @Size(max = 255) String professorName) {}
