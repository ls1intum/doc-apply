package de.tum.cit.aet.application.web.rest;

import static org.assertj.core.api.Assertions.assertThat;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.application.constants.ApplicationState;
import de.tum.cit.aet.application.domain.Application;
import de.tum.cit.aet.application.domain.dto.AdminApplicationOverviewDTO;
import de.tum.cit.aet.application.domain.dto.ApplicationDetailDTO;
import de.tum.cit.aet.application.domain.dto.ApplicationDocumentIdsDTO;
import de.tum.cit.aet.application.domain.dto.ApplicationForApplicantDTO;
import de.tum.cit.aet.application.domain.dto.ApplicationOverviewDTO;
import de.tum.cit.aet.application.domain.dto.DocumentInformationHolderDTO;
import de.tum.cit.aet.application.domain.dto.UpdateApplicationDTO;
import de.tum.cit.aet.application.repository.ApplicationRepository;
import de.tum.cit.aet.core.constants.DocumentType;
import de.tum.cit.aet.core.documents.domain.ApplicantDocument;
import de.tum.cit.aet.core.documents.domain.ApplicationDocument;
import de.tum.cit.aet.core.documents.domain.Document;
import de.tum.cit.aet.core.documents.repository.DocumentRepository;
import de.tum.cit.aet.job.constants.JobState;
import de.tum.cit.aet.job.domain.Job;
import de.tum.cit.aet.job.repository.JobRepository;
import de.tum.cit.aet.reference.constants.AcquaintanceDepth;
import de.tum.cit.aet.reference.constants.AcquaintanceDuration;
import de.tum.cit.aet.reference.constants.OverallRecommendation;
import de.tum.cit.aet.reference.constants.PeerRating;
import de.tum.cit.aet.reference.constants.RefereeRelationship;
import de.tum.cit.aet.reference.constants.ReferenceRequestStatus;
import de.tum.cit.aet.reference.domain.ReferenceRequest;
import de.tum.cit.aet.reference.repository.ReferenceRequestRepository;
import de.tum.cit.aet.usermanagement.domain.Applicant;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.dto.ApplicantDTO;
import de.tum.cit.aet.usermanagement.repository.ApplicantRepository;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.MvcTestClient;
import de.tum.cit.aet.utility.PageResponse;
import de.tum.cit.aet.utility.security.JwtPostProcessors;
import de.tum.cit.aet.utility.testdata.ApplicantTestData;
import de.tum.cit.aet.utility.testdata.ApplicationTestData;
import de.tum.cit.aet.utility.testdata.DocumentTestData;
import de.tum.cit.aet.utility.testdata.JobTestData;
import de.tum.cit.aet.utility.testdata.ReferenceRequestTestData;
import de.tum.cit.aet.utility.testdata.ResearchGroupTestData;
import de.tum.cit.aet.utility.testdata.UserTestData;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import tools.jackson.core.type.TypeReference;

class ApplicationResourceTest extends AbstractResourceTest {

    @Autowired
    ApplicationRepository applicationRepository;

    @Autowired
    JobRepository jobRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    ApplicantRepository applicantRepository;

    @Autowired
    ResearchGroupRepository researchGroupRepository;

    @Autowired
    ReferenceRequestRepository referenceRequestRepository;

    @Autowired
    DocumentRepository documentRepository;

    @Autowired
    DatabaseCleaner databaseCleaner;

    @Autowired
    MvcTestClient api;

    @Value("${aet.storage.root}")
    private String storageRootConfig;

    ResearchGroup researchGroup;
    User professor;
    Applicant applicant;
    Job publishedJob;

    @BeforeEach
    void setup() {
        databaseCleaner.clean();

        researchGroup = ResearchGroupTestData.saved(researchGroupRepository);

        professor = UserTestData.savedProfessor(userRepository, researchGroup);

        applicant = ApplicantTestData.savedWithNewUser(applicantRepository, userRepository);

        publishedJob = JobTestData.saved(
            jobRepository,
            professor,
            researchGroup,
            "AI Engineer Position",
            JobState.PUBLISHED,
            LocalDate.of(2025, 9, 1)
        );
    }

    @Nested
    class GetApplicationByIdTests {

        @Test
        void getApplicationByIdReturnsApplication() {
            Application application = ApplicationTestData.savedAll(
                applicationRepository,
                publishedJob,
                applicant,
                ApplicationState.SENT,
                LocalDate.of(2025, 9, 15),
                "Building web applications",
                "Java, Spring, React",
                "Eager to contribute to research"
            );

            ApplicationForApplicantDTO returnedApp = api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .getAndRead("/api/applications/" + application.getApplicationId(), null, ApplicationForApplicantDTO.class, 200);

            assertThat(returnedApp.applicationId()).isEqualTo(application.getApplicationId());
            assertThat(returnedApp.applicationState()).isEqualTo(ApplicationState.SENT);
            assertThat(returnedApp.desiredDate()).isEqualTo(LocalDate.of(2025, 9, 15));
            assertThat(returnedApp.projects()).isEqualTo("Building web applications");
            assertThat(returnedApp.specialSkills()).isEqualTo("Java, Spring, React");
            assertThat(returnedApp.motivation()).isEqualTo("Eager to contribute to research");
            assertThat(returnedApp.job().jobId()).isEqualTo(publishedJob.getJobId());
        }

