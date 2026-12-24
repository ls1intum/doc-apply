package de.tum.cit.aet.job.web.rest;

import static org.assertj.core.api.Assertions.assertThat;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.ai.constants.ComplianceAction;
import de.tum.cit.aet.ai.constants.ComplianceCategory;
import de.tum.cit.aet.ai.domain.ComplianceIssue;
import de.tum.cit.aet.ai.dto.JobAnalysisDTO;
import de.tum.cit.aet.core.constants.GenderCategory;
import de.tum.cit.aet.core.domain.BiasedIssue;
import de.tum.cit.aet.core.domain.Image;
import de.tum.cit.aet.core.dto.AnalyzeJobDescriptionRequestDTO;
import de.tum.cit.aet.core.repository.ImageRepository;
import de.tum.cit.aet.job.constants.*;
import de.tum.cit.aet.job.domain.Job;
import de.tum.cit.aet.job.dto.*;
import de.tum.cit.aet.job.repository.JobRepository;
import de.tum.cit.aet.usermanagement.constants.UserRole;
import de.tum.cit.aet.usermanagement.domain.Department;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.School;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.repository.DepartmentRepository;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.SchoolRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.usermanagement.repository.UserResearchGroupRoleRepository;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.MvcTestClient;
import de.tum.cit.aet.utility.PageResponse;
import de.tum.cit.aet.utility.security.JwtPostProcessors;
import de.tum.cit.aet.utility.testdata.ApplicantTestData;
import de.tum.cit.aet.utility.testdata.DepartmentTestData;
import de.tum.cit.aet.utility.testdata.ImageTestData;
import de.tum.cit.aet.utility.testdata.JobTestData;
import de.tum.cit.aet.utility.testdata.ResearchGroupTestData;
import de.tum.cit.aet.utility.testdata.SchoolTestData;
import de.tum.cit.aet.utility.testdata.UserTestData;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.core.type.TypeReference;

class JobResourceTest extends AbstractResourceTest {

    @Autowired
    JobRepository jobRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    ResearchGroupRepository researchGroupRepository;

    @Autowired
    ImageRepository imageRepository;

    @Autowired
    UserResearchGroupRoleRepository userResearchGroupRoleRepository;

    @Autowired
    DatabaseCleaner databaseCleaner;

    @Autowired
    SchoolRepository schoolRepository;

    @Autowired
    DepartmentRepository departmentRepository;

    @Autowired
    MvcTestClient api;

    ResearchGroup researchGroup;
    User professor;
    User applicantUser;

    /**
     * Helper method to create a JobFormDTO from a Job entity with an optional imageId
     */
    private JobFormDTO createJobFormDTO(Job job, UUID imageId) {
        return createJobFormDTO(job, job.getTitle(), imageId);
    }

    /**
     * Helper method to create a JobFormDTO from a Job entity with a custom title and optional imageId
     */
    private JobFormDTO createJobFormDTO(Job job, String title, UUID imageId) {
        return createJobFormDTO(job, title, imageId, professor.getUserId(), JobState.DRAFT);
    }

    /**
     * Creates a JobFormDTO from a Job entity with a custom supervising professor and state.
     *
     * @param job                    the job that provides all other values
     * @param title                  the title of the job
     * @param imageId                the banner image, or null for none
     * @param supervisingProfessorId the ID of the supervising professor
     * @param state                  the state the form asks for
     * @return the form data
     */
    private JobFormDTO createJobFormDTO(Job job, String title, UUID imageId, UUID supervisingProfessorId, JobState state) {
        return new JobFormDTO(
            job.getJobId(),
            title,
            job.getResearchArea(),
            job.getSubjectArea(),
            supervisingProfessorId,
            job.getLocation(),
            job.getStartDate(),
            job.getEndDate(),
            job.getWorkload(),
            job.getContractDuration(),
            job.getFundingType(),
            job.getTvlGrade(),
            job.getReferenceLettersRequired(),
            job.getRecommendationType(),
            job.getJobDescriptionEN(),
            job.getJobDescriptionDE(),
            state,
            imageId,
            true,
            false,
            null,
            null,
            null
        );
    }

    private Job jobInState(JobState state) {
        return JobTestData.saved(jobRepository, professor, researchGroup, "Role in " + state, state, LocalDate.of(2025, 9, 1));
    }

    private ResearchGroup savedOtherGroup() {
        return ResearchGroupTestData.savedAll(
            researchGroupRepository,
            researchGroup.getDepartment(),
            "Prof. Roe",
            "Other Group",
            "OTH",
            "Munich",
            "Other",
            "other@example.com",
            "80333",
            "Arcisstr. 21",
            "https://other.tum.de",
            "ACTIVE"
        );
    }

