package de.tum.cit.aet.application.domain.dto;

import de.tum.cit.aet.usermanagement.dto.ApplicantDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/**
 * The changes an applicant saves on a draft application. The applicant only decides whether to submit it, the state
 * that follows is up to the server.
 */
public record UpdateApplicationDTO(
    @NotNull UUID applicationId,
    @NotNull @Valid ApplicantDTO applicant,
    LocalDate desiredDate,
    @NotNull Boolean submit,
    @Size(max = 50000) String projects,
    @Size(max = 50000) String specialSkills,
    @Size(max = 50000) String motivation,
    Boolean referenceLettersConfidential
) {}
