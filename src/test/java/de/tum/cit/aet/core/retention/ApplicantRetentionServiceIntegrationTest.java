package de.tum.cit.aet.core.retention;

import static org.assertj.core.api.Assertions.assertThat;

import de.tum.cit.aet.IntegrationTest;
import de.tum.cit.aet.application.domain.Application;
import de.tum.cit.aet.application.repository.ApplicationRepository;
import de.tum.cit.aet.core.constants.DocumentType;
import de.tum.cit.aet.core.documents.domain.Document;
import de.tum.cit.aet.core.documents.repository.DocumentRepository;
import de.tum.cit.aet.evaluation.domain.ApplicationReview;
import de.tum.cit.aet.evaluation.domain.InternalComment;
import de.tum.cit.aet.evaluation.repository.ApplicationReviewRepository;
import de.tum.cit.aet.evaluation.repository.InternalCommentRepository;
import de.tum.cit.aet.interview.domain.InterviewProcess;
import de.tum.cit.aet.interview.domain.Interviewee;
import de.tum.cit.aet.interview.repository.InterviewProcessRepository;
import de.tum.cit.aet.interview.repository.IntervieweeRepository;
import de.tum.cit.aet.job.constants.JobState;
import de.tum.cit.aet.job.domain.Job;
import de.tum.cit.aet.job.repository.JobRepository;
import de.tum.cit.aet.usermanagement.domain.Applicant;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.School;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.repository.ApplicantRepository;
import de.tum.cit.aet.usermanagement.repository.DepartmentRepository;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.SchoolRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.utility.testdata.ApplicantTestData;
import de.tum.cit.aet.utility.testdata.ApplicationReviewTestData;
import de.tum.cit.aet.utility.testdata.ApplicationTestData;
import de.tum.cit.aet.utility.testdata.DepartmentTestData;
import de.tum.cit.aet.utility.testdata.DocumentTestData;
import de.tum.cit.aet.utility.testdata.InternalCommentTestData;
import de.tum.cit.aet.utility.testdata.InterviewTestData;
import de.tum.cit.aet.utility.testdata.JobTestData;
import de.tum.cit.aet.utility.testdata.ResearchGroupTestData;
import de.tum.cit.aet.utility.testdata.SchoolTestData;
import de.tum.cit.aet.utility.testdata.UserTestData;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.transaction.annotation.Transactional;

@IntegrationTest
@Transactional
class ApplicantRetentionServiceIntegrationTest {

    @Autowired
    private ApplicantRetentionService applicantRetentionService;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private ApplicationReviewRepository applicationReviewRepository;

    @Autowired
    private ApplicantRepository applicantRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private ResearchGroupRepository researchGroupRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private SchoolRepository schoolRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private InternalCommentRepository internalCommentRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private IntervieweeRepository intervieweeRepository;

    @Autowired
    private InterviewProcessRepository interviewProcessRepository;

    private ResearchGroup researchGroup;

    @BeforeEach
    void setUp() {
        School school = SchoolTestData.savedDefault(schoolRepository);
        researchGroup = ResearchGroupTestData.saved(researchGroupRepository, DepartmentTestData.savedDefault(departmentRepository, school));
    }

    @Nested
    class ProcessApplicationsTests {

        @Test
        void shouldDeleteApplicationAndAssociatedData() {
            TestFixtures fixtures = createApplicationWithRelations(null);

            Page<UUID> page = new PageImpl<>(List.of(fixtures.application.getApplicationId()));
            applicantRetentionService.processApplications(page, false, LocalDateTime.now());

            assertThat(applicationRepository.findById(fixtures.application.getApplicationId())).isNotPresent();
            assertThat(applicationReviewRepository.findById(fixtures.review.getApplicationReviewId())).isNotPresent();
            assertThat(internalCommentRepository.findById(fixtures.comment.getInternalCommentId())).isNotPresent();
            assertThat(documentRepository.findById(fixtures.dictionary.getDocumentId())).isNotPresent();
            assertThat(intervieweeRepository.findById(fixtures.interviewee.getId())).isNotPresent();
        }

        @Test
        void shouldNotDeleteAnythingInDryRun() {
            TestFixtures fixtures = createApplicationWithRelations(null);

            Page<UUID> page = new PageImpl<>(List.of(fixtures.application.getApplicationId()));
            applicantRetentionService.processApplications(page, true, LocalDateTime.now());

            assertThat(applicationRepository.findById(fixtures.application.getApplicationId())).isPresent();
            assertThat(applicationReviewRepository.findById(fixtures.review.getApplicationReviewId())).isPresent();
            assertThat(internalCommentRepository.findById(fixtures.comment.getInternalCommentId())).isPresent();
            assertThat(documentRepository.findById(fixtures.dictionary.getDocumentId())).isPresent();
            assertThat(intervieweeRepository.findById(fixtures.interviewee.getId())).isPresent();
        }