    @BeforeEach
    void setup() {
        databaseCleaner.clean();

        School school = SchoolTestData.saved(schoolRepository, "School of Computation, Information and Technology", "CIT");
        Department department = DepartmentTestData.saved(departmentRepository, "Computer Science", school);

        researchGroup = ResearchGroupTestData.savedAll(
            researchGroupRepository,
            department,
            "Prof. Doe",
            "Algorithms Group",
            "ALG",
            "Munich",
            "We do cool stuff",
            "alg@example.com",
            "80333",
            "Arcisstr. 21",
            "https://alg.tum.de",
            "ACTIVE"
        );

        professor = UserTestData.savedProfessorAll(
            userRepository,
            researchGroup,
            null,
            "prof.doe@tum.de",
            "John",
            "Doe",
            "en",
            "+49 89 1234",
            "https://doe.tum.de",
            "https://linkedin.com/in/doe",
            "DE",
            null,
            "männlich",
            UUID.randomUUID().toString().replace("-", "").substring(0, 7)
        );

        applicantUser = ApplicantTestData.saveApplicant("applicant@test.de", userRepository);

        JobTestData.saved(jobRepository, professor, researchGroup, "Published Role", JobState.PUBLISHED, LocalDate.of(2025, 9, 1));
        JobTestData.saved(jobRepository, professor, researchGroup, "Draft Role", JobState.DRAFT, LocalDate.of(2025, 10, 1));
    }

    @Nested
    class AnalyzeGenderBiasTests {

        @Test
        void analyzeGenderBiasReturnsIssuesAndScoreWithoutAiConsent() {
            professor.setAiFeaturesEnabled(false);
            userRepository.saveAndFlush(professor);
            Job job = jobRepository
                .findAll()
                .stream()
                .filter(candidate -> candidate.getState() == JobState.DRAFT)
                .findFirst()
                .orElseThrow();
            AnalyzeJobDescriptionRequestDTO request = new AnalyzeJobDescriptionRequestDTO(
                job.getJobId(),
                job.getTitle(),
                "We need a leader and a supportive colleague.",
                null
            );

            JobAnalysisDTO result = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead("/api/jobs/analyze-gender-bias?lang=en", request, JobAnalysisDTO.class, 200);

            assertThat(result.aiScore()).isNotNull();
            assertThat(result.biasedIssues())
                .extracting(issue -> issue.word())
                .contains("leader", "supportive");
        }
    }

    @Nested
    class ConcurrentAnalysisTests {

        @Test
        void shouldAnswerEveryRequestAndStoreEachFindingOnceWhenAnalysesOfTheSameJobOverlap() throws Exception {
            Job job = jobRepository.findAll().getFirst();
            AnalyzeJobDescriptionRequestDTO request = new AnalyzeJobDescriptionRequestDTO(
                job.getJobId(),
                job.getTitle(),
                "We need a dominant leader and a supportive colleague.",
                "Wir suchen eine durchsetzungsstarke und kooperative Person."
            );
            MvcTestClient professorClient = api.with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"));
            ExecutorService executor = Executors.newFixedThreadPool(8);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<JobAnalysisDTO>> responses = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                String language = i % 2 == 0 ? "en" : "de";
                responses.add(
                    executor.submit(() -> {
                        start.await();
                        return professorClient.postAndRead(
                            "/api/jobs/analyze-gender-bias?lang=" + language,
                            request,
                            JobAnalysisDTO.class,
                            200
                        );
                    })
                );
            }
            start.countDown();
            for (Future<JobAnalysisDTO> response : responses) {
                assertThat(response.get(60, TimeUnit.SECONDS)).isNotNull();
            }
            executor.shutdown();

