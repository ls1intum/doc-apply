package de.tum.cit.aet.job.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import de.tum.cit.aet.ai.domain.ComplianceIssue;
import de.tum.cit.aet.ai.dto.ComplianceIssueDTO;
import de.tum.cit.aet.core.domain.BiasedIssue;
import de.tum.cit.aet.core.dto.BiasedIssueDTO;
import de.tum.cit.aet.core.exception.EntityNotFoundException;
import de.tum.cit.aet.core.util.HtmlSanitizer;
import de.tum.cit.aet.job.constants.*;
import de.tum.cit.aet.job.domain.Job;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The job data edited in the job creation form. The banner image is optional, suitableForDisabled marks a
 * position suitable for persons with severe disabilities, and startDateByArrangement means the start date is
 * agreed upon individually. A draft may still lack its subject area and location, publishing requires both.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record JobFormDTO(
    UUID jobId,
    @NotNull @Size(max = 255) @Pattern(regexp = "[^<>]*") String title,
    @Size(max = 255) String researchArea,
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED) SubjectArea subjectArea,
    @NotNull UUID supervisingProfessor,
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Campus location,
    LocalDate startDate,
    LocalDate endDate,
    Integer workload,
    Integer contractDuration,
    FundingType fundingType,
    TvlGrade tvlGrade,
    Integer referenceLettersRequired,
    RecommendationType recommendationType,
    @Size(max = 50000) String jobDescriptionEN,
    @Size(max = 50000) String jobDescriptionDE,
    @NotNull JobState state,
    UUID imageId,
    Boolean suitableForDisabled,
    Boolean startDateByArrangement,
    Integer aiScore,
    List<ComplianceIssueDTO> complianceIssues,
    List<BiasedIssueDTO> biasedIssues
) {
    /**
     * Converts a Job entity to a form DTO.
     * Job description fields are sanitized on read as defense-in-depth
     * before sending to the client.
     *
     * @param job the job entity to convert
     * @return a JobFormDTO containing the data from the job entity
     */
    public static JobFormDTO getFromEntity(Job job) {
        if (job == null) {
            throw new EntityNotFoundException("Cannot convert non-existent Job entity to JobFormDTO");
        }
        return getFromEntity(job, job.getComplianceIssues(), job.getBiasedIssues());
    }

    /**
     * Converts a Job entity to a DTO using explicitly loaded analysis collections.
     * This allows callers to fetch compliance and biased issues separately and
     * avoid joining multiple list-based element collections in one query.
     *
     * @param job the job entity to convert
     * @param complianceIssues the compliance issues to include in the DTO
     * @param biasedIssues the biased issues to include in the DTO
     * @return a JobFormDTO containing the data from the job entity and analysis collections
     */
    public static JobFormDTO getFromEntity(Job job, List<ComplianceIssue> complianceIssues, Set<BiasedIssue> biasedIssues) {
        if (job == null) {
            throw new EntityNotFoundException("Cannot convert non-existent Job entity to JobFormDTO");
        }

        return new JobFormDTO(
            job.getJobId(),
            job.getTitle(),
            job.getResearchArea(),
            job.getSubjectArea(),
            job.getSupervisingProfessor().getUserId(),
            job.getLocation(),
            job.getStartDate(),
            job.getEndDate(),
            job.getWorkload(),
            job.getContractDuration(),
            job.getFundingType(),
            job.getTvlGrade(),
            job.getReferenceLettersRequired(),
            job.getRecommendationType(),
            HtmlSanitizer.sanitize(job.getJobDescriptionEN()),
            HtmlSanitizer.sanitize(job.getJobDescriptionDE()),
            job.getState(),
            job.getImage() != null ? job.getImage().getImageId() : null,
            job.getSuitableForDisabled(),
            job.getStartDateByArrangement(),
            job.getAiScore(),
            complianceIssues.stream().map(ComplianceIssueDTO::from).toList(),
            biasedIssues.stream().map(BiasedIssueDTO::from).toList()
        );
    }
}
