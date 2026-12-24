package de.tum.cit.aet.usermanagement.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import de.tum.cit.aet.usermanagement.constants.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Request body for admin user creation. Every user created here is internally managed, so no
 * universityId is accepted: that marks an account as a TUM member, and TUM identities come from
 * Keycloak through the import endpoint rather than from a local form.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record CreateUserDTO(
    @NotBlank @Size(max = 255) String firstName,
    @NotBlank @Size(max = 255) String lastName,
    @NotBlank @Email @Size(max = 320) String email,
    @NotBlank @Size(min = 8, max = 128) String password,
    @Size(max = 255) String phoneNumber,
    @Size(max = 255) String gender,
    @Size(max = 255) String nationality,
    LocalDate birthday,
    @Size(max = 255) String website,
    @Size(max = 255) String linkedinUrl,
    @Size(max = 10) String selectedLanguage,
    UserRole primaryRole,
    UUID researchGroupId
) {}
