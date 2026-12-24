package de.tum.cit.aet.core.retention;

import static org.assertj.core.api.Assertions.assertThat;

import de.tum.cit.aet.IntegrationTest;
import de.tum.cit.aet.application.constants.ApplicationState;
import de.tum.cit.aet.application.domain.Application;
import de.tum.cit.aet.application.repository.ApplicationRepository;
import de.tum.cit.aet.core.config.UserRetentionProperties;
import de.tum.cit.aet.evaluation.domain.ApplicationReview;
import de.tum.cit.aet.evaluation.repository.ApplicationReviewRepository;
import de.tum.cit.aet.job.constants.JobState;
import de.tum.cit.aet.job.domain.Job;
import de.tum.cit.aet.job.repository.JobRepository;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.repository.ApplicantRepository;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.testdata.ApplicantTestData;
import de.tum.cit.aet.utility.testdata.ApplicationTestData;
import de.tum.cit.aet.utility.testdata.JobTestData;
import de.tum.cit.aet.utility.testdata.ResearchGroupTestData;
import de.tum.cit.aet.utility.testdata.UserTestData;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@IntegrationTest
@Transactional
class UserRetentionJobIntegrationTest {

    private static final UUID DELETED_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");

    @Autowired
    private UserRetentionJob userRetentionJob;

    @Autowired
    private UserRetentionProperties properties;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ApplicantRepository applicantRepository;

    @Autowired
    private ResearchGroupRepository researchGroupRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private ApplicationReviewRepository applicationReviewRepository;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @BeforeEach
    void setUp() {
        properties.setEnabled(true);
        properties.setDryRun(false);
        properties.setInactiveDaysBeforeDeletion(1);
        properties.setBatchSize(10);
        properties.setMaxRuntimeMinutes(1);
        properties.setDeletedUserId(DELETED_USER_ID);
        ensureDeletedUserExists();
    }

    @Test
    void shouldRespectDryRunWhenEnabled() {
        User user = ApplicantTestData.saveApplicantWithLastActivity(
            "dryrun-job@test.local",
            applicantRepository,
            userRepository,
            LocalDateTime.now(ZoneOffset.UTC).minusDays(2)
        );

        properties.setDryRun(true);
        userRetentionJob.deleteUserData();

        assertThat(userRepository.existsById(user.getUserId())).isTrue();
        assertThat(applicantRepository.findById(user.getUserId())).isPresent();

        properties.setDryRun(false);
        userRetentionJob.deleteUserData();

        assertThat(userRepository.existsById(user.getUserId())).isFalse();
        assertThat(applicantRepository.findById(user.getUserId())).isEmpty();
    }

    @Test
    void shouldOnlyDeleteUsersBeforeCutoff() {
        User oldUser = ApplicantTestData.saveApplicantWithLastActivity(
            "old-user@test.local",
            applicantRepository,
            userRepository,
            LocalDateTime.now(ZoneOffset.UTC).minusDays(3)
        );
        User recentUser = ApplicantTestData.saveApplicantWithLastActivity(
            "recent-user@test.local",
            applicantRepository,
            userRepository,
            LocalDateTime.now(ZoneOffset.UTC).minusHours(6)
        );

        userRetentionJob.deleteUserData();

        assertThat(userRepository.existsById(oldUser.getUserId())).isFalse();
        assertThat(applicantRepository.findById(oldUser.getUserId())).isEmpty();

        assertThat(userRepository.existsById(recentUser.getUserId())).isTrue();
        assertThat(applicantRepository.findById(recentUser.getUserId())).isPresent();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldDeleteOtherUsersWhenOneCannotBeDeleted() {
        databaseCleaner.clean();
        ensureDeletedUserExists();
        properties.setBatchSize(1);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        User undeletable = ApplicantTestData.saveApplicantWithLastActivity(
            "undeletable@test.local",
            applicantRepository,
            userRepository,
            now.minusDays(5)
        );
        User deletable = ApplicantTestData.saveApplicantWithLastActivity(
            "deletable@test.local",
            applicantRepository,
            userRepository,
            now.minusDays(3)
        );
        ResearchGroup researchGroup = ResearchGroupTestData.saved(researchGroupRepository);
        User professor = UserTestData.savedProfessor(userRepository, researchGroup);
        Job job = JobTestData.saved(jobRepository, professor, researchGroup, "Job", JobState.PUBLISHED, null);
        Application application = ApplicationTestData.saved(
            applicationRepository,
            job,
            ApplicantTestData.savedWithNewUser(applicantRepository, userRepository),
            ApplicationState.SENT
        );
        ApplicationReview review = new ApplicationReview();
        review.setApplication(application);
        review.setReviewedBy(undeletable);
        applicationReviewRepository.saveAndFlush(review);

        try {
            userRetentionJob.deleteUserData();

            assertThat(userRepository.existsById(undeletable.getUserId())).isTrue();
            assertThat(applicantRepository.existsById(undeletable.getUserId())).isTrue();
            assertThat(userRepository.existsById(deletable.getUserId())).isFalse();
        } finally {
            databaseCleaner.clean();
        }
    }

    private void ensureDeletedUserExists() {
        if (userRepository.existsById(DELETED_USER_ID)) {
            return;
        }
        User deleted = new User();
        deleted.setUserId(DELETED_USER_ID);
        deleted.setEmail("deleted@user");
        deleted.setFirstName("Deleted");
        deleted.setLastName("User");
        deleted.setSelectedLanguage("en");
        userRepository.save(deleted);
    }
}
