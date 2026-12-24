package de.tum.cit.aet.core.web;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.core.dto.AdminExportTaskDTO;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.MvcTestClient;
import de.tum.cit.aet.utility.security.JwtPostProcessors;
import de.tum.cit.aet.utility.testdata.UserTestData;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class AdminExportResourceTest extends AbstractResourceTest {

    private static final String BASE_URL = "/api/admin/exports";

    @Autowired
    UserRepository userRepository;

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
}
