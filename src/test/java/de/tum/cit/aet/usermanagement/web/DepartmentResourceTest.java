package de.tum.cit.aet.usermanagement.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.usermanagement.domain.Department;
import de.tum.cit.aet.usermanagement.domain.School;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.dto.DepartmentCreationDTO;
import de.tum.cit.aet.usermanagement.dto.DepartmentDTO;
import de.tum.cit.aet.usermanagement.repository.DepartmentRepository;
import de.tum.cit.aet.usermanagement.repository.SchoolRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.MvcTestClient;
import de.tum.cit.aet.utility.security.JwtPostProcessors;
import de.tum.cit.aet.utility.testdata.DepartmentTestData;
import de.tum.cit.aet.utility.testdata.SchoolTestData;
import de.tum.cit.aet.utility.testdata.UserTestData;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.core.type.TypeReference;

/**
 * Integration tests for {@link DepartmentResource}: admin-only creation with the per-school name uniqueness rule, and
 * the public department listing with its school filter.
 */
public class DepartmentResourceTest extends AbstractResourceTest {

    private static final String API_BASE_PATH = "/api/departments";

    @Autowired
    DepartmentRepository departmentRepository;

    @Autowired
    SchoolRepository schoolRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    DatabaseCleaner databaseCleaner;

    @Autowired
    MvcTestClient api;

    School citSchool;
    School edSchool;
    Department csDepartment;
    User adminUser;
    User regularUser;

    @BeforeEach
    void setup() {
        databaseCleaner.clean();
        api.withoutPostProcessors();

        citSchool = SchoolTestData.saved(schoolRepository, "School of Computation, Information and Technology", "CIT");
        edSchool = SchoolTestData.saved(schoolRepository, "School of Engineering and Design", "ED");

        csDepartment = DepartmentTestData.saved(departmentRepository, "Computer Science", citSchool);
        DepartmentTestData.saved(departmentRepository, "Electrical Engineering", edSchool);

        adminUser = UserTestData.newUserAll(UUID.randomUUID(), "admin@tum.de", "Admin", "User");
        adminUser.setSelectedLanguage("en");
        adminUser = userRepository.save(adminUser);

        regularUser = UserTestData.newUserAll(UUID.randomUUID(), "user@tum.de", "Regular", "User");
        regularUser.setSelectedLanguage("en");
        regularUser = userRepository.save(regularUser);
    }

    @Nested
    class CreateDepartment {

        @Test
        void shouldPersistDepartmentWhenAdminCreatesItForExistingSchool() {
            DepartmentCreationDTO createDTO = new DepartmentCreationDTO("Mathematics", citSchool.getSchoolId());

            DepartmentDTO result = api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .postAndRead(API_BASE_PATH, createDTO, DepartmentDTO.class, 201);

            assertThat(result.name()).isEqualTo("Mathematics");
            assertThat(result.school().schoolId()).isEqualTo(citSchool.getSchoolId());

            Department saved = departmentRepository.findById(result.departmentId()).orElseThrow();
            assertThat(saved.getName()).isEqualTo("Mathematics");
            assertThat(saved.getSchool().getSchoolId()).isEqualTo(citSchool.getSchoolId());
        }

        @Test
        void shouldReturnNotFoundWhenSchoolDoesNotExist() {
            DepartmentCreationDTO createDTO = new DepartmentCreationDTO("Mathematics", UUID.randomUUID());

            api.with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN")).postAndRead(API_BASE_PATH, createDTO, Void.class, 404);
        }

        @Test
        void shouldReturnConflictWhenNameExistsInSameSchool() {
            DepartmentCreationDTO createDTO = new DepartmentCreationDTO("Computer Science", citSchool.getSchoolId());

            api.with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN")).postAndRead(API_BASE_PATH, createDTO, Void.class, 409);
        }

        @Test
        void shouldCreateDepartmentWhenSameNameExistsOnlyInDifferentSchool() {
            DepartmentCreationDTO createDTO = new DepartmentCreationDTO("Computer Science", edSchool.getSchoolId());

            DepartmentDTO result = api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .postAndRead(API_BASE_PATH, createDTO, DepartmentDTO.class, 201);

            assertThat(result.name()).isEqualTo("Computer Science");
            assertThat(result.school().schoolId()).isEqualTo(edSchool.getSchoolId());
        }

        @Test
        void shouldReturnForbiddenWhenUserIsNotAdmin() {
            DepartmentCreationDTO createDTO = new DepartmentCreationDTO("Mathematics", citSchool.getSchoolId());

            api
                .with(JwtPostProcessors.jwtUser(regularUser.getUserId(), "ROLE_APPLICANT"))
                .postAndRead(API_BASE_PATH, createDTO, Void.class, 403);
        }
    }

    @Nested
    class GetDepartments {

        @Test
        void shouldReturnAllDepartmentsWithSchoolWhenNoFilterGiven() {
            List<DepartmentDTO> result = api.getAndRead(API_BASE_PATH, Map.of(), new TypeReference<List<DepartmentDTO>>() {}, 200);

            assertThat(result).hasSize(2);
            assertThat(result).anyMatch(d -> d.name().equals("Computer Science") && d.school().name().contains("Computation"));
            assertThat(result).anyMatch(d -> d.name().equals("Electrical Engineering") && d.school().name().contains("Engineering"));
        }

        @Test
        void shouldReturnOnlyDepartmentsOfSchoolWhenFilteredBySchool() {
            List<DepartmentDTO> result = api.getAndRead(
                API_BASE_PATH,
                Map.of("schoolId", citSchool.getSchoolId().toString()),
                new TypeReference<List<DepartmentDTO>>() {},
                200
            );

            assertThat(result).hasSize(1);
            assertThat(result.getFirst().name()).isEqualTo("Computer Science");
            assertThat(result.getFirst().school().schoolId()).isEqualTo(citSchool.getSchoolId());
        }

        @Test
        void shouldReturnDepartmentWithSchoolWhenFetchedById() {
            DepartmentDTO result = api.getAndRead(API_BASE_PATH + "/" + csDepartment.getDepartmentId(), Map.of(), DepartmentDTO.class, 200);

            assertThat(result.departmentId()).isEqualTo(csDepartment.getDepartmentId());
            assertThat(result.name()).isEqualTo("Computer Science");
            assertThat(result.school().schoolId()).isEqualTo(citSchool.getSchoolId());
            assertThat(result.school().abbreviation()).isEqualTo("CIT");
        }
    }
}
