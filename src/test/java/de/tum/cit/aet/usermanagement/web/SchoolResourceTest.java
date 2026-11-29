package de.tum.cit.aet.usermanagement.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.usermanagement.domain.Department;
import de.tum.cit.aet.usermanagement.domain.School;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.dto.DepartmentShortDTO;
import de.tum.cit.aet.usermanagement.dto.SchoolCreationDTO;
import de.tum.cit.aet.usermanagement.dto.SchoolDTO;
import de.tum.cit.aet.usermanagement.dto.SchoolShortDTO;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.core.type.TypeReference;

/**
 * Integration tests for {@link SchoolResource}: admin-only create, update and delete with the name and abbreviation
 * uniqueness rules, the delete guard for schools with departments, and the public school listing.
 */
public class SchoolResourceTest extends AbstractResourceTest {

    private static final String API_BASE_PATH = "/api/schools";

    @Autowired
    SchoolRepository schoolRepository;

    @Autowired
    DepartmentRepository departmentRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    DatabaseCleaner databaseCleaner;

    @Autowired
    MvcTestClient api;

    School testSchool;
    School secondSchool;
    User adminUser;
    User regularUser;

    @BeforeEach
    void setup() {
        databaseCleaner.clean();
        api.withoutPostProcessors();

        testSchool = SchoolTestData.saved(schoolRepository, "School of Computation, Information and Technology", "CIT");
        secondSchool = SchoolTestData.saved(schoolRepository, "School of Engineering and Design", "ED");

        adminUser = UserTestData.newUserAll(UUID.randomUUID(), "admin@tum.de", "Admin", "User");
        adminUser.setSelectedLanguage("en");
        adminUser = userRepository.save(adminUser);

        regularUser = UserTestData.newUserAll(UUID.randomUUID(), "user@tum.de", "Regular", "User");
        regularUser.setSelectedLanguage("en");
        regularUser = userRepository.save(regularUser);
    }

    @Nested
    class CreateSchool {

        @Test
        void shouldPersistSchoolWhenAdminCreatesIt() {
            SchoolCreationDTO createDTO = new SchoolCreationDTO("School of Medicine", "MED");

            SchoolShortDTO result = api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .postAndRead(API_BASE_PATH, createDTO, SchoolShortDTO.class, 201);

            assertThat(result.name()).isEqualTo("School of Medicine");
            assertThat(result.abbreviation()).isEqualTo("MED");

            School saved = schoolRepository.findById(result.schoolId()).orElseThrow();
            assertThat(saved.getName()).isEqualTo("School of Medicine");
        }

        @Test
        void shouldReturnForbiddenWhenUserIsNotAdmin() {
            SchoolCreationDTO createDTO = new SchoolCreationDTO("School of Medicine", "MED");

            api
                .with(JwtPostProcessors.jwtUser(regularUser.getUserId(), "ROLE_APPLICANT"))
                .postAndRead(API_BASE_PATH, createDTO, Void.class, 403);
        }

        @ParameterizedTest(name = "should reject creation when {0} duplicates an existing school")
        @CsvSource({ "name, 'School of Computation, Information and Technology', CIT2", "abbreviation, 'School of Medicine', CIT" })
        void shouldReturnConflictWhenFieldDuplicatesExistingSchool(String field, String name, String abbreviation) {
            SchoolCreationDTO createDTO = new SchoolCreationDTO(name, abbreviation);

            api.with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN")).postAndRead(API_BASE_PATH, createDTO, Void.class, 409);
        }
    }

    @Nested
    class GetSchools {

        @Test
        void shouldReturnAllSchoolsWhenUnauthenticated() {
            List<SchoolShortDTO> result = api.getAndRead(API_BASE_PATH, Map.of(), new TypeReference<List<SchoolShortDTO>>() {}, 200);

            assertThat(result).hasSize(2);
            assertThat(result).anyMatch(s -> s.name().equals("School of Computation, Information and Technology"));
            assertThat(result).anyMatch(s -> s.name().equals("School of Engineering and Design"));
        }

        @Test
        void shouldGroupDepartmentsUnderTheirSchoolWhenListingWithDepartments() {
            Department department = DepartmentTestData.saved(departmentRepository, "Computer Science", testSchool);

            List<SchoolDTO> result = api.getAndRead(
                API_BASE_PATH + "/with-departments",
                Map.of(),
                new TypeReference<List<SchoolDTO>>() {},
                200
            );

            assertThat(result).hasSize(2);
            SchoolDTO cit = result
                .stream()
                .filter(s -> s.schoolId().equals(testSchool.getSchoolId()))
                .findFirst()
                .orElseThrow();
            SchoolDTO ed = result
                .stream()
                .filter(s -> s.schoolId().equals(secondSchool.getSchoolId()))
                .findFirst()
                .orElseThrow();
            assertThat(cit.departments()).extracting(DepartmentShortDTO::departmentId).containsExactly(department.getDepartmentId());
            assertThat(ed.departments()).isEmpty();
        }

        @Test
        void shouldReturnSchoolWithItsDepartmentsWhenFetchedById() {
            Department department = DepartmentTestData.saved(departmentRepository, "Computer Science", testSchool);

            SchoolDTO result = api.getAndRead(API_BASE_PATH + "/" + testSchool.getSchoolId(), Map.of(), SchoolDTO.class, 200);

            assertThat(result.schoolId()).isEqualTo(testSchool.getSchoolId());
            assertThat(result.abbreviation()).isEqualTo("CIT");
            assertThat(result.departments()).extracting(DepartmentShortDTO::departmentId).containsExactly(department.getDepartmentId());
        }
    }

    @Nested
    class UpdateSchool {

        @Test
        void shouldUpdateSchoolWhenAdminChangesIt() {
            SchoolCreationDTO updateDTO = new SchoolCreationDTO("Updated School", "UPD");

            SchoolShortDTO result = api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .putAndRead(API_BASE_PATH + "/update/" + testSchool.getSchoolId(), updateDTO, SchoolShortDTO.class, 200);

            assertThat(result.schoolId()).isEqualTo(testSchool.getSchoolId());
            assertThat(result.name()).isEqualTo("Updated School");
            assertThat(result.abbreviation()).isEqualTo("UPD");
        }

        @ParameterizedTest(name = "should reject update when {0} duplicates another school")
        @CsvSource({ "name", "abbreviation" })
        void shouldReturnConflictWhenFieldDuplicatesAnotherSchool(String field) {
            SchoolCreationDTO updateDTO = "name".equals(field)
                ? new SchoolCreationDTO(secondSchool.getName(), "UPD")
                : new SchoolCreationDTO("Updated School", secondSchool.getAbbreviation());

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .putAndRead(API_BASE_PATH + "/update/" + testSchool.getSchoolId(), updateDTO, Void.class, 409);
        }
    }

    @Nested
    class DeleteSchool {

        @Test
        void shouldDeleteSchoolWhenNoDepartmentsLinked() {
            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .deleteAndRead(API_BASE_PATH + "/delete/" + secondSchool.getSchoolId(), null, Void.class, 204);

            assertThat(schoolRepository.findById(secondSchool.getSchoolId())).isEmpty();
        }

        @Test
        void shouldKeepSchoolWhenDepartmentsLinked() {
            DepartmentTestData.saved(departmentRepository, "Linked Department", testSchool);

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .deleteAndRead(API_BASE_PATH + "/delete/" + testSchool.getSchoolId(), null, Void.class, 400);

            assertThat(schoolRepository.findById(testSchool.getSchoolId())).isPresent();
        }
    }
}
