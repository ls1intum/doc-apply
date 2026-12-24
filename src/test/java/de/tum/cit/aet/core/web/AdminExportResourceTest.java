package de.tum.cit.aet.core.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.application.constants.ApplicationState;
import de.tum.cit.aet.application.domain.Application;
import de.tum.cit.aet.application.repository.ApplicationRepository;
import de.tum.cit.aet.core.dto.AdminExportTaskDTO;
import de.tum.cit.aet.job.constants.JobState;
import de.tum.cit.aet.job.domain.Job;
import de.tum.cit.aet.job.repository.JobRepository;
import de.tum.cit.aet.usermanagement.domain.Applicant;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.repository.ApplicantRepository;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.MvcTestClient;
import de.tum.cit.aet.utility.security.JwtPostProcessors;
import de.tum.cit.aet.utility.testdata.ApplicantTestData;
import de.tum.cit.aet.utility.testdata.ApplicationTestData;
import de.tum.cit.aet.utility.testdata.JobTestData;
import de.tum.cit.aet.utility.testdata.ResearchGroupTestData;
import de.tum.cit.aet.utility.testdata.UserTestData;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

class AdminExportResourceTest extends AbstractResourceTest {

    private static final String BASE_URL = "/api/admin/exports";

    @Autowired
    UserRepository userRepository;

    @Autowired
    ResearchGroupRepository researchGroupRepository;

    @Autowired
    ApplicantRepository applicantRepository;

    @Autowired
    ApplicationRepository applicationRepository;

    @Autowired
    JobRepository jobRepository;

    @Autowired
    DatabaseCleaner databaseCleaner;

    @Autowired
    MvcTestClient api;

    @BeforeEach
    void setup() {
        databaseCleaner.clean();
        api.withoutPostProcessors();
    }

    @Test
    void shouldHideExportWhenAnotherAdminStartedIt() {
        User admin = UserTestData.saveAdmin(userRepository);
        User otherAdmin = UserTestData.savedUser(userRepository);
        AdminExportTaskDTO task = api
            .with(JwtPostProcessors.jwtUser(admin.getUserId(), "ROLE_ADMIN"))
            .postAndRead(BASE_URL + "/USERS_AND_ORGS", null, AdminExportTaskDTO.class, 202);

        api.getAndRead(BASE_URL + "/status/" + task.taskId(), Map.of(), AdminExportTaskDTO.class, 200);
        api.with(JwtPostProcessors.jwtUser(otherAdmin.getUserId(), "ROLE_ADMIN"));
        api.getAndRead(BASE_URL + "/status/" + task.taskId(), Map.of(), Void.class, 404);
        api.getAndRead(BASE_URL + "/download/" + task.taskId(), Map.of(), Void.class, 404);
    }

    @Test
    void shouldExportEveryApplicantToOwnFolderWhenNamesLookAlike() throws IOException {
        // 1) Save three applicants whose names lead to the same or a numbered folder name
        ResearchGroup group = ResearchGroupTestData.saved(researchGroupRepository);
        User professor = UserTestData.savedProfessor(userRepository, group);
        Job job = JobTestData.saved(jobRepository, professor, group, "Job", JobState.PUBLISHED, LocalDate.now().plusDays(7));
        for (String lastName : List.of("Lee", "Lee", "Lee 2")) {
            Applicant applicant = ApplicantTestData.savedWithNewUser(applicantRepository, userRepository);
            Application application = ApplicationTestData.newApplication(job, applicant, ApplicationState.SENT);
            application.setApplicantFirstName("Ann");
            application.setApplicantLastName(lastName);
            applicationRepository.save(application);
        }

        // 2) Export all applications and wait until the archive is ready
        api.with(JwtPostProcessors.jwtUser(UserTestData.saveAdmin(userRepository).getUserId(), "ROLE_ADMIN"));
        UUID taskId = api.postAndRead(BASE_URL + "/APPLICATIONS_ONLY", null, AdminExportTaskDTO.class, 202).taskId();
        await()
            .atMost(Duration.ofSeconds(30))
            .until(
                () ->
                    api.getAndRead(BASE_URL + "/status/" + taskId, Map.of(), AdminExportTaskDTO.class, 200).status() ==
                    AdminExportTaskDTO.Status.READY
            );
        byte[] archive = api
            .getAndReturnResponse(BASE_URL + "/download/" + taskId, Map.of(), 200, MediaType.APPLICATION_OCTET_STREAM)
            .getContentAsByteArray();

        // 3) Check that every applicant has a folder
        List<String> folders = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (entry.getName().matches("applications/ann_lee[^/]*/applications\\.json")) {
                    folders.add(entry.getName());
                }
            }
        }
        assertThat(folders).hasSize(3).doesNotHaveDuplicates();
    }
}
