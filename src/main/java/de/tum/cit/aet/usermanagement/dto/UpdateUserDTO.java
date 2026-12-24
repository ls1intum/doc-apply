package de.tum.cit.aet.usermanagement.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import de.tum.cit.aet.usermanagement.constants.UserRole;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Request body for admin user edits. All fields optional. email, password and userId are not
 * updatable from this DTO, and neither is universityId: it marks an account as a TUM member, which
 * is decided by Keycloak rather than by an admin editing a form.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record UpdateUserDTO(
    @Size(max = 255) String firstName,
    @Size(max = 255) String lastName,
    @Size(max = 255) String phoneNumber,
    @Size(max = 255) String gender,
    @Size(max = 255) String nationality,
    LocalDate birthday,
    @Size(max = 255) String website,
    @Size(max = 255) String linkedinUrl,
    @Size(max = 10) String selectedLanguage,
    Boolean aiFeaturesEnabled,
    @Size(max = 512) String avatar,
    UserRole primaryRole,
    UUID researchGroupId
) {}
