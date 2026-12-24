package de.tum.cit.aet.usermanagement.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request DTO for a login attempt using email and password.
 *
 * @param email    the email address of the user, must be a valid format and not blank
 * @param password the password of the user, must not be blank
 */
public record LoginRequestDTO(
    @Email(message = "Invalid email format") @NotBlank(message = "Email is required") @Size(max = 320) String email,
    @NotBlank(message = "Password is required") @Size(max = 1000) String password
) {}
