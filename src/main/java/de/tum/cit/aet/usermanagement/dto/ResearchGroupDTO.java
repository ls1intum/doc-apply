package de.tum.cit.aet.usermanagement.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import de.tum.cit.aet.core.exception.EntityNotFoundException;
import de.tum.cit.aet.core.util.HtmlSanitizer;
import de.tum.cit.aet.usermanagement.constants.ResearchGroupState;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * DTO for {@link ResearchGroup}
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ResearchGroupDTO(
    @NotBlank @Size(max = 255) String name,
    @Size(max = 255) String abbreviation,
    @NotBlank @Size(max = 255) String head,
    @Email @Size(max = 255) String email,
    @Size(max = 255) String website,
    @Size(max = 10000) String description,
    @Size(max = 255) String street,
    @Size(max = 10) String postalCode,
    @Size(max = 255) String city,
    UUID departmentId,
    ResearchGroupState state
) {
    /**
     * @param researchGroup the ResearchGroup entity
     * @return the ResearchGroupDTO from the entity
     * @throws EntityNotFoundException if the ResearchGroup entity is null
     */
    public static ResearchGroupDTO getFromEntity(ResearchGroup researchGroup) {
        if (researchGroup == null) {
            throw new EntityNotFoundException("ResearchGroup entity should not be null");
        }

        return new ResearchGroupDTO(
            researchGroup.getName(),
            researchGroup.getAbbreviation(),
            researchGroup.getHead(),
            researchGroup.getEmail(),
            researchGroup.getWebsite(),
            HtmlSanitizer.sanitize(researchGroup.getDescription()),
            researchGroup.getStreet(),
            researchGroup.getPostalCode(),
            researchGroup.getCity(),
            researchGroup.getDepartment() != null ? researchGroup.getDepartment().getDepartmentId() : null,
            researchGroup.getState()
        );
    }
}