        @Test
        void shouldContinueWhenApplicationMissing() {
            TestFixtures fixtures = createApplicationWithRelations(null);
            UUID missingId = UUID.randomUUID();

            Page<UUID> page = new PageImpl<>(List.of(missingId, fixtures.application.getApplicationId()));
            applicantRetentionService.processApplications(page, false, LocalDateTime.now());

            assertThat(applicationRepository.findById(fixtures.application.getApplicationId())).isNotPresent();
        }
    }

    @Nested
    class MultiApplicationIsolationTests {

        @Test
        void shouldKeepDocumentsOfOtherApplicationsForSameApplicant() {
            DualApplicationFixtures fixtures = createTwoApplicationsForApplicant();

            Page<UUID> page = new PageImpl<>(List.of(fixtures.oldApplication.getApplicationId()));
            applicantRetentionService.processApplications(page, false, LocalDateTime.now());

            assertThat(applicationRepository.findById(fixtures.oldApplication.getApplicationId())).isNotPresent();
            assertThat(applicationReviewRepository.findById(fixtures.oldReview.getApplicationReviewId())).isNotPresent();
            assertThat(documentRepository.findById(fixtures.oldDictionary.getDocumentId())).isNotPresent();

            assertThat(applicationRepository.findById(fixtures.recentApplication.getApplicationId())).isPresent();
            assertThat(documentRepository.findById(fixtures.recentDictionary.getDocumentId())).isPresent();
        }
    }

    private TestFixtures createApplicationWithRelations(LocalDateTime forceLastModifiedAt) {
        User professor = UserTestData.saveProfessor(researchGroup, userRepository);
        User applicantUser = ApplicantTestData.saveApplicant(
            "app-" + UUID.randomUUID().toString().substring(0, 8) + "@test.local",
            userRepository
        );
        Applicant applicant = ApplicantTestData.savedWithExistingUser(applicantRepository, applicantUser);
        Job job = JobTestData.saved(jobRepository, professor, researchGroup, "Retention Job", JobState.PUBLISHED, null);
        InterviewProcess interviewProcess = InterviewTestData.savedProcess(interviewProcessRepository, job);
        Application application = applicationRepository.saveAndFlush(ApplicationTestData.rejected(job, applicant));
        Interviewee interviewee = InterviewTestData.savedInterviewee(intervieweeRepository, application, interviewProcess);

        if (forceLastModifiedAt != null) {
            forceApplicationLastModified(application.getApplicationId(), forceLastModifiedAt);
        }

        ApplicationReview review = ApplicationReviewTestData.saved(
            applicationReviewRepository,
            application,
            professor,
            "Outdated application"
        );

        InternalComment comment = InternalCommentTestData.saved(internalCommentRepository, application, professor);

        Document dictionary = DocumentTestData.savedMockDocument(
            documentRepository,
            professor,
            application,
            null,
            DocumentType.CV,
            "cv.pdf"
        );

        return new TestFixtures(application, review, comment, dictionary, interviewee);
    }

    private DualApplicationFixtures createTwoApplicationsForApplicant() {
        User professor = UserTestData.saveProfessor(researchGroup, userRepository);
        User applicantUser = ApplicantTestData.saveApplicant(
            "app-" + UUID.randomUUID().toString().substring(0, 8) + "@test.local",
            userRepository
        );
        Applicant applicant = ApplicantTestData.savedWithExistingUser(applicantRepository, applicantUser);
        Job job = JobTestData.saved(jobRepository, professor, researchGroup, "Retention Job", JobState.PUBLISHED, null);

        Application oldApp = applicationRepository.saveAndFlush(ApplicationTestData.rejected(job, applicant));

        forceApplicationLastModified(oldApp.getApplicationId(), LocalDateTime.now(ZoneOffset.UTC).minusDays(3));

        ApplicationReview oldReview = ApplicationReviewTestData.saved(
            applicationReviewRepository,
            oldApp,
            professor,
            "Outdated application"
        );

        Document oldDict = DocumentTestData.savedMockDocument(documentRepository, professor, oldApp, null, DocumentType.CV, "old-cv.pdf");

        Application recentApp = applicationRepository.saveAndFlush(ApplicationTestData.sent(job, applicant));

        forceApplicationLastModified(recentApp.getApplicationId(), LocalDateTime.now(ZoneOffset.UTC).minusHours(6));

        Document recentDict = DocumentTestData.savedMockDocument(
            documentRepository,
            professor,
            recentApp,
            null,
            DocumentType.CV,
            "recent-cv.pdf"
        );

        return new DualApplicationFixtures(oldApp, oldReview, oldDict, recentApp, recentDict);
    }

    private void forceApplicationLastModified(UUID applicationId, LocalDateTime ts) {
        entityManager
            .createNativeQuery("UPDATE applications SET last_modified_at = :date WHERE application_id = :id")
            .setParameter("date", ts)
            .setParameter("id", applicationId)
            .executeUpdate();

        entityManager.flush();
        entityManager.clear();
    }

    private record TestFixtures(
        Application application,
        ApplicationReview review,
        InternalComment comment,
        Document dictionary,
        Interviewee interviewee
    ) {}

    private record DualApplicationFixtures(
        Application oldApplication,
        ApplicationReview oldReview,
        Document oldDictionary,
        Application recentApplication,
        Document recentDictionary
    ) {}
}
