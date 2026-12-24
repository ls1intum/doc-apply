package de.tum.cit.aet.usermanagement.dto;

import de.tum.cit.aet.application.domain.Application;
import de.tum.cit.aet.usermanagement.domain.Applicant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The applicant data shown and edited in the applicant profile and copied onto each application.
 */
public record ApplicantDTO(
    @NotNull @Valid UserDTO user,
    @Size(max = 255) String street,
    @Size(max = 10) String postalCode,
    @Size(max = 255) String city,
    @Size(max = 255) String country,
    @Size(max = 255) String bachelorDegreeName,
    @Pattern(regexp = ApplicantDTO.GRADE) String bachelorGradeUpperLimit,
    @Pattern(regexp = ApplicantDTO.GRADE) String bachelorGradeLowerLimit,
    @Pattern(regexp = ApplicantDTO.GRADE) String bachelorGrade,
    @Size(max = 255) String bachelorUniversity,
    @Size(max = 255) String masterDegreeName,
    @Pattern(regexp = ApplicantDTO.GRADE) String masterGradeUpperLimit,
    @Pattern(regexp = ApplicantDTO.GRADE) String masterGradeLowerLimit,
    @Pattern(regexp = ApplicantDTO.GRADE) String masterGrade,
    @Size(max = 255) String masterUniversity,
    boolean noBachelorDegree,
    boolean noMasterDegree,
    @Size(max = 1000) String degreeStatusExplanation
) {
    /** At most ten letters, digits and signs of a grade, such as {@code 1.3}, {@code A+}, {@code 85%} or {@code 7/10}. */
    private static final String GRADE = "[\\p{L}\\p{N} .,%+*/-]{0,10}";

    /** The longest explanation of the degree status an applicant can give, in characters. */
    public static final int MAX_DEGREE_STATUS_EXPLANATION_LENGTH = 1000;

    /**
     * Creates an ApplicantDTO from the applicant profile.
     *
     * @param applicant the applicant whose profile is returned
     * @return the ApplicantDTO, or null when there is no applicant
     */
    public static ApplicantDTO getFromEntity(Applicant applicant) {
        if (applicant == null) {
            return null;
        }
        return new ApplicantDTO(
            UserDTO.getFromEntity(applicant.getUser()),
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
            applicant.getMasterUniversity(),
            applicant.isNoBachelorDegree(),
            applicant.isNoMasterDegree(),
            applicant.getDegreeStatusExplanation()
        );
    }

    /**
     * Creates an ApplicantDTO from the snapshot fields stored in an Application entity.
     * This ensures the DTO reflects the applicant's data at the time of application creation,
     * not their current profile data. The avatar and language are not snapshotted, so they come from the
     * current user, and the research group is left empty because it is irrelevant for the application view.
     *
     * @param application the application containing snapshot data
     * @return the ApplicantDTO built from snapshot fields
     */
    public static ApplicantDTO getFromApplicationSnapshot(Application application) {
        if (application == null) {
            return null;
        }

        UserDTO userDTO = new UserDTO(
            application.getApplicant().getUserId(),
            application.getApplicantEmail(),
            application.getApplicant().getUser().getAvatar(),
            application.getApplicantFirstName(),
            application.getApplicantLastName(),
            application.getApplicantGender(),
            application.getApplicantNationality(),
            application.getApplicantBirthday(),
            application.getApplicantPhoneNumber(),
            application.getApplicantWebsite(),
            application.getApplicantLinkedinUrl(),
            application.getApplicant().getUser().getSelectedLanguage(),
            null
        );

        return new ApplicantDTO(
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
            application.getApplicantMasterUniversity(),
            application.isApplicantNoBachelorDegree(),
            application.isApplicantNoMasterDegree(),
            application.getApplicantDegreeStatusExplanation()
        );
    }
}