            JobAnalysisDTO stored = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead("/api/jobs/analyze-gender-bias?lang=en", request, JobAnalysisDTO.class, 200);
            assertThat(stored.biasedIssues())
                .extracting(issue -> issue.language() + "|" + issue.word() + "|" + issue.type())
                .doesNotHaveDuplicates()
                .contains("en|dominant|NON_INCLUSIVE", "de|durchsetzungsstarke|NON_INCLUSIVE");
        }
    }

    @Nested
    class ResolveComplianceIssueTests {

        @Test
        void shouldRemoveTheIssueInEveryLanguageAndRecalculateTheScoreWhenResolved() {
            Job job = jobRepository.findAll().getFirst();
            job.setJobDescriptionEN("<p>We need a supportive colleague.</p>");
            job.setAiScore(10);
            job.setComplianceIssues(
                List.of(
                    complianceIssue("issue-1", ComplianceCategory.CRITICAL_AGG, "en"),
                    complianceIssue("issue-1", ComplianceCategory.CRITICAL_AGG, "de"),
                    complianceIssue("issue-2", ComplianceCategory.TRANSPARENCY, "en")
                )
            );
            job.setBiasedIssues(
                Set.of(
                    new BiasedIssue("de", "ehrgeizig", GenderCategory.NON_INCLUSIVE),
                    new BiasedIssue("de", "kooperativ", GenderCategory.INCLUSIVE)
                )
            );
            jobRepository.saveAndFlush(job);

            JobAnalysisDTO result = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead("/api/jobs/" + job.getJobId() + "/compliance-issues/issue-1/resolve?lang=en", null, JobAnalysisDTO.class, 200);

            assertThat(result.complianceIssues())
                .extracting(issue -> issue.id())
                .containsExactly("issue-2");
            assertThat(result.aiScore()).isNotNull().isNotEqualTo(10);
            JobDTO persisted = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead("/api/jobs/" + job.getJobId(), null, JobDTO.class, 200);
            assertThat(persisted.aiScore()).isEqualTo(result.aiScore());
            assertThat(persisted.complianceIssues())
                .extracting(issue -> issue.id())
                .containsExactly("issue-2");
        }

        @Test
        void shouldRejectResolvingWhenTheUserIsNotAMemberOfTheResearchGroup() {
            Job job = jobRepository.findAll().getFirst();
            api
                .with(JwtPostProcessors.jwtUser(applicantUser.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead("/api/jobs/" + job.getJobId() + "/compliance-issues/issue-1/resolve?lang=en", null, JobAnalysisDTO.class, 403);
        }

        private ComplianceIssue complianceIssue(String id, ComplianceCategory category, String language) {
            return new ComplianceIssue(id, category, "text", "article", "explanation", ComplianceAction.ADD, "suggestion", language);
        }
    }

    @Nested
    class GetAvailableJobsTests {

        @Test
        void shouldRejectListWhenPageIsTooLarge() {
            api.getAndRead("/api/jobs/available", Map.of("pageNumber", "0", "pageSize", "100000"), Void.class, 400);
        }

        @Test
        void getAvailableJobsOnlyPublishedOnes() {
            PageResponse<JobCardDTO> page = api.getAndRead(
                "/api/jobs/available",
                Map.of("pageNumber", "0", "pageSize", "10"),
                new TypeReference<>() {},
                200
            );

            assertThat(page.totalElements()).isEqualTo(1);
            assertThat(page.content()).hasSize(1);
            assertThat(page.number()).isZero();
            assertThat(page.size()).isEqualTo(10);

            JobCardDTO card = page.content().getFirst();
            assertThat(card.title()).isEqualTo("Published Role");
            assertThat(card.location().getEnglishValue()).isEqualTo("Garching");
            assertThat(card.professorName()).isEqualTo("John Doe");
            assertThat(card.avatar()).isEqualTo(professor.getAvatar());
            assertThat(card.workload()).isEqualTo(20);
            assertThat(card.startDate()).isEqualTo(LocalDate.of(2025, 9, 1));
        }
    }

    @Nested
    class CreateJobTests {

        @Test
        void createJobPersistsAndReturnsIt() {
            JobFormDTO payload = new JobFormDTO(
                null,
                "ML Engineer",
                "Machine Learning",
                SubjectArea.COMPUTER_SCIENCE,
                professor.getUserId(),
                Campus.GARCHING,
                LocalDate.of(2025, 11, 1),
                LocalDate.of(2026, 5, 31),
                40,
                12,
                FundingType.FULLY_FUNDED,
                TvlGrade.E13,
                2,
                RecommendationType.LETTER_AND_EVALUATION,
                "Build ML pipelines",
                "ML Pipeline erstellen",
                JobState.PUBLISHED,
                null,
                true,
                false,
                null,
                null,
                null
            );

            JobFormDTO returned = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead("/api/jobs/create", payload, JobFormDTO.class, 200);

            assertThat(returned.jobId()).isNotNull();
            assertThat(returned).usingRecursiveComparison().ignoringFields("jobId").isEqualTo(payload);

            Job saved = jobRepository.findById(returned.jobId()).orElseThrow();
            assertThat(saved)
                .extracting(
                    Job::getTitle,
                    Job::getResearchArea,
                    Job::getSubjectArea,
                    (Job j) -> j.getSupervisingProfessor().getUserId(),
                    Job::getLocation,
                    Job::getStartDate,
                    Job::getEndDate,
                    Job::getWorkload,
                    Job::getContractDuration,
                    Job::getFundingType,
                    Job::getTvlGrade,
                    Job::getJobDescriptionEN,
                    Job::getJobDescriptionDE,
                    Job::getState,
                    Job::getReferenceLettersRequired,
                    Job::getRecommendationType
                )
                .containsExactly(
                    "ML Engineer",
                    "Machine Learning",
                    SubjectArea.COMPUTER_SCIENCE,
                    professor.getUserId(),
                    Campus.GARCHING,
                    LocalDate.of(2025, 11, 1),
                    LocalDate.of(2026, 5, 31),
                    40,
                    12,
                    FundingType.FULLY_FUNDED,
                    TvlGrade.E13,
                    "Build ML pipelines",
                    "ML Pipeline erstellen",
                    JobState.PUBLISHED,
                    2,
                    RecommendationType.LETTER_AND_EVALUATION
                );
        }

        @Test
        void createJobDefaultsRecommendationTypeWhenAbsent() {
            Job job = jobRepository.findAll().getFirst();
            JobFormDTO base = createJobFormDTO(job, "Default Type Position", null);
            JobFormDTO payload = new JobFormDTO(
                null,
                base.title(),
                base.researchArea(),
                base.subjectArea(),
                base.supervisingProfessor(),
                base.location(),
                base.startDate(),
                base.endDate(),
                base.workload(),
                base.contractDuration(),
                base.fundingType(),
                base.tvlGrade(),
                1,
                null,
                base.jobDescriptionEN(),
                base.jobDescriptionDE(),
                JobState.DRAFT,
                null,
                base.suitableForDisabled(),
                base.startDateByArrangement(),
                null,
                null,
                null
            );

            JobFormDTO returned = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead("/api/jobs/create", payload, JobFormDTO.class, 200);

            Job saved = jobRepository.findById(returned.jobId()).orElseThrow();
            assertThat(saved.getRecommendationType()).isEqualTo(RecommendationType.LETTER_AND_EVALUATION);
        }

        @Test
        void createJobClearsRecommendationTypeWhenNoReferencesRequired() {
            Job job = jobRepository.findAll().getFirst();
            JobFormDTO base = createJobFormDTO(job, "No References Position", null);
            JobFormDTO payload = new JobFormDTO(
                null,
                base.title(),
                base.researchArea(),
                base.subjectArea(),
                base.supervisingProfessor(),
                base.location(),
                base.startDate(),
                base.endDate(),
                base.workload(),
                base.contractDuration(),
                base.fundingType(),
                base.tvlGrade(),
                0,
                RecommendationType.EVALUATION_ONLY,
                base.jobDescriptionEN(),
                base.jobDescriptionDE(),
                JobState.DRAFT,
                null,
                base.suitableForDisabled(),
                base.startDateByArrangement(),
                null,
                null,
                null
            );

            JobFormDTO returned = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead("/api/jobs/create", payload, JobFormDTO.class, 200);

            Job saved = jobRepository.findById(returned.jobId()).orElseThrow();
            assertThat(saved.getRecommendationType()).isNull();
            assertThat(returned.recommendationType()).isNull();
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = "ROLE_APPLICANT")
        void createJobForbidden(String role) {
            JobFormDTO payload = new JobFormDTO(
                null,
                "Unauthorized",
                "Area",
                SubjectArea.COMPUTER_SCIENCE,
                professor.getUserId(),
                Campus.GARCHING,
                LocalDate.now(),
                LocalDate.now().plusMonths(1),
                20,
                6,
                FundingType.FULLY_FUNDED,
                null,
                0,
                null,
                "desc",
                "desc",
                JobState.DRAFT,
                null,
                true,
                false,
                null,
                null,
                null
            );
            MvcTestClient client = role != null ? api.with(JwtPostProcessors.jwtUser(applicantUser.getUserId(), role)) : api;
            client.postAndRead("/api/jobs/create", payload, JobFormDTO.class, 403);
        }
    }

    @Nested
    class UpdateJobTests {

        @Test
        void updateJobUpdatesCorrectly() {
            Job job = jobRepository.findAll().getFirst();

            JobFormDTO updatedPayload = new JobFormDTO(
                job.getJobId(),
                "Updated Title",
                "Updated Area",
                SubjectArea.DATA_SCIENCE,
                professor.getUserId(),
                Campus.GARCHING_HOCHBRUECK,
                LocalDate.of(2025, 12, 1),
                LocalDate.of(2026, 6, 30),
                30,
                6,
                FundingType.PARTIALLY_FUNDED,
                TvlGrade.E15,
                2,
                RecommendationType.EVALUATION_ONLY,
                "Updated Description",
                "Neue Beschreibung",
                JobState.DRAFT,
                null,
                true,
                false,
                null,
                null,
                null
            );

            JobFormDTO returnedJob = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .putAndRead("/api/jobs/update/" + job.getJobId(), updatedPayload, JobFormDTO.class, 200);

            assertThat(returnedJob).usingRecursiveComparison().isEqualTo(updatedPayload);
            Job updatedJob = jobRepository.findById(job.getJobId()).orElseThrow();

            assertThat(updatedJob.getTitle()).isEqualTo(updatedPayload.title());
            assertThat(updatedJob.getResearchArea()).isEqualTo(updatedPayload.researchArea());
            assertThat(updatedJob.getSubjectArea()).isEqualTo(updatedPayload.subjectArea());
            assertThat(updatedJob.getSupervisingProfessor().getUserId()).isEqualTo(updatedPayload.supervisingProfessor());
            assertThat(updatedJob.getLocation()).isEqualTo(updatedPayload.location());
            assertThat(updatedJob.getStartDate()).isEqualTo(updatedPayload.startDate());
            assertThat(updatedJob.getEndDate()).isEqualTo(updatedPayload.endDate());
            assertThat(updatedJob.getWorkload()).isEqualTo(updatedPayload.workload());
            assertThat(updatedJob.getContractDuration()).isEqualTo(updatedPayload.contractDuration());
            assertThat(updatedJob.getFundingType()).isEqualTo(updatedPayload.fundingType());
            assertThat(updatedJob.getTvlGrade()).isEqualTo(updatedPayload.tvlGrade());
            assertThat(updatedJob.getJobDescriptionEN()).isEqualTo(updatedPayload.jobDescriptionEN());
            assertThat(updatedJob.getJobDescriptionDE()).isEqualTo(updatedPayload.jobDescriptionDE());
            assertThat(updatedJob.getState()).isEqualTo(updatedPayload.state());
            assertThat(updatedJob.getRecommendationType()).isEqualTo(updatedPayload.recommendationType());
        }

        @Test
        void updateJobPreservesAndReturnsExistingAnalysisIssues() {
            Job job = jobRepository.findAll().getFirst();
            job.setAiScore(42);
            job.setComplianceIssues(
                List.of(
                    new ComplianceIssue(
                        "issue-1",
                        ComplianceCategory.TRANSPARENCY,
                        "text",
                        "article",
                        "explanation",
                        ComplianceAction.ADD,
                        "suggestion",
                        "en"
                    )
                )
            );
            job.setBiasedIssues(Set.of(new BiasedIssue("en", "leader", GenderCategory.NON_INCLUSIVE)));
            jobRepository.saveAndFlush(job);

            JobFormDTO updatedPayload = new JobFormDTO(
                job.getJobId(),
                "Updated Title",
                "Updated Area",
                SubjectArea.DATA_SCIENCE,
                professor.getUserId(),
                Campus.GARCHING_HOCHBRUECK,
                LocalDate.of(2025, 12, 1),
                LocalDate.of(2026, 6, 30),
                30,
                6,
                FundingType.PARTIALLY_FUNDED,
                TvlGrade.E15,
                null,
                null,
                "Updated Description",
                "Neue Beschreibung",
                JobState.DRAFT,
                null,
                true,
                null,
                null,
                null,
                null
            );

            JobFormDTO returnedJob = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .putAndRead("/api/jobs/update/" + job.getJobId(), updatedPayload, JobFormDTO.class, 200);

            assertThat(returnedJob.aiScore()).isEqualTo(42);
            assertThat(returnedJob.complianceIssues())
                .singleElement()
                .satisfies(issue -> {
                    assertThat(issue.id()).isEqualTo("issue-1");
                    assertThat(issue.language()).isEqualTo("en");
                });
            assertThat(returnedJob.biasedIssues())
                .singleElement()
                .satisfies(issue -> {
                    assertThat(issue.language()).isEqualTo("en");
                    assertThat(issue.word()).isEqualTo("leader");
                    assertThat(issue.type()).isEqualTo(GenderCategory.NON_INCLUSIVE);
                });
        }
    }

    @Nested
    class DeleteJobTests {

        @Test
        void deleteJobRemovesIt() {
            Job job = jobRepository.findAll().getFirst();
            assertThat(jobRepository.existsById(job.getJobId())).isTrue();

            api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .deleteAndRead("/api/jobs/" + job.getJobId(), null, Void.class, 204);

            assertThat(jobRepository.existsById(job.getJobId())).isFalse();
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = "ROLE_APPLICANT")
        void deleteJobForbidden(String role) {
            Job job = jobRepository.findAll().getFirst();
            MvcTestClient client = role != null ? api.with(JwtPostProcessors.jwtUser(applicantUser.getUserId(), role)) : api;
            client.deleteAndRead("/api/jobs/" + job.getJobId(), null, Void.class, 403);
        }
    }

    @Nested
    class ChangeJobStateTests {

        @Test
        void changeJobStateUpdatesIt() {
            Job job = jobRepository.findAll().getFirst();
            assertThat(job.getState()).isEqualTo(JobState.PUBLISHED);

            JobFormDTO returnedJob = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .putAndRead(
                    "/api/jobs/changeState/" + job.getJobId() + "?jobState=CLOSED&shouldRejectRemainingApplications=true",
                    null,
                    JobFormDTO.class,
                    200
                );

            assertThat(returnedJob.jobId()).isEqualTo(job.getJobId());

            Job updatedJob = jobRepository.findById(job.getJobId()).orElseThrow();
            assertThat(updatedJob.getState()).isEqualTo(JobState.CLOSED);
        }
    }

    @Nested
    class GetJobsForCurrentResearchGroupTests {

        @Test
        void getJobsForCurrentResearchGroupReturnsJobsForResearchGroup() {
            PageResponse<CreatedJobDTO> page = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead("/api/jobs/research-group", Map.of("pageNumber", "0", "pageSize", "10"), new TypeReference<>() {}, 200);
            assertThat(page.totalElements()).isEqualTo(2);
        }
    }

    @Nested
    class GetAllJobsTests {

        @Test
        void shouldReturnAllJobsForAdmin() {
            UUID adminUserId = UUID.randomUUID();
            PageResponse<AdminCreatedJobDTO> page = api
                .with(JwtPostProcessors.jwtUser(adminUserId, "ROLE_ADMIN"))
                .getAndRead("/api/jobs/all", Map.of("pageNumber", "0", "pageSize", "10"), new TypeReference<>() {}, 200);

            assertThat(page.totalElements()).isEqualTo(2);
            assertThat(page.content()).hasSize(2);
        }

        @Test
        void shouldRejectProfessorOnAdminEndpoint() {
            api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead("/api/jobs/all", Map.of("pageNumber", "0", "pageSize", "10"), new TypeReference<>() {}, 403);
        }
    }

    @Nested
    class GetJobByIdTests {

        @Test
        void getJobByIdReturnsCorrectJob() {
            Job job = jobRepository.findAll().getFirst();

            JobDTO returnedJob = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead("/api/jobs/" + job.getJobId(), null, JobDTO.class, 200);

            assertThat(returnedJob.jobId()).isEqualTo(job.getJobId());
            assertThat(returnedJob.title()).isEqualTo(job.getTitle());
            assertThat(returnedJob.researchArea()).isEqualTo(job.getResearchArea());
            assertThat(returnedJob.subjectArea()).isEqualTo(job.getSubjectArea());
            assertThat(returnedJob.supervisingProfessor()).isEqualTo(job.getSupervisingProfessor().getUserId());
            assertThat(returnedJob.location()).isEqualTo(job.getLocation());
            assertThat(returnedJob.startDate()).isEqualTo(job.getStartDate());
            assertThat(returnedJob.endDate()).isEqualTo(job.getEndDate());
            assertThat(returnedJob.workload()).isEqualTo(job.getWorkload());
            assertThat(returnedJob.contractDuration()).isEqualTo(job.getContractDuration());
            assertThat(returnedJob.fundingType()).isEqualTo(job.getFundingType());
            assertThat(returnedJob.tvlGrade()).isEqualTo(job.getTvlGrade());
            assertThat(returnedJob.jobDescriptionEN()).isEqualTo(job.getJobDescriptionEN());
            assertThat(returnedJob.jobDescriptionDE()).isEqualTo(job.getJobDescriptionDE());
            assertThat(returnedJob.state()).isEqualTo(job.getState());
        }
    }

    @Nested
    class GetJobDetailsTests {

        @Test
        void getJobDetailsReturnsCorrectJobDetails() {
            Job job = jobRepository.findAll().getFirst();

            JobDetailDTO returnedJob = api.getAndRead("/api/jobs/detail/" + job.getJobId(), null, JobDetailDTO.class, 200);

            assertThat(returnedJob.jobId()).isEqualTo(job.getJobId());
            assertThat(returnedJob.supervisingProfessorName()).isEqualTo(
                job.getSupervisingProfessor().getFirstName() + " " + job.getSupervisingProfessor().getLastName()
            );
            assertThat(returnedJob.title()).isEqualTo(job.getTitle());
            assertThat(returnedJob.subjectArea()).isEqualTo(job.getSubjectArea());
            assertThat(returnedJob.researchArea()).isEqualTo(job.getResearchArea());
            assertThat(returnedJob.location().getEnglishValue()).isEqualTo("Garching");
            assertThat(returnedJob.workload()).isEqualTo(job.getWorkload());
            assertThat(returnedJob.contractDuration()).isEqualTo(job.getContractDuration());
            assertThat(returnedJob.fundingType()).isEqualTo(job.getFundingType());
            assertThat(returnedJob.tvlGrade()).isEqualTo(job.getTvlGrade());
            assertThat(returnedJob.jobDescriptionEN()).isEqualTo(job.getJobDescriptionEN());
            assertThat(returnedJob.jobDescriptionDE()).isEqualTo(job.getJobDescriptionDE());
            assertThat(returnedJob.startDate()).isEqualTo(job.getStartDate());
            assertThat(returnedJob.endDate()).isEqualTo(job.getEndDate());
            assertThat(returnedJob.createdAt()).isEqualTo(job.getCreatedAt());
            assertThat(returnedJob.lastModifiedAt()).isEqualTo(job.getLastModifiedAt());
            assertThat(returnedJob.state()).isEqualTo(job.getState());

            assertThat(returnedJob.researchGroup()).isNotNull();
            assertThat(returnedJob.researchGroup().researchGroupId()).isEqualTo(job.getResearchGroup().getResearchGroupId());
            assertThat(returnedJob.researchGroup().name()).isEqualTo(job.getResearchGroup().getName());
            assertThat(returnedJob.researchGroup().description()).isEqualTo(job.getResearchGroup().getDescription());
            assertThat(returnedJob.researchGroup().email()).isEqualTo(job.getResearchGroup().getEmail());
            assertThat(returnedJob.researchGroup().website()).isEqualTo(job.getResearchGroup().getWebsite());
            assertThat(returnedJob.researchGroup().street()).isEqualTo(job.getResearchGroup().getStreet());
            assertThat(returnedJob.researchGroup().postalCode()).isEqualTo(job.getResearchGroup().getPostalCode());
            assertThat(returnedJob.researchGroup().city()).isEqualTo(job.getResearchGroup().getCity());
            assertThat(returnedJob.researchGroup().departmentName()).isEqualTo(job.getResearchGroup().getDepartment().getName());
        }
    }

    /**
     * Job banners and default banners are reusable library images, so replacing or removing them on a job must never
     * delete them.
     */
    @Nested
    class UpdateJobImageHandlingTests {

        @Test
        void updateJobReplacingImageCallsReplaceImage() {
            Image jobBanner1 = imageRepository.save(ImageTestData.newJobBanner(professor, researchGroup));
            Job job = jobRepository.findAll().getFirst();
            job.setImage(jobBanner1);
            jobRepository.save(job);

            Image jobBanner2 = imageRepository.save(ImageTestData.newJobBanner(professor, researchGroup));

            JobFormDTO updatedPayload = createJobFormDTO(job, jobBanner2.getImageId());

            JobFormDTO result = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .putAndRead("/api/jobs/update/" + job.getJobId(), updatedPayload, JobFormDTO.class, 200);

            assertThat(imageRepository.findById(jobBanner1.getImageId())).isPresent();
            assertThat(imageRepository.findById(jobBanner2.getImageId())).isPresent();
            assertThat(result.imageId()).isEqualTo(jobBanner2.getImageId());
        }

        @Test
        void updateJobRemovingImageDoesNotDeleteReusableLibraryImage() {
            Image jobBanner = imageRepository.save(ImageTestData.newJobBanner(professor, researchGroup));
            Job job = jobRepository.findAll().getFirst();
            job.setImage(jobBanner);
            jobRepository.save(job);

            JobFormDTO updatedPayload = createJobFormDTO(job, null);

            JobFormDTO result = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .putAndRead("/api/jobs/update/" + job.getJobId(), updatedPayload, JobFormDTO.class, 200);

            assertThat(imageRepository.findById(jobBanner.getImageId())).isPresent();
            assertThat(result.imageId()).isNull();
        }

        @Test
        void updateJobWithDefaultJobBannerDoesNotDeleteOldImage() {
            User adminUser = UserTestData.newUserAll(UUID.randomUUID(), "admin@tum.de", "Admin", "User");
            adminUser = userRepository.save(adminUser);

            Image defaultBanner = imageRepository.save(ImageTestData.newDefaultJobBanner(adminUser, researchGroup.getDepartment()));
            Job job = jobRepository.findAll().getFirst();
            job.setImage(defaultBanner);
            jobRepository.save(job);

            Image newDefaultBanner = imageRepository.save(ImageTestData.newDefaultJobBanner(adminUser, researchGroup.getDepartment()));

            JobFormDTO updatedPayload = createJobFormDTO(job, newDefaultBanner.getImageId());

            api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .putAndRead("/api/jobs/update/" + job.getJobId(), updatedPayload, JobFormDTO.class, 200);

            assertThat(imageRepository.findById(defaultBanner.getImageId())).isPresent();
            assertThat(imageRepository.findById(newDefaultBanner.getImageId())).isPresent();
        }
    }

    @Nested
    class JobOwnershipTests {

        @Test
        void shouldReturnForbiddenWhenSupervisorIsNoProfessorOfTheGroup() {
            User employee = UserTestData.savedEmployee(userRepository, researchGroup);
            Job job = jobInState(JobState.DRAFT);
            JobFormDTO payload = createJobFormDTO(job, "Title", null, employee.getUserId(), JobState.DRAFT);

            api
                .with(JwtPostProcessors.jwtUser(employee.getUserId(), "ROLE_EMPLOYEE"))
                .postAndRead("/api/jobs/create", payload, Void.class, 403);
            api
                .with(JwtPostProcessors.jwtUser(employee.getUserId(), "ROLE_EMPLOYEE"))
                .putAndRead("/api/jobs/update/" + job.getJobId(), payload, Void.class, 403);
        }

        @Test
        void shouldKeepTheGroupOfTheJobWhenAnotherGroupIsActive() {
            ResearchGroup otherGroup = savedOtherGroup();
            User member = UserTestData.savedEmployee(userRepository, otherGroup);
            UserTestData.savedMembership(userResearchGroupRoleRepository, member, researchGroup, UserRole.EMPLOYEE);
            Job job = jobInState(JobState.DRAFT);

            api
                .with(request -> {
                    request.addHeader("X-Active-Research-Group-Id", otherGroup.getResearchGroupId().toString());
                    return JwtPostProcessors.jwtUser(member.getUserId(), "ROLE_EMPLOYEE").postProcessRequest(request);
                })
                .putAndRead("/api/jobs/update/" + job.getJobId(), createJobFormDTO(job, null), JobFormDTO.class, 200);

            Job updated = jobRepository.findById(job.getJobId()).orElseThrow();
            assertThat(updated.getResearchGroup().getResearchGroupId()).isEqualTo(researchGroup.getResearchGroupId());
        }

        @ParameterizedTest
        @CsvSource({ "PUBLISHED, CLOSED", "DRAFT, APPLICANT_FOUND", "CLOSED, DRAFT", "APPLICANT_FOUND, PUBLISHED" })
        void shouldRejectUpdateWhenStateIsNotReachedThroughTheForm(JobState oldState, JobState newState) {
            Job job = jobInState(oldState);

            api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .putAndRead(
                    "/api/jobs/update/" + job.getJobId(),
                    createJobFormDTO(job, "Title", null, professor.getUserId(), newState),
                    Void.class,
                    400
                );

            assertThat(jobRepository.findById(job.getJobId()).orElseThrow().getState()).isEqualTo(oldState);
        }

        @ParameterizedTest
        @CsvSource({ "CLOSED, PUBLISHED", "PUBLISHED, DRAFT", "DRAFT, PUBLISHED", "DRAFT, CLOSED" })
        void shouldRejectStateChangeWhenTransitionIsNotAllowed(JobState oldState, JobState newState) {
            Job job = jobInState(oldState);

            api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .putAndRead("/api/jobs/changeState/" + job.getJobId() + "?jobState=" + newState, null, Void.class, 400);

            assertThat(jobRepository.findById(job.getJobId()).orElseThrow().getState()).isEqualTo(oldState);
        }

        @Test
        void shouldReopenJobWhenAdminAsks() {
            User admin = UserTestData.saveAdmin(userRepository);
            Job job = jobInState(JobState.CLOSED);

            api
                .with(JwtPostProcessors.jwtUser(admin.getUserId(), "ROLE_ADMIN"))
                .putAndRead("/api/jobs/changeState/" + job.getJobId() + "?jobState=PUBLISHED", null, JobFormDTO.class, 200);

            assertThat(jobRepository.findById(job.getJobId()).orElseThrow().getState()).isEqualTo(JobState.PUBLISHED);
        }

        @Test
        void shouldRejectJobWhenTitleContainsMarkup() {
            Job job = jobInState(JobState.DRAFT);

            api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .putAndRead("/api/jobs/update/" + job.getJobId(), createJobFormDTO(job, "<b>Title</b>", null), Void.class, 400);
        }

        @ParameterizedTest
        @EnumSource(value = JobState.class, names = "PUBLISHED", mode = EnumSource.Mode.EXCLUDE)
        void shouldHideJobDetailsWhenJobIsNotPublished(JobState state) {
            Job job = jobInState(state);
            String url = "/api/jobs/detail/" + job.getJobId();
            User otherProfessor = UserTestData.savedProfessor(userRepository, savedOtherGroup());

            api.withoutPostProcessors().getAndRead(url, null, Void.class, 404);
            api.with(JwtPostProcessors.jwtUser(otherProfessor.getUserId(), "ROLE_PROFESSOR")).getAndRead(url, null, Void.class, 404);
            JobDetailDTO details = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead(url, null, JobDetailDTO.class, 200);

            assertThat(details.state()).isEqualTo(state);
        }

        @Test
        void shouldReturnForbiddenWhenImageBelongsToOtherGroupOrPerson() {
            User otherProfessor = UserTestData.savedProfessor(userRepository, savedOtherGroup());
            Image foreignBanner = imageRepository.save(ImageTestData.newJobBanner(otherProfessor, savedOtherGroup()));
            Image profilePicture = imageRepository.save(ImageTestData.newProfilePicture(otherProfessor));
            Job job = jobInState(JobState.DRAFT);

            for (Image image : List.of(foreignBanner, profilePicture)) {
                api
                    .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                    .putAndRead("/api/jobs/update/" + job.getJobId(), createJobFormDTO(job, image.getImageId()), Void.class, 403);
            }
        }

        @Test
        void shouldKeepLibraryBannerWhenJobIsDeleted() {
            Image banner = imageRepository.save(ImageTestData.newJobBanner(professor, researchGroup));
            Job job = jobInState(JobState.DRAFT);
            job.setImage(banner);
            jobRepository.save(job);

            api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .deleteAndRead("/api/jobs/" + job.getJobId(), null, Void.class, 204);

            assertThat(imageRepository.findById(banner.getImageId())).isPresent();
        }
    }
}
