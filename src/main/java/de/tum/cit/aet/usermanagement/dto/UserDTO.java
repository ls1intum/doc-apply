package de.tum.cit.aet.usermanagement.dto;

import de.tum.cit.aet.usermanagement.constants.UserRole;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.User;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/**
 * DTO for {@link User}
 */
public record UserDTO(
    UUID userId,
    @Size(max = 320) String email,
    @Size(max = 512) String avatar,
    @Size(max = 255) String firstName,
    @Size(max = 255) String lastName,
    @Size(max = 255) String gender,
    @Size(max = 255) String nationality,
    LocalDate birthday,
    @Size(max = 255) String phoneNumber,
    @Size(max = 255) String website,
    @Size(max = 255) String linkedinUrl,
    @Size(max = 10) String selectedLanguage,
    ResearchGroupShortDTO researchGroupShortDTO
) {
    /**
     * @param user
     * @return The userDTO from the user
     */
    public static UserDTO getFromEntity(User user) {
        if (user == null) {
            return null;
        }
        ResearchGroup primaryGroup = user
            .getResearchGroupRoles()
            .stream()
            .filter(role -> role.getRole() == UserRole.PROFESSOR || role.getRole() == UserRole.EMPLOYEE)
            .map(role -> role.getResearchGroup())
            .filter(rg -> rg != null)
            .findFirst()
            .orElse(null);
        ResearchGroupShortDTO researchGroupShortDTO = primaryGroup != null ? new ResearchGroupShortDTO(primaryGroup) : null;
        return new UserDTO(
            user.getUserId(),
            user.getEmail(),
            user.getAvatar(),
            user.getFirstName(),
            user.getLastName(),
            user.getGender(),
            user.getNationality(),
            user.getBirthday(),
            user.getPhoneNumber(),
            user.getWebsite(),
            user.getLinkedinUrl(),
            user.getSelectedLanguage(),
            researchGroupShortDTO
        );
    }
}