        @Test
        void shouldSanitizeRichTextWhenStoredValueContainsMarkup() {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SAVED);
            application.setMotivation("<p>Motivated</p><script>alert(1)</script>");
            applicationRepository.saveAndFlush(application);

            ApplicationForApplicantDTO returned = api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .getAndRead("/api/applications/" + application.getApplicationId(), null, ApplicationForApplicantDTO.class, 200);

            assertThat(returned.motivation()).isEqualTo("<p>Motivated</p>");
        }

        @Test
        void getApplicationByIdWithoutAuthReturnsForbidden() {
            Application application = ApplicationTestData.savedSent(applicationRepository, publishedJob, applicant);
            Void response = api.getAndRead("/api/applications/" + application.getApplicationId(), null, Void.class, 403);
            assertThat(response).isNull();
        }
    }

    @Nested
    class DraftVisibilityTests {

        @ParameterizedTest
        @EnumSource(value = ApplicationState.class, names = { "SAVED", "JOB_CLOSED_DRAFT" })
        void shouldHideDraftApplicationFromProfessorOfGroup(ApplicationState draftState) {
            Application draft = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, draftState);

            api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead("/api/applications/" + draft.getApplicationId(), null, Void.class, 403);
            api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead("/api/applications/getDocumentIds/" + draft.getApplicationId(), null, Void.class, 403);
        }

        @Test
        void shouldHideDraftApplicationDocumentFromEmployeeOfGroup() {
            User employee = UserTestData.savedEmployee(userRepository, researchGroup);
            Application draft = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SAVED);
            Document cv = DocumentTestData.savedMockDocument(
                documentRepository,
                applicant.getUser(),
                draft,
                null,
                DocumentType.CV,
                "draft-cv.pdf"
            );

            api
                .with(JwtPostProcessors.jwtUser(employee.getUserId(), "ROLE_EMPLOYEE"))
                .getAndRead("/api/documents/" + cv.getDocumentId(), null, Void.class, 403);
        }

        @Test
        void shouldShowDraftToItsApplicantWhenTheyAreAlsoEmployee() {
            User employee = UserTestData.savedEmployee(userRepository, researchGroup);
            Applicant employedApplicant = ApplicantTestData.savedWithExistingUser(applicantRepository, employee);
            Application draft = ApplicationTestData.saved(applicationRepository, publishedJob, employedApplicant, ApplicationState.SAVED);

            ApplicationForApplicantDTO returned = api
                .with(JwtPostProcessors.jwtUser(employee.getUserId(), "ROLE_EMPLOYEE"))
                .getAndRead("/api/applications/" + draft.getApplicationId(), null, ApplicationForApplicantDTO.class, 200);

            assertThat(returned.applicationId()).isEqualTo(draft.getApplicationId());
        }

        @Test
        void shouldShowSubmittedApplicationToProfessorOfGroup() {
            Application sent = ApplicationTestData.savedSent(applicationRepository, publishedJob, applicant);

            ApplicationForApplicantDTO returned = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead("/api/applications/" + sent.getApplicationId(), null, ApplicationForApplicantDTO.class, 200);

            assertThat(returned.applicationId()).isEqualTo(sent.getApplicationId());
        }
    }

    @Nested
    class CreateApplicationTests {

        @Test
        void createApplicationPersistsAndReturnsIt() {
            long countBefore = applicationRepository.count();

            ApplicationForApplicantDTO returnedApp = api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .postAndRead("/api/applications/create/" + publishedJob.getJobId(), null, ApplicationForApplicantDTO.class, 200);

            assertThat(returnedApp.applicationId()).isNotNull();
            assertThat(returnedApp.applicationState()).isEqualTo(ApplicationState.SAVED);
            assertThat(returnedApp.job().jobId()).isEqualTo(publishedJob.getJobId());
            assertThat(applicationRepository.count()).isEqualTo(countBefore + 1);

            Application saved = applicationRepository.findById(returnedApp.applicationId()).orElseThrow();
            assertThat(saved.getJob().getJobId()).isEqualTo(publishedJob.getJobId());
            assertThat(saved.getApplicant().getUserId()).isEqualTo(applicant.getUserId());
            assertThat(saved.getState()).isEqualTo(ApplicationState.SAVED);
        }

        @ParameterizedTest
        @CsvSource({ "DRAFT,1", "CLOSED,1", "APPLICANT_FOUND,1", "PUBLISHED,-1" })
        void shouldRejectApplicationWhenJobIsNotOpen(JobState state, int daysUntilDeadline) {
            publishedJob.setState(state);
            publishedJob.setEndDate(LocalDate.now().plusDays(daysUntilDeadline));
            jobRepository.saveAndFlush(publishedJob);

            api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .postAndRead("/api/applications/create/" + publishedJob.getJobId(), null, Void.class, 400);

            assertThat(applicationRepository.count()).isZero();
        }

        @Test
        void shouldCopyDegreeStatusFromProfileWhenCreatingApplication() {
            applicant.setNoMasterDegree(true);
            applicant.setDegreeStatusExplanation("Finishing my Master's thesis in March");
            applicantRepository.save(applicant);

            ApplicationForApplicantDTO returnedApp = api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .postAndRead("/api/applications/create/" + publishedJob.getJobId(), null, ApplicationForApplicantDTO.class, 200);

            assertThat(returnedApp.applicant().noMasterDegree()).isTrue();
            assertThat(returnedApp.applicant().noBachelorDegree()).isFalse();
            assertThat(returnedApp.applicant().degreeStatusExplanation()).isEqualTo("Finishing my Master's thesis in March");

            Application saved = applicationRepository.findById(returnedApp.applicationId()).orElseThrow();
            assertThat(saved.isApplicantNoMasterDegree()).isTrue();
            assertThat(saved.getApplicantDegreeStatusExplanation()).isEqualTo("Finishing my Master's thesis in March");
        }

        @Test
        void createApplicationPrefillsDocumentsFromApplicantProfile() throws Exception {
            Document cvDoc = createApplicantProfileDocument("/testdocs/test-doc1.pdf", "cv.pdf", DocumentType.CV);
            Document referenceDoc = createApplicantProfileDocument("/testdocs/test-doc2.pdf", "reference.pdf", DocumentType.REFERENCE);
            Document bachelorDoc = createApplicantProfileDocument(
                "/testdocs/test-doc3.pdf",
                "bachelor_transcript.pdf",
                DocumentType.BACHELOR_TRANSCRIPT
            );

            ApplicationForApplicantDTO returnedApp = api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .postAndRead("/api/applications/create/" + publishedJob.getJobId(), null, ApplicationForApplicantDTO.class, 200);

            assertThat(returnedApp.applicationId()).isNotNull();

            Application createdApplication = applicationRepository.findById(returnedApp.applicationId()).orElseThrow();
            assertApplicationHasDocumentPathForType(createdApplication, DocumentType.CV, cvDoc.getPath());
            assertApplicationHasDocumentPathForType(createdApplication, DocumentType.REFERENCE, referenceDoc.getPath());
            assertApplicationHasDocumentPathForType(createdApplication, DocumentType.BACHELOR_TRANSCRIPT, bachelorDoc.getPath());

            assertThat(documentRepository.findApplicantDocumentsByType(applicant.getUserId(), DocumentType.CV)).hasSize(1);
        }

        private Document createApplicantProfileDocument(String sourcePath, String filename, DocumentType documentType) throws Exception {
            return DocumentTestData.savedDocumentWithFile(
                storageRootConfig,
                documentRepository,
                applicant.getUser(),
                null,
                applicant,
                sourcePath,
                filename,
                documentType,
                filename
            );
        }

        private void assertApplicationHasDocumentPathForType(Application application, DocumentType documentType, String expectedPath) {
            Set<ApplicationDocument> documents = documentRepository.findApplicationDocumentsByType(
                application.getApplicationId(),
                documentType
            );
            assertThat(documents).hasSize(1);
            assertThat(documents.iterator().next().getPath()).isEqualTo(expectedPath);
        }
    }

    @Nested
    class UpdateApplicationTests {

        @Test
        void updateApplicationUpdatesCorrectly() {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SAVED);

            UpdateApplicationDTO updatePayload = new UpdateApplicationDTO(
                application.getApplicationId(),
                ApplicantDTO.getFromEntity(applicant),
                LocalDate.of(2025, 12, 1),
                true,
                "Updated projects description",
                "Java, Kotlin, Spring Boot",
                "I want to update my motivation",
                false
            );

            ApplicationForApplicantDTO returnedApp = api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .putAndRead("/api/applications", updatePayload, ApplicationForApplicantDTO.class, 200);

            assertThat(returnedApp.applicationId()).isEqualTo(application.getApplicationId());
            assertThat(returnedApp.desiredDate()).isEqualTo(LocalDate.of(2025, 12, 1));
            assertThat(returnedApp.projects()).isEqualTo("Updated projects description");
            assertThat(returnedApp.specialSkills()).isEqualTo("Java, Kotlin, Spring Boot");
            assertThat(returnedApp.motivation()).isEqualTo("I want to update my motivation");

            Application updated = applicationRepository.findById(application.getApplicationId()).orElseThrow();
            assertThat(updated.getDesiredStartDate()).isEqualTo(LocalDate.of(2025, 12, 1));
            assertThat(updated.getProjects()).isEqualTo("Updated projects description");
            assertThat(updated.getSpecialSkills()).isEqualTo("Java, Kotlin, Spring Boot");
            assertThat(updated.getMotivation()).isEqualTo("I want to update my motivation");
            assertThat(updated.isReferenceLettersConfidential()).isFalse();
        }

        @Test
        void sendingApplicationReplacesOldApplicantDocuments() throws Exception {
            // 1) Create a profile CV that sending the application should replace
            Document existingProfileCv = DocumentTestData.savedMockDocument(
                documentRepository,
                professor,
                null,
                applicant,
                DocumentType.CV,
                "profile_cv_old.pdf"
            );

            // 2) Create an application with a different CV and confirm the pre-conditions
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SAVED);
            Document appCv = DocumentTestData.savedMockDocument(
                documentRepository,
                professor,
                application,
                null,
                DocumentType.CV,
                "application_cv_new.pdf"
            );

            assertThat(documentRepository.findApplicantDocumentsByType(applicant.getUserId(), DocumentType.CV)).hasSize(1);

            // 3) Send the application
            UpdateApplicationDTO updatePayload = new UpdateApplicationDTO(
                application.getApplicationId(),
                ApplicantDTO.getFromEntity(applicant),
                null,
                true,
                null,
                null,
                null,
                true
            );

            api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .putAndRead("/api/applications", updatePayload, ApplicationForApplicantDTO.class, 200);

            // 4) The profile keeps only the application's CV, and the old profile CV is gone
            Set<ApplicantDocument> applicantCvs = documentRepository.findApplicantDocumentsByType(applicant.getUserId(), DocumentType.CV);
            assertThat(applicantCvs).hasSize(1);
            assertThat(applicantCvs.iterator().next().getPath()).isEqualTo(appCv.getPath());
            assertThat(documentRepository.existsById(existingProfileCv.getDocumentId())).isFalse();
        }

        @ParameterizedTest
        @MethodSource("de.tum.cit.aet.application.web.rest.ApplicationResourceTest#invalidDegreeStatusExplanations")
        void shouldRejectSubmissionWhenDegreeStatusExplanationIsMissingOrTooLong(String explanation) {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SAVED);

            Void response = api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .putAndRead("/api/applications", submissionWithDegreeStatus(application, true, true, false, explanation), Void.class, 400);

            assertThat(response).isNull();
            assertThat(applicationRepository.findById(application.getApplicationId()).orElseThrow().getState()).isEqualTo(
                ApplicationState.SAVED
            );
        }

        @ParameterizedTest
        @CsvSource({ "SENT,true", "SENT,false", "IN_REVIEW,false", "REJECTED,true", "JOB_CLOSED_DRAFT,true" })
        void shouldRejectUpdateWhenApplicationIsNoOpenDraft(ApplicationState current, boolean submit) {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, current);
            String motivation = application.getMotivation();

            putUpdate(application, submit, "Changed later", true, 400);

            Application unchanged = applicationRepository.findById(application.getApplicationId()).orElseThrow();
            assertThat(unchanged.getState()).isEqualTo(current);
            assertThat(unchanged.getMotivation()).isEqualTo(motivation);
        }

        @Test
        void shouldRejectSubmissionWhenDeadlineHasPassed() {
            publishedJob.setEndDate(LocalDate.now().minusDays(1));
            jobRepository.saveAndFlush(publishedJob);
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SAVED);

            putUpdate(application, true, null, true, 400);
        }

        @Test
        void shouldRejectUpdateWhenSubmitDecisionIsMissing() {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SAVED);

            putUpdate(application, null, null, true, 400);
        }

        @Test
        void shouldKeepReferenceLettersConfidentialWhenRefereeWasAlreadyInvited() {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SAVED);
            putUpdate(application, false, null, false, 200);
            putUpdate(application, false, null, true, 200);
            ReferenceRequest invited = ReferenceRequestTestData.newReferenceRequest(application, "ada@example.com");
            invited.setTokenHash("invited");
            referenceRequestRepository.saveAndFlush(invited);

            putUpdate(application, false, null, false, 400);

            assertThat(
                applicationRepository.findById(application.getApplicationId()).orElseThrow().isReferenceLettersConfidential()
            ).isTrue();
        }

        private void putUpdate(Application application, Boolean submit, String motivation, boolean confidential, int expectedStatus) {
            UpdateApplicationDTO payload = new UpdateApplicationDTO(
                application.getApplicationId(),
                ApplicantDTO.getFromEntity(applicant),
                null,
                submit,
                null,
                null,
                motivation,
                confidential
            );
            api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .putAndRead("/api/applications", payload, Void.class, expectedStatus);
        }

        @Test
        void shouldSaveDraftWhenABoxIsTickedWithoutExplanation() {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SAVED);

            api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .putAndRead(
                    "/api/applications",
                    submissionWithDegreeStatus(application, false, false, true, null),
                    ApplicationForApplicantDTO.class,
                    200
                );

            Application updated = applicationRepository.findById(application.getApplicationId()).orElseThrow();
            assertThat(updated.isApplicantNoMasterDegree()).isTrue();
            assertThat(updated.getApplicantDegreeStatusExplanation()).isNull();
        }

        @Test
        void shouldStoreDegreeStatusAndSyncItToProfileWhenSubmittingWithExplanation() {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SAVED);

            ApplicationForApplicantDTO returnedApp = api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .putAndRead(
                    "/api/applications",
                    submissionWithDegreeStatus(application, true, true, true, "I studied in a five-year diploma program"),
                    ApplicationForApplicantDTO.class,
                    200
                );

            assertThat(returnedApp.applicant().noBachelorDegree()).isTrue();
            assertThat(returnedApp.applicant().noMasterDegree()).isTrue();

            Application updated = applicationRepository.findById(application.getApplicationId()).orElseThrow();
            assertThat(updated.isApplicantNoBachelorDegree()).isTrue();
            assertThat(updated.isApplicantNoMasterDegree()).isTrue();
            assertThat(updated.getApplicantDegreeStatusExplanation()).isEqualTo("I studied in a five-year diploma program");
            assertThat(updated.getApplicantBachelorDegreeName()).isEqualTo(applicant.getBachelorDegreeName());

            Applicant profile = applicantRepository.findById(applicant.getUserId()).orElseThrow();
            assertThat(profile.isNoBachelorDegree()).isTrue();
            assertThat(profile.isNoMasterDegree()).isTrue();
            assertThat(profile.getDegreeStatusExplanation()).isEqualTo("I studied in a five-year diploma program");
        }
    }

    @Nested
    class DeleteApplicationTests {

        @Test
        void deleteApplicationRemovesIt() throws Exception {
            Application application = ApplicationTestData.savedSent(applicationRepository, publishedJob, applicant);
            Document doc = DocumentTestData.savedDocumentWithFile(
                storageRootConfig,
                documentRepository,
                applicant.getUser(),
                application,
                null,
                "/testdocs/test-doc1.pdf",
                "delete-app-test-cv.pdf",
                DocumentType.CV,
                "delete-app-test-cv.pdf"
            );
            assertThat(Path.of(doc.getPath())).exists();
            assertThat(applicationRepository.existsById(application.getApplicationId())).isTrue();
            assertThat(documentRepository.existsById(doc.getDocumentId())).isTrue();

            api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .deleteAndRead("/api/applications/" + application.getApplicationId(), null, Void.class, 204);

            assertThat(applicationRepository.existsById(application.getApplicationId())).isFalse();
            assertThat(documentRepository.existsById(doc.getDocumentId())).isFalse();
            assertThat(Path.of(doc.getPath())).doesNotExist();
        }

        @Test
        void shouldRejectDeletionWhenApplicationIsUnderReview() {
            Application application = ApplicationTestData.savedInReview(applicationRepository, publishedJob, applicant);

            api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .deleteAndRead("/api/applications/" + application.getApplicationId(), null, Void.class, 400);

            assertThat(applicationRepository.existsById(application.getApplicationId())).isTrue();
        }
    }

    @Nested
    class WithdrawApplicationTests {

        @Test
        void withdrawApplicationRevertsToDraft() {
            Application application = ApplicationTestData.savedSent(applicationRepository, publishedJob, applicant);
            assertThat(application.getState()).isEqualTo(ApplicationState.SENT);

            api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .putAndRead("/api/applications/withdraw/" + application.getApplicationId(), null, Void.class, 200);

            Application reverted = applicationRepository.findById(application.getApplicationId()).orElseThrow();
            assertThat(reverted.getState()).isEqualTo(ApplicationState.SAVED);
        }

        @Test
        void withdrawApplicationFailsAfterDeadline() {
            publishedJob.setEndDate(LocalDate.now().minusDays(1));
            jobRepository.saveAndFlush(publishedJob);
            Application application = ApplicationTestData.savedSent(applicationRepository, publishedJob, applicant);

            api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .putAndRead("/api/applications/withdraw/" + application.getApplicationId(), null, Void.class, 400);

            Application unchanged = applicationRepository.findById(application.getApplicationId()).orElseThrow();
            assertThat(unchanged.getState()).isEqualTo(ApplicationState.SENT);
        }

        @Test
        void withdrawApplicationFailsWhenNotInSentState() {
            Application application = ApplicationTestData.savedSent(applicationRepository, publishedJob, applicant);
            application.setState(ApplicationState.IN_REVIEW);
            applicationRepository.saveAndFlush(application);

            api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .putAndRead("/api/applications/withdraw/" + application.getApplicationId(), null, Void.class, 400);

            Application unchanged = applicationRepository.findById(application.getApplicationId()).orElseThrow();
            assertThat(unchanged.getState()).isEqualTo(ApplicationState.IN_REVIEW);
        }
    }

    @Nested
    class ApplicationPagesTests {

        @Test
        void shouldReportRecommendationMissingBasedOnReferenceCompleteness() {
            Job jobWithReferences = JobTestData.saved(
                jobRepository,
                professor,
                researchGroup,
                "PhD with References",
                JobState.PUBLISHED,
                LocalDate.of(2026, 9, 1)
            );
            jobWithReferences.setReferenceLettersRequired(2);
            jobWithReferences = jobRepository.save(jobWithReferences);

            Application incompleteApp = ApplicationTestData.savedSent(applicationRepository, jobWithReferences, applicant);
            saveReference(incompleteApp, "in-1@example.com", ReferenceRequestStatus.SUBMITTED);
            saveReference(incompleteApp, "in-2@example.com", ReferenceRequestStatus.REQUESTED);

            Application completeApp = ApplicationTestData.savedSent(applicationRepository, jobWithReferences, applicant);
            saveReference(completeApp, "co-1@example.com", ReferenceRequestStatus.SUBMITTED);
            saveReference(completeApp, "co-2@example.com", ReferenceRequestStatus.SUBMITTED);

            Application noReferencesApp = ApplicationTestData.savedSent(applicationRepository, publishedJob, applicant);

            PageResponse<ApplicationOverviewDTO> applications = api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .getAndRead("/api/applications/pages?pageSize=10&pageNumber=0", null, new TypeReference<>() {}, 200);

            assertThat(recommendationMissingFor(applications, incompleteApp)).isTrue();
            assertThat(recommendationMissingFor(applications, completeApp)).isFalse();
            assertThat(recommendationMissingFor(applications, noReferencesApp)).isFalse();
        }

        private void saveReference(Application application, String email, ReferenceRequestStatus status) {
            referenceRequestRepository.save(
                ReferenceRequestTestData.newReferenceRequest(application, "Prof. Dr.", "Ada", "Lovelace", email, status)
            );
        }

        private boolean recommendationMissingFor(PageResponse<ApplicationOverviewDTO> page, Application application) {
            return page
                .content()
                .stream()
                .filter(dto -> dto.getApplicationId().equals(application.getApplicationId()))
                .findFirst()
                .orElseThrow()
                .isRecommendationMissing();
        }
    }

    @Nested
    class ApplicationDetailTests {

        @Test
        void shouldOmitReferenceLetterAndAssessmentWhenLettersAreConfidential() throws Exception {
            ReferenceRequest referenceRequest = createSubmittedReferenceLetter(true);

            ApplicationDetailDTO detail = api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .getAndRead(
                    "/api/applications/" + referenceRequest.getApplication().getApplicationId() + "/detail",
                    null,
                    ApplicationDetailDTO.class,
                    200
                );

            assertThat(detail.referenceLettersConfidential()).isTrue();
            assertThat(detail.references())
                .singleElement()
                .satisfies(reference -> {
                    assertThat(reference.status()).isEqualTo(ReferenceRequestStatus.SUBMITTED);
                    assertThat(reference.documentId()).isNull();
                    assertThat(reference.overallRecommendation()).isNull();
                    assertThat(reference.relationship()).isNull();
                    assertThat(reference.acquaintanceDuration()).isNull();
                    assertThat(reference.acquaintanceDepth()).isNull();
                    assertThat(reference.ratingIntellectualAbility()).isNull();
                    assertThat(reference.ratingResearchPotential()).isNull();
                    assertThat(reference.ratingMotivation()).isNull();
                    assertThat(reference.ratingCommunication()).isNull();
                    assertThat(reference.ratingLeadership()).isNull();
                    assertThat(reference.ratingCollaboration()).isNull();
                });
        }

        @Test
        void shouldIncludeReferenceLetterAndAssessmentWhenLettersAreShared() throws Exception {
            ReferenceRequest referenceRequest = createSubmittedReferenceLetter(false);

            ApplicationDetailDTO detail = api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .getAndRead(
                    "/api/applications/" + referenceRequest.getApplication().getApplicationId() + "/detail",
                    null,
                    ApplicationDetailDTO.class,
                    200
                );

            assertThat(detail.referenceLettersConfidential()).isFalse();
            assertThat(detail.references())
                .singleElement()
                .satisfies(reference -> {
                    assertThat(reference.documentId()).isEqualTo(referenceRequest.getDocumentId());
                    assertThat(reference.overallRecommendation()).isEqualTo(OverallRecommendation.STRONGLY_RECOMMEND);
                    assertThat(reference.relationship()).isEqualTo(RefereeRelationship.RESEARCH_SUPERVISOR);
                    assertThat(reference.acquaintanceDepth()).isEqualTo(AcquaintanceDepth.VERY_WELL);
                    assertThat(reference.ratingIntellectualAbility()).isEqualTo(PeerRating.TOP_FIVE_PERCENT);
                });
        }

        private ReferenceRequest createSubmittedReferenceLetter(boolean confidential) throws Exception {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SENT);
            application.setReferenceLettersConfidential(confidential);
            application = applicationRepository.saveAndFlush(application);

            Document document = DocumentTestData.savedDocumentWithFile(
                storageRootConfig,
                documentRepository,
                applicant.getUser(),
                application,
                null,
                "/testdocs/test-doc1.pdf",
                "application-detail-reference-letter-" + confidential + ".pdf",
                DocumentType.REFERENCE_LETTER,
                "reference-letter.pdf"
            );

            ReferenceRequest referenceRequest = ReferenceRequestTestData.newReferenceRequest(
                application,
                "Prof. Dr.",
                "Ada",
                "Lovelace",
                "ada@example.com",
                ReferenceRequestStatus.SUBMITTED
            );
            referenceRequest.setDocumentId(document.getDocumentId());
            referenceRequest.setRelationship(RefereeRelationship.RESEARCH_SUPERVISOR);
            referenceRequest.setAcquaintanceDuration(AcquaintanceDuration.MORE_THAN_FIVE_YEARS);
            referenceRequest.setAcquaintanceDepth(AcquaintanceDepth.VERY_WELL);
            referenceRequest.setRatingIntellectualAbility(PeerRating.TOP_FIVE_PERCENT);
            referenceRequest.setRatingResearchPotential(PeerRating.TOP_FIVE_PERCENT);
            referenceRequest.setRatingMotivation(PeerRating.TOP_TEN_PERCENT);
            referenceRequest.setRatingCommunication(PeerRating.TOP_TEN_PERCENT);
            referenceRequest.setRatingLeadership(PeerRating.TOP_TWENTY_FIVE_PERCENT);
            referenceRequest.setRatingCollaboration(PeerRating.TOP_TEN_PERCENT);
            referenceRequest.setOverallRecommendation(OverallRecommendation.STRONGLY_RECOMMEND);
            return referenceRequestRepository.saveAndFlush(referenceRequest);
        }
    }

    @Nested
    class DocumentIdsTests {

        @Test
        void getDocumentIdsReturnsEmptySetForNewApplication() {
            Application application = ApplicationTestData.savedSent(applicationRepository, publishedJob, applicant);

            Map<?, ?> response = api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .getAndRead("/api/applications/getDocumentIds/" + application.getApplicationId(), null, Map.class, 200);

            assertThat(response).isEmpty();
        }

        @Test
        void shouldListCertificateOfDegreeNotHeldOnlyToApplicantWhenBachelorIsTicked() {
            Application application = ApplicationTestData.savedSent(applicationRepository, publishedJob, applicant);
            application.setApplicantNoBachelorDegree(true);
            applicationRepository.save(application);
            Document bachelor = DocumentTestData.savedMockDocument(
                documentRepository,
                applicant.getUser(),
                application,
                null,
                DocumentType.BACHELOR_TRANSCRIPT,
                "bachelor.pdf"
            );
            Document master = DocumentTestData.savedMockDocument(
                documentRepository,
                applicant.getUser(),
                application,
                null,
                DocumentType.MASTER_TRANSCRIPT,
                "master.pdf"
            );
            String path = "/api/applications/getDocumentIds/" + application.getApplicationId();

            ApplicationDocumentIdsDTO reviewerView = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead(path, null, ApplicationDocumentIdsDTO.class, 200);
            ApplicationDocumentIdsDTO applicantView = api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .getAndRead(path, null, ApplicationDocumentIdsDTO.class, 200);

            assertThat(reviewerView.getBachelorDocumentIds()).isNullOrEmpty();
            assertThat(reviewerView.getMasterDocumentIds())
                .extracting(DocumentInformationHolderDTO::getId)
                .containsExactly(master.getDocumentId());
            assertThat(applicantView.getBachelorDocumentIds())
                .extracting(DocumentInformationHolderDTO::getId)
                .containsExactly(bachelor.getDocumentId());
            assertThat(applicantView.getMasterDocumentIds())
                .extracting(DocumentInformationHolderDTO::getId)
                .containsExactly(master.getDocumentId());
        }
    }

    @Nested
    class DeleteDocumentFromApplicationTests {

        @Test
        void deleteDocumentFromApplicationRemovesIt() {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SAVED);
            Document doc = DocumentTestData.savedMockDocument(
                documentRepository,
                applicant.getUser(),
                application,
                null,
                DocumentType.CV,
                "test_cv.pdf"
            );

            assertThat(documentRepository.existsById(doc.getDocumentId())).isTrue();

            api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .deleteAndRead("/api/applications/documents/" + doc.getDocumentId(), null, Void.class, 204);

            assertThat(documentRepository.existsById(doc.getDocumentId())).isFalse();
        }

        @ParameterizedTest
        @CsvSource(
            {
                "/api/applications/documents/,SENT,CV",
                "/api/documents/,SENT,CV",
                "/api/documents/,SAVED,REFERENCE_LETTER",
                "/api/applications/documents/,SAVED,REFERENCE_LETTER",
            }
        )
        void shouldRejectDeletionWhenDocumentIsNotEditable(String url, ApplicationState state, DocumentType type) {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, state);
            Document doc = DocumentTestData.savedMockDocument(
                documentRepository,
                applicant.getUser(),
                application,
                null,
                type,
                "test_cv.pdf"
            );

            api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .deleteAndRead(url + doc.getDocumentId(), null, Void.class, 400);

            assertThat(documentRepository.existsById(doc.getDocumentId())).isTrue();
        }
    }

    @Nested
    class RenameDocumentTests {

        @Test
        void renameDocumentUpdatesName() {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SAVED);
            Document doc = DocumentTestData.savedMockDocument(
                documentRepository,
                applicant.getUser(),
                application,
                null,
                DocumentType.CV,
                "original_name.pdf"
            );

            assertThat(doc.getName()).isEqualTo("original_name.pdf");

            api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .putAndRead("/api/applications/documents/" + doc.getDocumentId() + "/name?newName=new_cv_name.pdf", null, Void.class, 200);

            Document updated = documentRepository.findById(doc.getDocumentId()).orElseThrow();
            assertThat(updated.getName()).isEqualTo("new_cv_name.pdf");
        }

        @ParameterizedTest
        @CsvSource({ "SENT,CV,renamed.pdf", "SAVED,REFERENCE_LETTER,renamed.pdf", "SAVED,CV,' '" })
        void shouldRejectRenamingWhenDocumentOrNameIsNotAllowed(ApplicationState state, DocumentType type, String newName) {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, state);
            Document doc = DocumentTestData.savedMockDocument(
                documentRepository,
                applicant.getUser(),
                application,
                null,
                type,
                "test_cv.pdf"
            );

            Void response = api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .putAndRead("/api/applications/documents/" + doc.getDocumentId() + "/name?newName=" + newName, null, Void.class, 400);

            assertThat(response).isNull();
        }
    }

    @Nested
    class UploadDocumentsTests {

        @Test
        void uploadDocumentsUploadsSuccessfully() {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SAVED);

            MockMultipartFile file = DocumentTestData.createMockPdfFile("files", "bachelor_transcript.pdf", "%PDF-1.4 content here");

            Set<DocumentInformationHolderDTO> uploadedDocs = api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .multipartPostAndRead(
                    "/api/applications/" + application.getApplicationId() + "/documents/" + DocumentType.BACHELOR_TRANSCRIPT,
                    List.of(file),
                    new TypeReference<>() {},
                    200
                );

            assertThat(uploadedDocs).hasSize(1);
            DocumentInformationHolderDTO uploadedDoc = uploadedDocs.iterator().next();
            assertThat(uploadedDoc.getId()).isNotNull();
            assertThat(uploadedDoc.getName()).isEqualTo("bachelor_transcript.pdf");
            assertThat(uploadedDoc.getSize()).isEqualTo("%PDF-1.4 content here".getBytes().length);
        }

        @ParameterizedTest
        @CsvSource({ "cv.pdf,<html></html>", "cv.html,%PDF-1.4" })
        void shouldRejectUploadWhenFileIsNoPdf(String filename, String content) {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SAVED);
            MockMultipartFile file = DocumentTestData.createMockPdfFile("files", filename, content);

            api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .multipartPostAndRead(
                    "/api/applications/" + application.getApplicationId() + "/documents/" + DocumentType.CV,
                    List.of(file),
                    new TypeReference<Void>() {},
                    400
                );
        }

        @Test
        void shouldRejectUploadWhenTypeHasTooManyDocuments() {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SAVED);
            MockMultipartFile file = DocumentTestData.createMockPdfFile("files", "transcript.pdf");

            api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .multipartPostAndRead(
                    "/api/applications/" + application.getApplicationId() + "/documents/" + DocumentType.REFERENCE,
                    Collections.nCopies(21, file),
                    new TypeReference<Void>() {},
                    400
                );
        }

        @Test
        void shouldReplaceCvAndServeItAsPdfAttachmentWhenUploadedAgain() {
            Application application = ApplicationTestData.saved(applicationRepository, publishedJob, applicant, ApplicationState.SAVED);
            MvcTestClient asApplicant = api.with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"));
            String url = "/api/applications/" + application.getApplicationId() + "/documents/" + DocumentType.CV;
            MockMultipartFile second = new MockMultipartFile("files", "second.pdf", "text/html", "%PDF-1.4 second".getBytes());

            asApplicant.multipartPostAndRead(
                url,
                List.of(DocumentTestData.createMockPdfFile("files", "first.pdf")),
                new TypeReference<Object>() {},
                200
            );
            asApplicant.multipartPostAndRead(url, List.of(second), new TypeReference<Object>() {}, 200);

            assertThat(documentRepository.findAllApplicationDocuments(application.getApplicationId()))
                .singleElement()
                .satisfies(document -> {
                    assertThat(document.getName()).isEqualTo("second.pdf");
                    assertThat(document.getMimeType()).isEqualTo("application/pdf");
                    MockHttpServletResponse response = asApplicant.getAndReturnResponse(
                        "/api/documents/" + document.getDocumentId(),
                        null,
                        200,
                        MediaType.TEXT_HTML
                    );
                    assertThat(response.getContentType()).isEqualTo("application/pdf");
                    assertThat(response.getHeader("Content-Disposition")).startsWith("attachment");
                });
        }

        @Test
        void uploadDocumentsForSentApplicationReturnsBadRequest() {
            Application application = ApplicationTestData.savedSent(applicationRepository, publishedJob, applicant);
            MockMultipartFile file = DocumentTestData.createMockPdfFile("files", "transcript.pdf", "%PDF-1.4 content");

            Void response = api
                .with(JwtPostProcessors.jwtUser(applicant.getUserId(), "ROLE_APPLICANT"))
                .multipartPostAndRead(
                    "/api/applications/" + application.getApplicationId() + "/documents/" + DocumentType.MASTER_TRANSCRIPT,
                    List.of(file),
                    new TypeReference<Void>() {},
                    400
                );

            assertThat(response).isNull();
        }
    }

    @Nested
    class GetAllApplications {

        @Test
        void shouldReturnAllApplicationsForAdmin() {
            ApplicationTestData.savedSent(applicationRepository, publishedJob, applicant);
            ApplicationTestData.savedAccepted(applicationRepository, publishedJob, applicant);

            User adminUser = UserTestData.saveAdmin(userRepository);

            PageResponse<AdminApplicationOverviewDTO> response = api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .getAndRead("/api/applications/all?pageSize=10&pageNumber=0", null, new TypeReference<>() {}, 200);

            assertThat(response).isNotNull();
            assertThat(response.content()).isNotNull();
            assertThat(response.content().size()).isEqualTo(2);
        }

        @Test
        void shouldRejectProfessorOnAdminEndpoint() {
            Void response = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead("/api/applications/all?pageSize=10&pageNumber=0", null, Void.class, 403);

            assertThat(response).isNull();
        }
    }

    /**
     * Lists the explanations a submission with a ticked degree box must not carry: none, only blanks, or one that is too long.
     *
     * @return the invalid explanations
     */
    static Stream<String> invalidDegreeStatusExplanations() {
        return Stream.of(null, "   ", "a".repeat(ApplicantDTO.MAX_DEGREE_STATUS_EXPLANATION_LENGTH + 1));
    }

    /**
     * Builds an update of the given application with the applicant's profile data and the given degree status.
     *
     * @param application      the application to update
     * @param submit           whether the update submits the application
     * @param noBachelorDegree whether the applicant ticks that they have no Bachelor's degree
     * @param noMasterDegree   whether the applicant ticks that they have no Master's degree
     * @param explanation      the explanation of the degree status
     * @return the update payload
     */
    private UpdateApplicationDTO submissionWithDegreeStatus(
        Application application,
        boolean submit,
        boolean noBachelorDegree,
        boolean noMasterDegree,
        String explanation
    ) {
        return new UpdateApplicationDTO(
            application.getApplicationId(),
            ApplicantTestData.dtoWithDegreeStatus(applicant, noBachelorDegree, noMasterDegree, explanation),
            null,
            submit,
            null,
            null,
            null,
            true
        );
    }
}
