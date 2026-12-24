package de.tum.cit.aet.job.service;

import de.tum.cit.aet.ai.domain.ComplianceIssue;
import de.tum.cit.aet.ai.dto.ComplianceIssueDTO;
import de.tum.cit.aet.ai.dto.JobAnalysisDTO;
import de.tum.cit.aet.ai.util.ComplianceScoreCalculator;
import de.tum.cit.aet.ai.util.ComplianceScoreCalculator.ComplianceScoreIssue;
import de.tum.cit.aet.application.domain.Application;
import de.tum.cit.aet.application.repository.ApplicationRepository;
import de.tum.cit.aet.core.constants.Language;
import de.tum.cit.aet.core.domain.BiasedIssue;
import de.tum.cit.aet.core.dto.AnalyzeJobDescriptionRequestDTO;
import de.tum.cit.aet.core.dto.BiasedIssueDTO;
import de.tum.cit.aet.core.dto.PageDTO;
import de.tum.cit.aet.core.dto.SortDTO;
import de.tum.cit.aet.core.exception.AccessDeniedException;
import de.tum.cit.aet.core.exception.EntityNotFoundException;
import de.tum.cit.aet.core.exception.InvalidParameterException;
import de.tum.cit.aet.core.exception.OperationNotAllowedException;
import de.tum.cit.aet.core.service.CurrentUserService;
import de.tum.cit.aet.core.service.GenderBiasAnalysisService;
import de.tum.cit.aet.core.service.GenderBiasAnalysisService.JobGenderBiasAnalysis;
import de.tum.cit.aet.core.util.HtmlSanitizer;
import de.tum.cit.aet.core.util.PageUtil;
import de.tum.cit.aet.core.util.StringUtil;
import de.tum.cit.aet.evaluation.constants.RejectReason;
import de.tum.cit.aet.interview.service.InterviewService;
import de.tum.cit.aet.job.constants.JobState;
import de.tum.cit.aet.job.constants.RecommendationType;
import de.tum.cit.aet.job.constants.SubjectArea;
import de.tum.cit.aet.job.domain.Job;
import de.tum.cit.aet.job.dto.*;
import de.tum.cit.aet.job.repository.JobRepository;
import de.tum.cit.aet.notification.constants.EmailType;
import de.tum.cit.aet.notification.dto.JobPublicationEmailContextDTO;
import de.tum.cit.aet.notification.service.AsyncEmailSender;
import de.tum.cit.aet.notification.service.EmailSettingService;
import de.tum.cit.aet.notification.service.mail.Email;
import de.tum.cit.aet.usermanagement.constants.UserRole;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.dto.ResearchGroupSummaryDTO;
import de.tum.cit.aet.usermanagement.repository.ApplicantRepository;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class JobService {

    private final JobRepository jobRepository;
    private final UserRepository userRepository;
    private final ApplicantRepository applicantRepository;
    private final ResearchGroupRepository researchGroupRepository;
    private final CurrentUserService currentUserService;
    private final AsyncEmailSender sender;
    private final EmailSettingService emailSettingService;
    private final ApplicationRepository applicationRepository;
    private final InterviewService interviewService;
    private final JobImageHelper jobImageHelper;
    private final GenderBiasAnalysisService genderBiasAnalysisService;

    /**
     * Creates a new job using the provided job form data.
     *
     * @param dto the job details used to create the job
     * @return the created job as a {@link JobFormDTO}
     */
    public JobFormDTO createJob(JobFormDTO dto) {
        Job job = new Job();
        return updateJobEntity(job, dto);
    }

    /**
     * Updates an existing job with the new form data.
     *
     * @param jobId the ID of the job to update
     * @param dto   the {@link JobFormDTO} containing updated job details
     * @return the updated job as a {@link JobFormDTO}
     */
    public JobFormDTO updateJob(UUID jobId, JobFormDTO dto) {
        Job job = assertCanManageJob(jobId);
        return updateJobEntity(job, dto);
    }

    /**
     * Changes the state of a job to the specified target state.
     * If the job is being closed or if explicitly requested, all pending
     * application states
     * (i.e., in 'SAVED', 'SENT' or 'IN_REVIEW' state) for the job will be
     * automatically updated.
     * When the job is closed, applicants whose application was 'SENT' or 'IN_REVIEW' are told
     * that the job has been closed, and all submitted and unsubmitted applications move to 'JOB_CLOSED'.
     * When an applicant was found and the remaining applications should be rejected, those applicants
     * get a rejection email, submitted applications move to 'REJECTED' and unsubmitted ones to 'JOB_CLOSED'.
     *
     * @param jobId                             the ID of the job whose state is to
     *                                          be changed
     * @param targetState                       the new {@link JobState} to apply to
     *                                          the job
     * @param shouldRejectRemainingApplications flag indicating whether remaining
     *                                          pending applications should be
     *                                          rejected
     * @return the updated job as a {@link JobFormDTO}
     * @throws OperationNotAllowedException if the job cannot move from its current state to the target state
     */
    public JobFormDTO changeJobState(UUID jobId, JobState targetState, boolean shouldRejectRemainingApplications) {
        Job job = assertCanManageJob(jobId);
        JobState oldState = job.getState();
        assertStateChangeAllowed(oldState, targetState);
        job.setState(targetState);

        if (targetState == JobState.CLOSED) {
            Set<Application> applicationsToNotify = applicationRepository.findApplicantsToNotify(jobId);

            applicationRepository.updateApplicationsForJob(jobId, targetState.getValue());

            notifyApplicants(applicationsToNotify, RejectReason.JOB_OUTDATED);
        } else if (targetState == JobState.APPLICANT_FOUND && shouldRejectRemainingApplications) {
            Set<Application> applicationsToNotify = applicationRepository.findApplicantsToNotify(jobId);

            applicationRepository.updateApplicationsForJob(jobId, targetState.getValue());

            notifyApplicants(applicationsToNotify, RejectReason.JOB_FILLED);
        }

        Job savedJob = jobRepository.save(job);
        if (savedJob.getState() == JobState.PUBLISHED && oldState != JobState.PUBLISHED) {
            notifySubjectAreaSubscribers(savedJob);
        }
        return getJobFormWithAnalysis(savedJob.getJobId());
    }

    private void notifyApplicants(Set<Application> applications, RejectReason reason) {
        for (Application application : applications) {
            User user = application.getApplicant().getUser();
            Email email = Email.builder()
                .to(user)
                .language(Language.fromCode(user.getSelectedLanguage()))
                .emailType(reason.toEmailType())
                .content(application)
                .build();
            sender.sendAsync(email);
        }
    }

    /**
     * Deletes a job posting by ID. Its banner stays, because banners belong to the image library of the research
     * group or the department and can be used by other jobs.
     *
     * @param jobId the ID of the job to delete
     */
    public void deleteJob(UUID jobId) {
        assertCanManageJob(jobId);
        jobRepository.deleteById(jobId);
    }

    /**
     * Returns a JobDTO given the job id.
     * Job description fields are sanitized on read before sending to the client.
     *
     * @param jobId the ID of the job
     * @return the job DTO with general job information
     */
    public JobDTO getJobById(UUID jobId) {
        Job job = assertCanManageJob(jobId);
        List<ComplianceIssue> complianceIssues = jobRepository.findComplianceIssuesByJobId(jobId);
        Set<BiasedIssue> biasedIssues = jobRepository.findBiasedIssuesByJobId(jobId);
        return new JobDTO(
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
            HtmlSanitizer.sanitize(job.getJobDescriptionEN()),
            HtmlSanitizer.sanitize(job.getJobDescriptionDE()),
            job.getState(),
            job.getImage() != null ? job.getImage().getImageId() : null,
            job.getImage() != null ? job.getImage().getUrl() : null,
            job.getSuitableForDisabled(),
            job.getStartDateByArrangement(),
            job.getReferenceLettersRequired(),
            job.getRecommendationType(),
            job.getAiScore(),
            complianceIssues.stream().map(ComplianceIssueDTO::from).toList(),
            biasedIssues.stream().map(BiasedIssueDTO::from).toList()
        );
    }

    /**
     * Returns a JobDetailDTO given the job id.
     * Job description fields are sanitized on read before sending to the client.
     * A job that is not published is only visible to admins, members of its research group and applicants who
     * have an application for it. For everybody else it does not exist.
     *
     * @param jobId the ID of the job
     * @return the job detail DTO with detailed job information
     * @throws EntityNotFoundException if the job does not exist or is not visible to the current user
     */
    public JobDetailDTO getJobDetails(UUID jobId) {
        // 1) Load the job and the application of the current user for it
        Job job = jobRepository.findById(jobId).orElseThrow(() -> EntityNotFoundException.forId("Job", jobId));
        UUID userId = currentUserService.getUserIdIfAvailable().orElse(null);
        Application application = userId != null ? applicationRepository.getByApplicantByUserIdAndJobId(userId, jobId) : null;

        // 2) Hide jobs that are not published from everybody who has nothing to do with them
        if (job.getState() != JobState.PUBLISHED && application == null) {
            boolean isMember =
                userId != null &&
                (currentUserService.isAdmin() ||
                    currentUserService.getCurrentUser().isMemberOf(job.getResearchGroup().getResearchGroupId()));
            if (!isMember) {
                throw EntityNotFoundException.forId("Job", jobId);
            }
        }
        return toJobDetails(job, application);
    }

    /**
     * Returns the details of a job in any state without checking who asks. Meant for background tasks such as the
     * admin export, which run without a current user and have been authorized before they started.
     *
     * @param jobId the ID of the job
     * @return the job detail DTO without information about an application
     */
    public JobDetailDTO getJobDetailsWithoutChecks(UUID jobId) {
        return toJobDetails(jobRepository.findById(jobId).orElseThrow(() -> EntityNotFoundException.forId("Job", jobId)), null);
    }

    private JobDetailDTO toJobDetails(Job job, Application application) {
        return new JobDetailDTO(
            job.getJobId(),
            job.getSupervisingProfessor().getFirstName() + " " + job.getSupervisingProfessor().getLastName(),
            ResearchGroupSummaryDTO.getFromEntity(job.getResearchGroup()),
            job.getTitle(),
            job.getSubjectArea(),
            job.getResearchArea(),
            job.getLocation(),
            job.getWorkload(),
            job.getContractDuration(),
            job.getFundingType(),
            job.getTvlGrade(),
            HtmlSanitizer.sanitize(job.getJobDescriptionEN()),
            HtmlSanitizer.sanitize(job.getJobDescriptionDE()),
            job.getStartDate(),
            job.getEndDate(),
            job.getCreatedAt(),
            job.getLastModifiedAt(),
            job.getState(),
            application != null ? application.getApplicationId() : null,
            application != null ? application.getState() : null,
            job.getSuitableForDisabled(),
            job.getStartDateByArrangement(),
            job.getReferenceLettersRequired(),
            job.getRecommendationType(),
            job.getImage() != null ? job.getImage().getImageId() : null
        );
    }

    /**
     * Returns a paginated list of all available (PUBLISHED) jobs.
     * Supports filtering by multiple fields and dynamic sorting, including manual
     * sort for professor name.
     *
     * @param pageDTO                pagination configuration
     * @param availableJobsFilterDTO DTO containing all optionally filterable fields
     * @param sortDTO                sort configuration (by field and direction)
     * @param searchQuery            string to search for job title, subject area
     *                               or supervisor name
     * @return a page of {@link JobCardDTO} matching the criteria
     */
    public Page<JobCardDTO> getAvailableJobs(
        PageDTO pageDTO,
        AvailableJobsFilterDTO availableJobsFilterDTO,
        SortDTO sortDTO,
        String searchQuery
    ) {
        UUID userId = currentUserService.getUserIdIfAvailable().orElse(null);
        Pageable pageable;

        String normalizedSearchQuery = StringUtil.normalizeSearchQuery(searchQuery);
        List<SubjectArea> searchSubjectAreas = normalizedSearchQuery != null ? SubjectArea.search(normalizedSearchQuery) : null;
        if (searchSubjectAreas != null && searchSubjectAreas.isEmpty()) {
            searchSubjectAreas = null;
        }
        List<SubjectArea> subjectAreas = availableJobsFilterDTO.subjectAreas();
        if (subjectAreas != null && subjectAreas.isEmpty()) {
            subjectAreas = null;
        }

        if (sortDTO.sortBy() != null && sortDTO.sortBy().equals("professorName")) {
            pageable = PageUtil.createPageRequest(pageDTO, null, null, false);
            return jobRepository.findAllJobCardsByState(
                JobState.PUBLISHED,
                subjectAreas,
                availableJobsFilterDTO.locations(),
                availableJobsFilterDTO.professorNames(),
                sortDTO.sortBy(),
                sortDTO.direction().name(),
                userId,
                normalizedSearchQuery,
                searchSubjectAreas,
                pageable
            );
        } else {
            pageable = PageUtil.createPageRequest(pageDTO, sortDTO, PageUtil.ColumnMapping.AVAILABLE_JOBS, true);
            return jobRepository.findAllJobCardsByState(
                JobState.PUBLISHED,
                subjectAreas,
                availableJobsFilterDTO.locations(),
                availableJobsFilterDTO.professorNames(),
                userId,
                normalizedSearchQuery,
                searchSubjectAreas,
                pageable
            );
        }
    }

    /**
     * Retrieves all unique subject areas.
     * This is used for filter dropdown options and should not be affected by
     * current filters.
     *
     * @return a list of all unique subject areas sorted
     * alphabetically
     */
    public List<SubjectArea> getAllSubjectAreas() {
        return jobRepository.findAllUniqueSubjectAreas(JobState.PUBLISHED);
    }

    /**
     * Retrieves all unique supervisor names
     * This is used for filter dropdown options and should not be affected by
     * current filters.
     *
     * @return a list of all unique supervisor names sorted
     * alphabetically
     */
    public List<String> getAllSupervisorNames() {
        return jobRepository.findAllUniqueSupervisorNames(JobState.PUBLISHED);
    }

    /**
     * Returns a paginated list of jobs for the current user's research group (professor or employee).
     * Supports optional filtering and dynamic sorting.
     *
     * @param pageDTO                pagination configuration
     * @param professorJobsFilterDTO DTO containing all optionally filterable fields
     * @param sortDTO                sorting configuration
     * @param searchQuery            search string for supervising professor or job
     *                               title
     * @return a page of {@link CreatedJobDTO} for the research group's jobs
     */
    public Page<CreatedJobDTO> getJobsForCurrentResearchGroup(
        PageDTO pageDTO,
        ProfessorJobsFilterDTO professorJobsFilterDTO,
        SortDTO sortDTO,
        String searchQuery
    ) {
        UUID researchGroupId = currentUserService.getResearchGroupIdIfMember();
        Pageable pageable = PageUtil.createPageRequest(pageDTO, sortDTO, PageUtil.ColumnMapping.PROFESSOR_JOBS, true);
        List<JobState> enumStates = null;
        if (professorJobsFilterDTO.states() != null && !professorJobsFilterDTO.states().isEmpty()) {
            enumStates = professorJobsFilterDTO.states().stream().map(JobState::fromValue).filter(Objects::nonNull).toList();
        }
        List<UUID> supervisorIds =
            professorJobsFilterDTO.supervisorIds() == null || professorJobsFilterDTO.supervisorIds().isEmpty()
                ? null
                : professorJobsFilterDTO.supervisorIds();
        String normalizedSearchQuery = StringUtil.normalizeSearchQuery(searchQuery);
        return jobRepository.findAllJobsByResearchGroup(researchGroupId, enumStates, supervisorIds, normalizedSearchQuery, pageable);
    }

    /**
     * Returns a paginated list of jobs across every research group for admin views.
     * Supports optional filters for state, research group, and supervising professor,
     * plus a search string matching job title or professor full name.
     *
     * @param pageDTO          pagination configuration
     * @param adminFilter      DTO containing all optionally filterable fields
     * @param sortDTO          sorting configuration
     * @param searchQuery      search string for supervising professor or job title
     * @return a page of {@link AdminCreatedJobDTO} matching the criteria
     */
    public Page<AdminCreatedJobDTO> getAllJobs(PageDTO pageDTO, AdminJobsFilterDTO adminFilter, SortDTO sortDTO, String searchQuery) {
        Pageable pageable = PageUtil.createPageRequest(pageDTO, sortDTO, PageUtil.ColumnMapping.PROFESSOR_JOBS, true);
        List<JobState> enumStates = null;
        if (adminFilter.states() != null && !adminFilter.states().isEmpty()) {
            enumStates = adminFilter.states().stream().map(JobState::fromValue).filter(Objects::nonNull).toList();
        }
        List<UUID> researchGroupIds = (adminFilter.researchGroupIds() == null || adminFilter.researchGroupIds().isEmpty())
            ? null
            : adminFilter.researchGroupIds();
        List<UUID> supervisingProfessorIds = (adminFilter.supervisingProfessorIds() == null ||
            adminFilter.supervisingProfessorIds().isEmpty())
            ? null
            : adminFilter.supervisingProfessorIds();
        String normalizedSearchQuery = StringUtil.normalizeSearchQuery(searchQuery);
        return jobRepository.findAllJobsForAdmin(enumStates, researchGroupIds, supervisingProfessorIds, normalizedSearchQuery, pageable);
    }

    private JobFormDTO updateJobEntity(Job job, JobFormDTO dto) {
        // 1) A new job belongs to the group the user is acting on behalf of. An existing job never changes its group.
        boolean isNew = job.getJobId() == null;
        JobState oldState = job.getState();
        ResearchGroup researchGroup = isNew ? getActiveResearchGroup() : job.getResearchGroup();

        // 2) The form can only save a draft or publish it
        assertFormStateAllowed(oldState, dto);

        // 3) The supervising professor must be a professor of the job's group
        User supervisingProfessor = userRepository.findWithResearchGroupRolesByUserIdElseThrow(dto.supervisingProfessor());
        boolean isProfessorOfGroup = supervisingProfessor
            .getResearchGroupRoles()
            .stream()
            .anyMatch(
                role ->
                    role.getRole() == UserRole.PROFESSOR &&
                    role.getResearchGroup() != null &&
                    researchGroup.getResearchGroupId().equals(role.getResearchGroup().getResearchGroupId())
            );
        if (!isProfessorOfGroup) {
            throw new AccessDeniedException("The supervising professor is not a professor of the job's research group");
        }

        // 4) Copy the form values onto the job, sanitizing the descriptions
        job.setSupervisingProfessor(supervisingProfessor);
        job.setResearchGroup(researchGroup);
        job.setTitle(dto.title());
        job.setResearchArea(dto.researchArea());
        job.setSubjectArea(dto.subjectArea());
        job.setLocation(dto.location());
        job.setStartDate(dto.startDate());
        job.setEndDate(dto.endDate());
        job.setWorkload(dto.workload());
        job.setContractDuration(dto.contractDuration());
        job.setFundingType(dto.fundingType());
        job.setTvlGrade(dto.tvlGrade());
        job.setJobDescriptionEN(HtmlSanitizer.sanitize(dto.jobDescriptionEN()));
        job.setJobDescriptionDE(HtmlSanitizer.sanitize(dto.jobDescriptionDE()));
        job.setState(dto.state());
        job.setSuitableForDisabled(dto.suitableForDisabled());
        job.setStartDateByArrangement(Boolean.TRUE.equals(dto.startDateByArrangement()));
        int referenceLettersRequired = Objects.requireNonNullElse(dto.referenceLettersRequired(), 0);
        job.setReferenceLettersRequired(referenceLettersRequired);
        job.setRecommendationType(
            referenceLettersRequired > 0
                ? Objects.requireNonNullElse(dto.recommendationType(), RecommendationType.LETTER_AND_EVALUATION)
                : null
        );

        // 5) Check a newly chosen banner and set it
        UUID currentImageId = job.getImage() != null ? job.getImage().getImageId() : null;
        if (dto.imageId() == null) {
            job.setImage(null);
        } else if (!dto.imageId().equals(currentImageId)) {
            job.setImage(jobImageHelper.getImageForJob(dto.imageId(), researchGroup));
        }

        // 6) Save the job, then open the interview process and notify subscribers when it is published for the first time
        Job savedJob = jobRepository.save(job);

        if (dto.state() == JobState.PUBLISHED && oldState != JobState.PUBLISHED) {
            boolean wasPublishedBefore = interviewService.hasInterviewProcess(savedJob.getJobId());
            interviewService.createInterviewProcessForJob(savedJob.getJobId());
            if (!wasPublishedBefore) {
                notifySubjectAreaSubscribers(savedJob);
            }
        }

        return getJobFormWithAnalysis(savedJob.getJobId());
    }

    private ResearchGroup getActiveResearchGroup() {
        UUID activeResearchGroupId = currentUserService.getActiveResearchGroupId();
        return researchGroupRepository
            .findById(activeResearchGroupId)
            .orElseThrow(() -> EntityNotFoundException.forId("ResearchGroup", activeResearchGroupId));
    }

    /**
     * Asserts that the job form may be saved with the requested state. The form saves drafts and publishes them, every
     * other state is reached through {@link #changeJobState}. Only admins may edit a job that is closed or filled.
     *
     * @param oldState the current state, or null for a new job
     * @param dto      the submitted form
     * @throws OperationNotAllowedException if the state cannot be reached through the form
     * @throws InvalidParameterException    if the job is published without its required details
     */
    private void assertFormStateAllowed(JobState oldState, JobFormDTO dto) {
        if (dto.state() != JobState.DRAFT && dto.state() != JobState.PUBLISHED) {
            throw new OperationNotAllowedException("A job can only be saved as a draft or published through the form.");
        }
        if ((oldState == JobState.CLOSED || oldState == JobState.APPLICANT_FOUND) && !currentUserService.isAdmin()) {
            throw new OperationNotAllowedException("A closed or filled job can only be edited by an admin.");
        }
        if (dto.state() == JobState.PUBLISHED && (StringUtil.isBlank(dto.title()) || dto.subjectArea() == null || dto.location() == null)) {
            throw new InvalidParameterException("A published job needs a title, a subject area and a location.");
        }
    }

    /**
     * Asserts that a job may move from one state to another. A published job can be closed or filled, and only admins
     * can reopen it afterwards.
     *
     * @param oldState    the current state
     * @param targetState the requested state
     * @throws OperationNotAllowedException if the change is not allowed
     */
    private void assertStateChangeAllowed(JobState oldState, JobState targetState) {
        boolean isAllowed = switch (oldState) {
            case PUBLISHED -> targetState == JobState.CLOSED || targetState == JobState.APPLICANT_FOUND;
            case CLOSED, APPLICANT_FOUND -> targetState == JobState.PUBLISHED && currentUserService.isAdmin();
            case DRAFT -> false;
        };
        if (!isAllowed) {
            throw new OperationNotAllowedException("The job cannot move from " + oldState + " to " + targetState + ".");
        }
    }

    private JobFormDTO getJobFormWithAnalysis(UUID jobId) {
        Job job = jobRepository.findByIdWithDetails(jobId).orElseThrow(() -> EntityNotFoundException.forId("Job", jobId));
        return JobFormDTO.getFromEntity(
            job,
            jobRepository.findComplianceIssuesByJobId(jobId),
            jobRepository.findBiasedIssuesByJobId(jobId)
        );
    }

    private void notifySubjectAreaSubscribers(Job job) {
        // 1) Load the applicants subscribed to the job's subject area
        Set<User> candidates = applicantRepository.findAllBySubjectAreaSubscription(job.getSubjectArea());
        if (candidates.isEmpty()) {
            return;
        }

        // 2) Collect candidate user IDs in one pass and resolve the enabled subset in a single query
        Set<UUID> candidateIds = candidates.stream().map(User::getUserId).collect(Collectors.toSet());
        Set<UUID> enabledIds = emailSettingService.filterEnabledUserIds(EmailType.JOB_PUBLISHED_SUBJECT_AREA, candidateIds);

        // 3) Fan out the async emails only to that subset
        candidates
            .stream()
            .filter(user -> enabledIds.contains(user.getUserId()))
            .forEach(user ->
                sender.sendAsync(
                    Email.builder()
                        .to(user)
                        .emailType(EmailType.JOB_PUBLISHED_SUBJECT_AREA)
                        .content(JobPublicationEmailContextDTO.fromEntities(user, job))
                        .language(Language.fromCode(user.getSelectedLanguage()))
                        .sendAlways(true)
                        .build()
                )
            );
    }

    /**
     * Asserts that the current user can manage the job with the given ID.
     *
     * @param jobId the ID of the job to check
     * @return the job entity if the user can manage it
     */
    private Job assertCanManageJob(UUID jobId) {
        Job job = jobRepository.findByIdWithDetails(jobId).orElseThrow(() -> EntityNotFoundException.forId("Job", jobId));
        currentUserService.isAdminOrMemberOf(job.getResearchGroup());
        return job;
    }

    /**
     * Runs and persists the rule-based gender-bias analysis for one language without
     * modifying any existing compliance issues.
     *
     * @param jobForm the current localized job descriptions
     * @param language the language being analyzed
     * @return the persisted job analysis
     */
    @Transactional
    public JobAnalysisDTO analyzeGenderBias(AnalyzeJobDescriptionRequestDTO jobForm, String language) {
        if (jobForm.jobId() == null) {
            return new JobAnalysisDTO(null, List.of(), List.of());
        }

        JobGenderBiasAnalysis analysis = genderBiasAnalysisService.analyzeJobDescription(jobForm, language);
        Job job = jobRepository.findByIdForUpdate(jobForm.jobId()).orElseThrow(() -> EntityNotFoundException.forId("Job", jobForm.jobId()));
        currentUserService.isAdminOrMemberOf(job.getResearchGroup());
        replaceBiasedIssuesForLanguage(job, analysis.issues(), language);
        Integer combinedScore =
            analysis.score() == null
                ? null
                : ComplianceScoreCalculator.calculateCombinedAiScore(
                      analysis.score(),
                      job
                          .getComplianceIssues()
                          .stream()
                          .map(issue -> new ComplianceScoreIssue(issue.getId(), issue.getCategory()))
                          .toList()
                  );
        job.setAiScore(combinedScore);
        jobRepository.save(job);
        return JobAnalysisDTO.from(combinedScore, job.getComplianceIssues(), job.getBiasedIssues());
    }

    /**
     * Removes a resolved compliance issue from every language and recalculates
     * the AI score without invoking an LLM.
     * Accepting a suggestion rewrites the description, so the gender-bias findings of the
     * accepted language are refreshed alongside the score. Otherwise the score would report
     * the rewritten text while the persisted findings still describe the previous wording.
     *
     * @param jobId the identifier of the job containing the issue
     * @param issueId the shared identifier of the issue to remove in every language
     * @param lang the language in which the suggestion was accepted
     * @return the persisted job analysis after removing the issue and recalculating the score
     */
    @Transactional
    public JobAnalysisDTO resolveComplianceIssue(UUID jobId, String issueId, String lang) {
        Job job = jobRepository.findByIdForUpdate(jobId).orElseThrow(() -> EntityNotFoundException.forId("Job", jobId));
        currentUserService.isAdminOrMemberOf(job.getResearchGroup());

        List<ComplianceIssue> remaining = job
            .getComplianceIssues()
            .stream()
            .filter(issue -> !Objects.equals(issue.getId(), issueId))
            .collect(Collectors.toCollection(ArrayList::new));
        job.setComplianceIssues(remaining);

        AnalyzeJobDescriptionRequestDTO jobForm = new AnalyzeJobDescriptionRequestDTO(
            jobId,
            job.getTitle(),
            job.getJobDescriptionEN(),
            job.getJobDescriptionDE()
        );
        JobGenderBiasAnalysis gender = genderBiasAnalysisService.analyzeJobDescription(jobForm, lang);
        replaceBiasedIssuesForLanguage(job, gender.issues(), lang);

        job.setAiScore(
            gender.score() == null
                ? null
                : ComplianceScoreCalculator.calculateCombinedAiScore(
                      gender.score(),
                      remaining
                          .stream()
                          .map(i -> new ComplianceScoreIssue(i.getId(), i.getCategory()))
                          .toList()
                  )
        );
        jobRepository.save(job);
        return JobAnalysisDTO.from(job.getAiScore(), job.getComplianceIssues(), job.getBiasedIssues());
    }

    /**
     * Updates the job description of a job in the specified language.
     * The translated text is sanitized to remove unsafe HTML before persisting.
     *
     * @param jobId          the ID of the job to update
     * @param toLang         the target language ("de" or "en")
     * @param translatedText the translated job description text
     */
    public void updateJobDescriptionLanguage(String jobId, String toLang, String translatedText) {
        Job job = jobRepository.findById(UUID.fromString(jobId)).orElseThrow(() -> EntityNotFoundException.forId("Job", jobId));
        String sanitized = HtmlSanitizer.sanitize(translatedText);
        if ("de".equalsIgnoreCase(toLang)) {
            job.setJobDescriptionDE(sanitized);
        } else if ("en".equalsIgnoreCase(toLang)) {
            job.setJobDescriptionEN(sanitized);
        }
        jobRepository.save(job);
    }

    /**
     * Updates AI-generated analysis fields for a job: replaces the compliance and
     * gender-bias issues for one language and updates the combined AI score.
     * An analysis can finish after the description changed, for example when generation replaced it in the meantime.
     * Its result then describes text that no longer exists, so it is refused instead of overwriting the current one.
     * This check does not depend on which request finishes first or on which server instance handles it.
     *
     * @param jobId the job identifier
     * @param analyzedText the plain text the analysis was computed from
     * @param genderScore the gender score to combine with all persisted compliance issues
     * @param complianceAnalysis compliance issues detected for the given language
     * @param biasedIssues gender-bias issues detected for the given language
     * @param lang the analyzed language ("de" or "en")
     * @return the persisted analysis result
     * @throws CancellationException if the description of the language changed since the analysis started
     */
    @Transactional
    public JobAnalysisDTO updateAiAnalysis(
        UUID jobId,
        String analyzedText,
        Integer genderScore,
        List<ComplianceIssue> complianceAnalysis,
        Set<BiasedIssue> biasedIssues,
        String lang
    ) {
        if (jobId == null) {
            return new JobAnalysisDTO(null, List.of(), List.of());
        }
        Job job = jobRepository.findByIdForUpdate(jobId).orElseThrow(() -> EntityNotFoundException.forId("Job", jobId));
        currentUserService.isAdminOrMemberOf(job.getResearchGroup());
        String currentDescription = "de".equals(lang) ? job.getJobDescriptionDE() : job.getJobDescriptionEN();
        String currentText = currentDescription == null ? "" : Jsoup.parse(currentDescription).text();
        if (!currentText.equals(analyzedText == null ? "" : analyzedText)) {
            throw new CancellationException("Analysis superseded: the description changed while it was analyzed");
        }
        replaceIssuesForLanguage(job, complianceAnalysis, biasedIssues, lang);
        Integer combinedScore =
            genderScore == null
                ? null
                : ComplianceScoreCalculator.calculateCombinedAiScore(
                      genderScore,
                      job
                          .getComplianceIssues()
                          .stream()
                          .map(issue -> new ComplianceScoreIssue(issue.getId(), issue.getCategory()))
                          .toList()
                  );
        job.setAiScore(combinedScore);
        jobRepository.save(job);
        return JobAnalysisDTO.from(combinedScore, job.getComplianceIssues(), job.getBiasedIssues());
    }

    /**
     * Replaces compliance issues for one language without changing gender findings.
     *
     * @param jobId the job identifier
     * @param complianceAnalysis the compliance issues to persist
     * @param lang the language whose compliance issues are replaced
     */
    @Transactional
    public void updateComplianceIssues(UUID jobId, List<ComplianceIssue> complianceAnalysis, String lang) {
        Job job = jobRepository.findByIdForUpdate(jobId).orElseThrow(() -> EntityNotFoundException.forId("Job", jobId));
        currentUserService.isAdminOrMemberOf(job.getResearchGroup());
        replaceComplianceIssuesForLanguage(job, complianceAnalysis, lang);
        jobRepository.save(job);
    }

    private void replaceIssuesForLanguage(Job job, List<ComplianceIssue> complianceAnalysis, Set<BiasedIssue> biasedIssues, String lang) {
        replaceComplianceIssuesForLanguage(job, complianceAnalysis, lang);
        replaceBiasedIssuesForLanguage(job, biasedIssues, lang);
    }

    private void replaceBiasedIssuesForLanguage(Job job, Set<BiasedIssue> biasedIssues, String lang) {
        Set<BiasedIssue> biasedIssuesToSave = job
            .getBiasedIssues()
            .stream()
            .filter(issue -> !Objects.equals(issue.getLanguage(), lang))
            .collect(Collectors.toCollection(HashSet::new));
        biasedIssuesToSave.addAll(biasedIssues);
        job.setBiasedIssues(biasedIssuesToSave);
    }

    private void replaceComplianceIssuesForLanguage(Job job, List<ComplianceIssue> complianceAnalysis, String lang) {
        List<ComplianceIssue> issuesToSave = job
            .getComplianceIssues()
            .stream()
            .filter(issue -> !Objects.equals(issue.getLanguage(), lang))
            .collect(Collectors.toCollection(ArrayList::new));
        issuesToSave.addAll(complianceAnalysis);
        job.setComplianceIssues(issuesToSave);
    }
}
