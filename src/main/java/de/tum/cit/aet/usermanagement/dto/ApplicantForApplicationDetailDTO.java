package de.tum.cit.aet.usermanagement.dto;

import de.tum.cit.aet.application.domain.Application;
import de.tum.cit.aet.core.exception.EntityNotFoundException;
import de.tum.cit.aet.usermanagement.domain.Applicant;
import jakarta.validation.constraints.NotNull;

public record ApplicantForApplicationDetailDTO(
    @NotNull UserForApplicationDetailDTO user,
    String street,
    String postalCode,
    String city,
    String country,
    String bachelorDegreeName,
    String bachelorGradeUpperLimit,
    String bachelorGradeLowerLimit,
    String bachelorGrade,
    String bachelorUniversity,
    String masterDegreeName,
    String masterGradeUpperLimit,
    String masterGradeLowerLimit,
    String masterGrade,
    String masterUniversity
) {
    /**
     *
     * @param applicant
     * @return the ApplicantDTO
     */
    public static ApplicantForApplicationDetailDTO getFromEntity(Applicant applicant) {
        if (applicant == null) {
            throw new EntityNotFoundException("Applicant Entity should not be null");
        }
        return new ApplicantForApplicationDetailDTO(
            UserForApplicationDetailDTO.getFromEntity(applicant.getUser()),
            applicant.getStreet(),
            applicant.getPostalCode(),
            applicant.getCity(),
            applicant.getCountry(),
            applicant.getBachelorDegreeName(),
            applicant.getBachelorGradeUpperLimit(),
            applicant.getBachelorGradeLowerLimit(),
            applicant.getBachelorGrade(),
            applicant.getBachelorUniversity(),
            applicant.getMasterDegreeName(),
            applicant.getMasterGradeUpperLimit(),
            applicant.getMasterGradeLowerLimit(),
            applicant.getMasterGrade(),
            applicant.getMasterUniversity()
        );
    }

    /**
     * Creates an ApplicantForApplicationDetailDTO from the snapshot fields stored in an Application entity.
     * This ensures the DTO reflects the applicant's data at the time of application creation,
     * not their current profile data. The avatar is not snapshotted, so it comes from the current user.
     *
     * @param application the application containing snapshot data
     * @return the ApplicantForApplicationDetailDTO built from snapshot fields
     */
    public static ApplicantForApplicationDetailDTO getFromApplicationSnapshot(Application application) {
        if (application == null) {
            throw new EntityNotFoundException("Application Entity should not be null");
        }

        UserForApplicationDetailDTO userDTO = new UserForApplicationDetailDTO(
            application.getApplicant().getUserId(),
            application.getApplicantEmail(),
            application.getApplicant().getUser().getAvatar(),
            String.format("%s %s", application.getApplicantFirstName(), application.getApplicantLastName()),
            application.getApplicantGender(),
            application.getApplicantNationality(),
            application.getApplicantBirthday(),
            application.getApplicantPhoneNumber(),
            application.getApplicantWebsite(),
            application.getApplicantLinkedinUrl()
        );

        return new ApplicantForApplicationDetailDTO(
            userDTO,
            application.getApplicantStreet(),
            application.getApplicantPostalCode(),
            application.getApplicantCity(),
            application.getApplicantCountry(),
            application.getApplicantBachelorDegreeName(),
            application.getApplicantBachelorGradeUpperLimit(),
            application.getApplicantBachelorGradeLowerLimit(),
            application.getApplicantBachelorGrade(),
            application.getApplicantBachelorUniversity(),
            application.getApplicantMasterDegreeName(),
            application.getApplicantMasterGradeUpperLimit(),
            application.getApplicantMasterGradeLowerLimit(),
            application.getApplicantMasterGrade(),
            application.getApplicantMasterUniversity()
        );
    }
}
