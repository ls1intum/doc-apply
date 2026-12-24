package de.tum.cit.aet.usermanagement.web.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.core.dto.PageResponseDTO;
import de.tum.cit.aet.notification.service.AsyncEmailSender;
import de.tum.cit.aet.notification.service.mail.Email;
import de.tum.cit.aet.usermanagement.constants.ResearchGroupState;
import de.tum.cit.aet.usermanagement.constants.UserRole;
import de.tum.cit.aet.usermanagement.domain.Department;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.School;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.domain.UserResearchGroupRole;
import de.tum.cit.aet.usermanagement.dto.AddMembersToResearchGroupDTO;
import de.tum.cit.aet.usermanagement.dto.EmployeeResearchGroupRequestDTO;
import de.tum.cit.aet.usermanagement.dto.KeycloakUserDTO;
import de.tum.cit.aet.usermanagement.dto.ProfOnboardingDTO;
import de.tum.cit.aet.usermanagement.dto.ResearchGroupAdminDTO;
import de.tum.cit.aet.usermanagement.dto.ResearchGroupDTO;
import de.tum.cit.aet.usermanagement.dto.ResearchGroupLargeDTO;
import de.tum.cit.aet.usermanagement.dto.ResearchGroupRequestDTO;
import de.tum.cit.aet.usermanagement.dto.UserShortDTO;
import de.tum.cit.aet.usermanagement.repository.DepartmentRepository;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.SchoolRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.usermanagement.repository.UserResearchGroupRoleRepository;
import de.tum.cit.aet.usermanagement.repository.UserSettingRepository;
import de.tum.cit.aet.usermanagement.service.KeycloakUserService;
import de.tum.cit.aet.usermanagement.service.ResearchGroupService;
import de.tum.cit.aet.usermanagement.web.ResearchGroupResource;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.MvcTestClient;
import de.tum.cit.aet.utility.security.JwtPostProcessors;
import de.tum.cit.aet.utility.testdata.DepartmentTestData;
import de.tum.cit.aet.utility.testdata.ResearchGroupTestData;
import de.tum.cit.aet.utility.testdata.SchoolTestData;
import de.tum.cit.aet.utility.testdata.UserTestData;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.core.type.TypeReference;

/**
 * Integration tests for {@link ResearchGroupResource}.
 * Tests all REST endpoints for research group management including:
 * - CRUD operations
 * - Admin workflows (activate, deny, withdraw)
 * - Access control and authentication
 * - Pagination and filtering
 */
public class ResearchGroupResourceTest extends AbstractResourceTest {

    private static final String API_BASE_PATH = "/api/research-groups";
    private static final int DEFAULT_PAGE_SIZE = 10;
    private static final int DEFAULT_PAGE_NUMBER = 0;

    @Autowired
    ResearchGroupRepository researchGroupRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    UserResearchGroupRoleRepository userResearchGroupRoleRepository;

    @Autowired
    SchoolRepository schoolRepository;

    @Autowired
    DepartmentRepository departmentRepository;

    @Autowired
    DatabaseCleaner databaseCleaner;

    @Autowired
    MvcTestClient api;

    @Autowired
    ResearchGroupService researchGroupService;

    @Autowired
    KeycloakUserService keycloakUserService;

    @Autowired
    UserSettingRepository userSettingRepository;

    private AsyncEmailSender asyncEmailSenderMock;

    School testSchool;
    Department testDepartment;
    ResearchGroup researchGroup;
    ResearchGroup secondResearchGroup;
    User researchGroupUser;
    User secondResearchGroupUser;

    @BeforeEach
    void setup() {
        asyncEmailSenderMock = Mockito.mock(AsyncEmailSender.class);
        ReflectionTestUtils.setField(researchGroupService, "emailSender", asyncEmailSenderMock);
        databaseCleaner.clean();
        Mockito.when(keycloakUserService.findUserByUniversityId(Mockito.anyString())).thenAnswer(invocation ->
            userRepository.findByUniversityIdIgnoreCase(invocation.getArgument(0)).map(UserTestData::kcUserFrom)
        );
        testSchool = SchoolTestData.saved(schoolRepository, "School of Computation, Information and Technology", "CIT");
        testDepartment = DepartmentTestData.saved(departmentRepository, "Computer Science", testSchool);
        researchGroup = ResearchGroupTestData.savedAll(
            researchGroupRepository,
            "Prof. Smith",
            "Machine Learning Lab",
            "ML",
            "Munich",
            "We research ML algorithms",
            "contact@ml.tum.de",
            "80333",
            "TUM",
            "Arcisstr. 21",
            "https://ml.tum.de",
            "ACTIVE"
        );
        secondResearchGroup = ResearchGroupTestData.savedAll(
            researchGroupRepository,
            "Dr. Doe",
            "Other Lab",
            "OL",
            "Munich",
            "Other research",
            "contact@other.tum.de",
            "80335",
            "TUM",
            "Otherstr. 10",
            "https://other.tum.de",
            "ACTIVE"
        );
        researchGroupUser = UserTestData.savedProfessor(userRepository, researchGroup);
        secondResearchGroupUser = UserTestData.savedProfessor(userRepository, secondResearchGroup);
    }

    @Nested
    class GetResearchGroupDetails {

        @Test
        void shouldReturnDetailsWhenProfessorRequestsOwnGroup() {
            ResearchGroupLargeDTO result = api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead(API_BASE_PATH + "/detail/" + researchGroup.getResearchGroupId(), Map.of(), ResearchGroupLargeDTO.class, 200);

            assertThat(userResearchGroupRoleRepository.findByUserAndResearchGroup(researchGroupUser, researchGroup)).isPresent();
            assertThat(result.description()).isEqualTo("We research ML algorithms");
            assertThat(result.email()).isEqualTo("contact@ml.tum.de");
            assertThat(result.website()).isEqualTo("https://ml.tum.de");
            assertThat(result.street()).isEqualTo("Arcisstr. 21");
            assertThat(result.postalCode()).isEqualTo("80333");
            assertThat(result.city()).isEqualTo("Munich");
        }

        @Test
        void shouldReturnForbiddenWhenProfessorRequestsDetailsOfOtherGroup() {
            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead(API_BASE_PATH + "/detail/" + secondResearchGroup.getResearchGroupId(), Map.of(), Void.class, 403);
        }
    }

    @Nested
    class GetAllResearchGroups {

        @Test
        void shouldHideDraftGroupWhenUserIsNotItsMember() {
            ResearchGroup stored = researchGroupRepository.findByIdElseThrow(secondResearchGroup.getResearchGroupId());
            stored.setState(ResearchGroupState.DRAFT);
            researchGroupRepository.save(stored);

            PageResponseDTO<ResearchGroupDTO> listed = api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_APPLICANT"))
                .getAndRead(
                    API_BASE_PATH,
                    Map.of("pageNumber", String.valueOf(DEFAULT_PAGE_NUMBER), "pageSize", String.valueOf(DEFAULT_PAGE_SIZE)),
                    new TypeReference<PageResponseDTO<ResearchGroupDTO>>() {},
                    200
                );
            assertThat(listed.getContent()).extracting(ResearchGroupDTO::name).containsExactly("Machine Learning Lab");

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead(API_BASE_PATH + "/" + secondResearchGroup.getResearchGroupId(), Map.of(), Void.class, 403);
        }

        @Test
        void shouldReturnPagedResearchGroupsWhenListingAll() {
            PageResponseDTO<ResearchGroupDTO> result = api.getAndRead(
                API_BASE_PATH,
                Map.of("pageNumber", String.valueOf(DEFAULT_PAGE_NUMBER), "pageSize", String.valueOf(DEFAULT_PAGE_SIZE)),
                new TypeReference<PageResponseDTO<ResearchGroupDTO>>() {},
                200
            );

            assertThat(result).isNotNull();
            assertThat(result.getContent()).isNotEmpty();
            assertThat(result.getContent()).hasSize(2);

            List<ResearchGroupDTO> contentList = new ArrayList<>(result.getContent());
            assertThat(contentList.get(0).name()).isEqualTo("Machine Learning Lab");
            assertThat(contentList.get(0).abbreviation()).isEqualTo("ML");
            assertThat(contentList.get(0).email()).isEqualTo("contact@ml.tum.de");
            assertThat(contentList.get(1).name()).isEqualTo("Other Lab");
            assertThat(contentList.get(1).abbreviation()).isEqualTo("OL");
            assertThat(contentList.get(1).email()).isEqualTo("contact@other.tum.de");
        }
    }

    @Nested
    class GetResearchGroupById {

        @Test
        void shouldReturnResearchGroupWhenFetchedById() {
            ResearchGroupDTO result = api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead(API_BASE_PATH + "/" + researchGroup.getResearchGroupId(), Map.of(), ResearchGroupDTO.class, 200);

            assertThat(result).isNotNull();
            assertThat(result.name()).isEqualTo("Machine Learning Lab");
            assertThat(result.head()).isEqualTo("Prof. Smith");
            assertThat(result.abbreviation()).isEqualTo("ML");
        }
    }

    @Nested
    class GetResearchGroupMembers {

        @Test
        void shouldReturnForbiddenWhenGroupIsWithdrawn() {
            ResearchGroup stored = researchGroupRepository.findByIdElseThrow(researchGroup.getResearchGroupId());
            stored.setState(ResearchGroupState.DRAFT);
            researchGroupRepository.save(stored);

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead(API_BASE_PATH + "/members", Map.of("pageNumber", "0", "pageSize", "10"), Void.class, 403);
        }

        @Test
        void shouldReturnOwnGroupMembersWhenProfessorListsMembers() {
            PageResponseDTO<UserShortDTO> result = api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead(
                    API_BASE_PATH + "/members",
                    Map.of("pageNumber", String.valueOf(DEFAULT_PAGE_NUMBER), "pageSize", String.valueOf(DEFAULT_PAGE_SIZE)),
                    new TypeReference<PageResponseDTO<UserShortDTO>>() {},
                    200
                );

            assertThat(result).isNotNull();
            assertThat(result.getContent()).isNotEmpty();

            List<UserShortDTO> contentList = new ArrayList<>(result.getContent());
            assertThat(contentList).anyMatch(user -> user.getUserId().equals(researchGroupUser.getUserId()));
            assertThat(contentList).hasSize(1);

            assertThat(contentList.get(0).getUserId()).isEqualTo(researchGroupUser.getUserId());
            assertThat(contentList.get(0).getEmail()).isEqualTo(researchGroupUser.getEmail());
        }
    }

    @Nested
    class RemoveMemberFromResearchGroup {

        @Test
        void shouldRemoveOnlyNamedMembershipWhenAdminNamesGroup() {
            User member = UserTestData.savedEmployee(userRepository, researchGroup);
            UserResearchGroupRole otherMembership = new UserResearchGroupRole();
            otherMembership.setUser(member);
            otherMembership.setResearchGroup(secondResearchGroup);
            otherMembership.setRole(UserRole.EMPLOYEE);
            userResearchGroupRoleRepository.save(otherMembership);

            api
                .with(JwtPostProcessors.jwtUser(UserTestData.saveAdmin(userRepository).getUserId(), "ROLE_ADMIN"))
                .deleteAndRead(
                    API_BASE_PATH + "/members/" + member.getUserId() + "?researchGroupId=" + secondResearchGroup.getResearchGroupId(),
                    null,
                    Void.class,
                    204
                );

            assertThat(userResearchGroupRoleRepository.findByUserAndResearchGroup(member, secondResearchGroup)).isEmpty();
            assertThat(userResearchGroupRoleRepository.findByUserAndResearchGroup(member, researchGroup)).isPresent();
        }

        @Test
        void shouldUnlinkMemberWhenProfessorRemovesMember() {
            User memberToRemove = UserTestData.savedProfessor(userRepository, researchGroup);

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .deleteAndRead(API_BASE_PATH + "/members/" + memberToRemove.getUserId(), null, Void.class, 204);

            assertThat(userResearchGroupRoleRepository.findByUserAndResearchGroup(memberToRemove, researchGroup)).isEmpty();
        }

        @Test
        void shouldAllowNewAccessRequestWhenRemovedMemberHadRequestedEmployeeAccess() {
            User memberToRemove = UserTestData.savedEmployee(userRepository, researchGroup);
            userSettingRepository.upsert(memberToRemove.getUserId(), "employeeAccessRequested", "true");

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .deleteAndRead(API_BASE_PATH + "/members/" + memberToRemove.getUserId(), null, Void.class, 204);

            ProfOnboardingDTO onboarding = api
                .with(JwtPostProcessors.jwtUser(memberToRemove.getUserId(), "ROLE_APPLICANT"))
                .getAndRead("/api/me/prof-onboarding", null, ProfOnboardingDTO.class, 200);
            assertThat(onboarding.accessRequestPending()).isFalse();
        }

        @Test
        void shouldReturnForbiddenWhenRemovingMemberOfOtherGroup() {
            User otherUser = UserTestData.savedProfessor(userRepository, secondResearchGroup);

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .deleteAndRead(API_BASE_PATH + "/members/" + otherUser.getUserId(), null, Void.class, 403);
        }

        @Test
        void shouldReturnForbiddenWhenRemoverIsOnlyEmployeeOfActiveGroup() {
            UserResearchGroupRole employeeRole = new UserResearchGroupRole();
            employeeRole.setUser(researchGroupUser);
            employeeRole.setResearchGroup(secondResearchGroup);
            employeeRole.setRole(UserRole.EMPLOYEE);
            userResearchGroupRoleRepository.save(employeeRole);

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"), request -> {
                    request.addHeader("X-Active-Research-Group-Id", secondResearchGroup.getResearchGroupId().toString());
                    return request;
                })
                .deleteAndRead(API_BASE_PATH + "/members/" + secondResearchGroupUser.getUserId(), null, Void.class, 403);
        }

        @Test
        void shouldRejectRemovalWhenProfessorRemovesSelf() {
            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .deleteAndRead(API_BASE_PATH + "/members/" + researchGroupUser.getUserId(), null, Void.class, 400);
        }
    }

    @Nested
    class UpdateResearchGroup {

        @Test
        void shouldUpdateResearchGroupWhenProfessorEditsOwnGroup() {
            ResearchGroupDTO updateDTO = ResearchGroupTestData.createResearchGroupDTO(
                "Updated ML Lab",
                "UML",
                "Prof. Smith",
                testDepartment.getDepartmentId(),
                "updated@ml.tum.de",
                "https://updated.ml.tum.de",
                "Updated description",
                "Arcisstr. 21",
                "80333",
                "Munich",
                ResearchGroupState.ACTIVE
            );

            ResearchGroupDTO result = api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .putAndRead(API_BASE_PATH + "/" + researchGroup.getResearchGroupId(), updateDTO, ResearchGroupDTO.class, 200);

            assertThat(result).isNotNull();
            assertThat(result.name()).isEqualTo("Updated ML Lab");
            assertThat(result.abbreviation()).isEqualTo("UML");
            assertThat(result.email()).isEqualTo("updated@ml.tum.de");
        }

        @ParameterizedTest
        @CsvSource(
            {
                "ROLE_EMPLOYEE, Renamed Lab, Prof. Smith, 403",
                "ROLE_PROFESSOR, Machine Learning Lab, Other Head, 403",
                "ROLE_PROFESSOR, other lab, Prof. Smith, 409",
            }
        )
        void shouldRejectUpdateWhenApprovedFieldsAreChanged(String role, String name, String head, int expectedStatus) {
            User user = role.equals("ROLE_EMPLOYEE") ? UserTestData.savedEmployee(userRepository, researchGroup) : researchGroupUser;
            ResearchGroupDTO updateDTO = ResearchGroupTestData.createResearchGroupDTO(
                name,
                "ML",
                head,
                null,
                "contact@ml.tum.de",
                null,
                null,
                null,
                null,
                null,
                null
            );

            api
                .with(JwtPostProcessors.jwtUser(user.getUserId(), role))
                .putAndRead(API_BASE_PATH + "/" + researchGroup.getResearchGroupId(), updateDTO, Void.class, expectedStatus);
        }

        @Test
        void shouldRejectUpdateWhenProfessorMovesGroupToOtherDepartment() {
            ResearchGroup stored = researchGroupRepository.findByIdElseThrow(researchGroup.getResearchGroupId());
            stored.setDepartment(testDepartment);
            researchGroupRepository.save(stored);
            Department otherDepartment = DepartmentTestData.saved(departmentRepository, "Mathematics", testSchool);
            ResearchGroupDTO updateDTO = ResearchGroupTestData.createResearchGroupDTO(
                "Machine Learning Lab",
                "ML",
                "Prof. Smith",
                otherDepartment.getDepartmentId(),
                null,
                null,
                null,
                null,
                null,
                null,
                null
            );

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .putAndRead(API_BASE_PATH + "/" + researchGroup.getResearchGroupId(), updateDTO, Void.class, 403);
        }
    }

    @Nested
    class CreateProfessorResearchGroupRequest {

        @Test
        void shouldCreateDraftGroupAndNotifyWhenProfessorRequestsGroup() {
            User requestUser = UserTestData.createUserWithoutResearchGroup(userRepository, "john.doe@tum.de", "John", "Doe", null);

            ResearchGroupRequestDTO request = new ResearchGroupRequestDTO(
                "Dr.",
                "John",
                "Doe",
                "ab12cde",
                "Dr. John Doe",
                "New Research Lab",
                testDepartment.getDepartmentId(),
                "NRL",
                "contact@newlab.tum.de",
                "https://newlab.tum.de",
                "Research on new topics",
                "Boltzmannstr. 3",
                "85748",
                "Garching"
            );

            ResearchGroupDTO result = api
                .with(JwtPostProcessors.jwtUser(requestUser.getUserId(), "ROLE_APPLICANT"))
                .postAndRead(API_BASE_PATH + "/professor-request", request, ResearchGroupDTO.class, 201);

            assertThat(result).isNotNull();
            assertThat(result.name()).isEqualTo("New Research Lab");
            assertThat(result.state()).isEqualTo(ResearchGroupState.DRAFT);
            assertThat(userRepository.findById(requestUser.getUserId()).orElseThrow().getUniversityId()).isNull();
            assertThat(result.abbreviation()).isEqualTo("NRL");

            ArgumentCaptor<Email> emailCaptor = ArgumentCaptor.forClass(Email.class);
            verify(asyncEmailSenderMock, times(1)).sendAsync(emailCaptor.capture());
            assertThat(emailCaptor.getValue().getCustomSubject()).isEqualTo("[TEST] New Research Group Request - New Research Lab");
        }

        @Test
        void shouldRejectProfessorRequestWhenUserIsAlreadyMember() {
            ResearchGroupRequestDTO request = ResearchGroupTestData.createResearchGroupRequest(
                "Another Group",
                testDepartment.getDepartmentId()
            );

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead(API_BASE_PATH + "/professor-request", request, Void.class, 400);
        }

        @Test
        void shouldReturnConflictWhenRequestedGroupNameExists() {
            User requestUser = UserTestData.createUserWithoutResearchGroup(userRepository, "req.exist@tum.de", "Req", "Exist", "req999");
            ResearchGroupRequestDTO request = ResearchGroupTestData.createResearchGroupRequest(
                researchGroup.getName(),
                testDepartment.getDepartmentId()
            );

            api
                .with(JwtPostProcessors.jwtUser(requestUser.getUserId(), "ROLE_APPLICANT"))
                .postAndRead(API_BASE_PATH + "/professor-request", request, Void.class, 409);
        }

        @Test
        void shouldRejectSecondProfessorRequestWhenFirstRequestIsPending() {
            User requestUser = UserTestData.createUserWithoutResearchGroup(userRepository, "twice@tum.de", "Twice", "Requester", "tw12ice");
            MvcTestClient asRequester = api.with(JwtPostProcessors.jwtUser(requestUser.getUserId(), "ROLE_APPLICANT"));
            asRequester.postAndRead(
                API_BASE_PATH + "/professor-request",
                ResearchGroupTestData.createResearchGroupRequest("First Lab", testDepartment.getDepartmentId()),
                ResearchGroupDTO.class,
                201
            );

            asRequester.postAndRead(
                API_BASE_PATH + "/professor-request",
                ResearchGroupTestData.createResearchGroupRequest("Second Lab", testDepartment.getDepartmentId()),
                Void.class,
                400
            );

            assertThat(researchGroupRepository.existsByNameIgnoreCase("Second Lab")).isFalse();
            ProfOnboardingDTO onboarding = asRequester.getAndRead("/api/me/prof-onboarding", null, ProfOnboardingDTO.class, 200);
            assertThat(onboarding.accessRequestPending()).isTrue();
        }
    }

    @Nested
    class CreateEmployeeResearchGroupRequest {

        @Test
        void shouldNotifyWhenEmployeeRequestsGroupAccess() {
            User employeeUser = UserTestData.createUserWithoutResearchGroup(
                userRepository,
                "employee@tum.de",
                "Employee",
                "User",
                "em11plp"
            );

            EmployeeResearchGroupRequestDTO request = new EmployeeResearchGroupRequestDTO("Prof. Smith");

            api
                .with(JwtPostProcessors.jwtUser(employeeUser.getUserId(), "ROLE_APPLICANT"))
                .postAndRead(API_BASE_PATH + "/employee-request", request, Void.class, 204);

            ArgumentCaptor<Email> emailCaptor = ArgumentCaptor.forClass(Email.class);
            verify(asyncEmailSenderMock, times(1)).sendAsync(emailCaptor.capture());
            assertThat(emailCaptor.getValue().getCustomSubject()).isEqualTo(
                "[TEST] Employee Research Group Access Request - employee@tum.de"
            );
        }

        @Test
        void shouldRejectSecondEmployeeRequestWhenFirstRequestIsPending() {
            User employeeUser = UserTestData.createUserWithoutResearchGroup(
                userRepository,
                "employee.twice@tum.de",
                "Employee",
                "Twice",
                "em33plp"
            );
            MvcTestClient asRequester = api.with(JwtPostProcessors.jwtUser(employeeUser.getUserId(), "ROLE_APPLICANT"));
            EmployeeResearchGroupRequestDTO request = new EmployeeResearchGroupRequestDTO("Prof. Smith");
            asRequester.postAndRead(API_BASE_PATH + "/employee-request", request, Void.class, 204);

            asRequester.postAndRead(API_BASE_PATH + "/employee-request", request, Void.class, 400);

            verify(asyncEmailSenderMock, times(1)).sendAsync(any(Email.class));
            ProfOnboardingDTO onboarding = asRequester.getAndRead("/api/me/prof-onboarding", null, ProfOnboardingDTO.class, 200);
            assertThat(onboarding.accessRequestPending()).isTrue();
        }
    }

    @Nested
    class GetResearchGroupsForAdmin {

        @Test
        void shouldFilterAdminListWhenSearchQueryGiven() {
            UUID adminUserId = UUID.randomUUID();
            PageResponseDTO<ResearchGroupAdminDTO> result = api
                .with(JwtPostProcessors.jwtUser(adminUserId, "ROLE_ADMIN"))
                .getAndRead(
                    API_BASE_PATH + "/admin",
                    Map.of(
                        "pageNumber",
                        String.valueOf(DEFAULT_PAGE_NUMBER),
                        "pageSize",
                        String.valueOf(DEFAULT_PAGE_SIZE),
                        "searchQuery",
                        "Machine",
                        "sortBy",
                        "createdAt",
                        "direction",
                        "DESC"
                    ),
                    new TypeReference<PageResponseDTO<ResearchGroupAdminDTO>>() {},
                    200
                );

            assertThat(result).isNotNull();
            assertThat(result.getContent()).isNotEmpty();
            assertThat(result.getContent().iterator().next().researchGroup()).contains("Machine");
        }
    }

    @Nested
    class GetAllProfessorsForAdmin {

        @Test
        void shouldReturnEveryProfessorWhenAdminListsProfessors() {
            UUID adminUserId = UUID.randomUUID();
            List<UserShortDTO> result = api
                .with(JwtPostProcessors.jwtUser(adminUserId, "ROLE_ADMIN"))
                .getAndRead(API_BASE_PATH + "/admin/professors", Map.of(), new TypeReference<List<UserShortDTO>>() {}, 200);

            assertThat(result).isNotNull();
            assertThat(result).hasSize(2);
            assertThat(result).anyMatch(u -> u.getUserId().equals(researchGroupUser.getUserId()));
            assertThat(result).anyMatch(u -> u.getUserId().equals(secondResearchGroupUser.getUserId()));
        }
    }

    @Nested
    class GetDraftResearchGroups {

        @Test
        void shouldReturnOnlyDraftGroupsWhenAdminListsDrafts() {
            ResearchGroup draftGroup = ResearchGroupTestData.savedAll(
                researchGroupRepository,
                "Draft Lab",
                "Prof. Draft",
                "draft@example.com",
                "DL",
                "Draft research",
                "contact@draft.tum.de",
                "80333",
                "Munich",
                "Draftstr. 1",
                "https://draft.tum.de",
                "DRAFT"
            );
            researchGroupRepository.save(draftGroup);

            UUID adminUserId = UUID.randomUUID();
            PageResponseDTO<ResearchGroupDTO> result = api
                .with(JwtPostProcessors.jwtUser(adminUserId, "ROLE_ADMIN"))
                .getAndRead(
                    API_BASE_PATH + "/draft",
                    Map.of("pageNumber", String.valueOf(DEFAULT_PAGE_NUMBER), "pageSize", String.valueOf(DEFAULT_PAGE_SIZE)),
                    new TypeReference<PageResponseDTO<ResearchGroupDTO>>() {},
                    200
                );

            assertThat(result).isNotNull();
            assertThat(result.getContent()).isNotEmpty();
            assertThat(result.getContent()).allMatch(rg -> rg.state() == ResearchGroupState.DRAFT);
        }
    }

    @Nested
    class ActivateResearchGroup {

        @Test
        void shouldActivateGroupWhenGroupIsDraft() {
            ResearchGroup draftGroup = ResearchGroupTestData.savedAll(
                researchGroupRepository,
                "Draft Lab for Activation",
                "Prof. Activation",
                "activate@example.com",
                "DLA",
                "Activation research",
                "contact@activate.tum.de",
                "80333",
                "Munich",
                "Activationstr. 1",
                "https://activate.tum.de",
                "DRAFT"
            );
            researchGroupRepository.save(draftGroup);

            User requester = UserTestData.createUserWithoutResearchGroup(userRepository, "requester@tum.de", "Re", "Quester", null);
            UserResearchGroupRole role = new UserResearchGroupRole();
            role.setUser(requester);
            role.setResearchGroup(draftGroup);
            role.setRole(UserRole.APPLICANT);
            userResearchGroupRoleRepository.save(role);

            UUID adminUserId = UUID.randomUUID();
            ResearchGroupDTO result = api
                .with(JwtPostProcessors.jwtUser(adminUserId, "ROLE_ADMIN"))
                .postAndRead(API_BASE_PATH + "/" + draftGroup.getResearchGroupId() + "/activate", null, ResearchGroupDTO.class, 200);

            assertThat(result).isNotNull();
            assertThat(result.state()).isEqualTo(ResearchGroupState.ACTIVE);
            ArgumentCaptor<Email> emailCaptor = ArgumentCaptor.forClass(Email.class);
            verify(asyncEmailSenderMock).sendAsync(emailCaptor.capture());
            assertThat(emailCaptor.getValue().getTo()).extracting(User::getUserId).containsExactly(requester.getUserId());
        }

        @Test
        void shouldReturnForbiddenWhenProfessorActivatesGroup() {
            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead(API_BASE_PATH + "/" + researchGroup.getResearchGroupId() + "/activate", null, Void.class, 403);
        }

        @Test
        void shouldRejectActivationWhenGroupIsAlreadyActive() {
            UUID adminUserId = UUID.randomUUID();
            api
                .with(JwtPostProcessors.jwtUser(adminUserId, "ROLE_ADMIN"))
                .postAndRead(API_BASE_PATH + "/" + researchGroup.getResearchGroupId() + "/activate", null, Void.class, 500);
        }
    }

    @Nested
    class DenyResearchGroup {

        @Test
        void shouldDenyGroupWhenGroupIsDraft() {
            ResearchGroup draftGroup = ResearchGroupTestData.savedAll(
                researchGroupRepository,
                "Draft Lab for Denial",
                "Prof. Denial",
                "deny@example.com",
                "DLD",
                "Denial research",
                "contact@deny.tum.de",
                "80333",
                "Munich",
                "Denialstr. 1",
                "https://deny.tum.de",
                "DRAFT"
            );
            researchGroupRepository.save(draftGroup);

            UUID adminUserId = UUID.randomUUID();
            ResearchGroupDTO result = api
                .with(JwtPostProcessors.jwtUser(adminUserId, "ROLE_ADMIN"))
                .postAndRead(API_BASE_PATH + "/" + draftGroup.getResearchGroupId() + "/deny", null, ResearchGroupDTO.class, 200);

            assertThat(result).isNotNull();
            assertThat(result.state()).isEqualTo(ResearchGroupState.DENIED);
        }

        @Test
        void shouldRejectDenialWhenGroupIsActive() {
            UUID adminUserId = UUID.randomUUID();
            api
                .with(JwtPostProcessors.jwtUser(adminUserId, "ROLE_ADMIN"))
                .postAndRead(API_BASE_PATH + "/" + researchGroup.getResearchGroupId() + "/deny", null, Void.class, 500);
        }
    }

    @Nested
    class WithdrawResearchGroup {

        @Test
        void shouldWithdrawGroupToDraftWhenGroupIsActive() {
            ResearchGroup activeGroup = ResearchGroupTestData.savedAll(
                researchGroupRepository,
                "Prof. Withdrawal",
                "Lab for Withdrawal",
                "LFW",
                "Munich",
                "Withdrawal research",
                "contact@withdraw.tum.de",
                "80333",
                "TUM",
                "Withdrawstr. 1",
                "https://withdraw.tum.de",
                "ACTIVE"
            );
            activeGroup.setState(ResearchGroupState.ACTIVE);
            researchGroupRepository.save(activeGroup);

            UUID adminUserId = UUID.randomUUID();
            ResearchGroupDTO result = api
                .with(JwtPostProcessors.jwtUser(adminUserId, "ROLE_ADMIN"))
                .postAndRead(API_BASE_PATH + "/" + activeGroup.getResearchGroupId() + "/withdraw", null, ResearchGroupDTO.class, 200);

            assertThat(result).isNotNull();
            assertThat(result.state()).isEqualTo(ResearchGroupState.DRAFT);
        }

        @Test
        void shouldRejectWithdrawalWhenGroupIsDraft() {
            ResearchGroup draftGroup = ResearchGroupTestData.savedAll(
                researchGroupRepository,
                "Draft Lab Withdraw",
                "Prof. Withdraw",
                "withdraw@example.com",
                "DLW",
                "Withdraw research",
                "contact@withdraw.tum.de",
                "80333",
                "Munich",
                "Withdrawstr. 1",
                "https://withdraw.tum.de",
                "DRAFT"
            );
            UUID adminUserId = UUID.randomUUID();
            api
                .with(JwtPostProcessors.jwtUser(adminUserId, "ROLE_ADMIN"))
                .postAndRead(API_BASE_PATH + "/" + draftGroup.getResearchGroupId() + "/withdraw", null, Void.class, 500);
        }
    }

    @Nested
    class CreateResearchGroupAsAdmin {

        @Test
        void shouldReturnNotFoundWhenHeadIsUnknownInKeycloak() {
            UUID adminUserID = UUID.randomUUID();
            when(keycloakUserService.findUserByUniversityId("none123")).thenReturn(Optional.empty());
            ResearchGroupRequestDTO requestDTO = new ResearchGroupRequestDTO(
                "Prof.",
                "Fail",
                "User",
                "none123",
                "Prof. Fail",
                "Fail Lab",
                testDepartment.getDepartmentId(),
                "fail@tum.de",
                "FL",
                "https://fail.tum.de",
                "Description",
                "Street",
                "12345",
                "City"
            );

            api
                .with(JwtPostProcessors.jwtUser(adminUserID, "ROLE_ADMIN"))
                .postAndRead(API_BASE_PATH + "/admin-create", requestDTO, Void.class, 404);
        }

        @Test
        void shouldProvisionHeadFromKeycloakWhenAdminCreatesGroup() {
            UUID adminUserID = UUID.randomUUID();
            UUID keycloakUserId = UUID.randomUUID();
            String universityId = "kc123ab";

            when(keycloakUserService.findUserByUniversityId(universityId)).thenReturn(
                Optional.of(new KeycloakUserDTO(keycloakUserId, "kc.user", "Key", "Cloak", "key.cloak@tum.de", universityId))
            );

            ResearchGroupRequestDTO requestDTO = new ResearchGroupRequestDTO(
                "Prof.",
                "Key",
                "Cloak",
                universityId,
                "Prof. Key Cloak",
                "Keycloak Provisioned Lab",
                testDepartment.getDepartmentId(),
                "keycloak.lab@tum.de",
                "KCL",
                "https://kcl.tum.de",
                "Description",
                "Street",
                "12345",
                "City"
            );

            ResearchGroupDTO result = api
                .with(JwtPostProcessors.jwtUser(adminUserID, "ROLE_ADMIN"))
                .postAndRead(API_BASE_PATH + "/admin-create", requestDTO, ResearchGroupDTO.class, 201);

            assertThat(result).isNotNull();
            assertThat(result.name()).isEqualTo("Keycloak Provisioned Lab");

            User createdUser = userRepository.findById(keycloakUserId).orElseThrow();
            assertThat(createdUser.getUniversityId()).isEqualTo(universityId);
            assertThat(createdUser.getEmail()).isEqualTo("key.cloak@tum.de");

            ResearchGroup createdGroup = researchGroupRepository.findByNameIgnoreCase("Keycloak Provisioned Lab").orElseThrow();

            assertThat(userResearchGroupRoleRepository.findByUserAndResearchGroup(createdUser, createdGroup))
                .isPresent()
                .get()
                .extracting(role -> role.getRole().name())
                .isEqualTo("PROFESSOR");
        }

        @Test
        void shouldRejectAdminCreateWhenHeadIsAlreadyInGroup() {
            UUID adminUserID = UUID.randomUUID();
            User userWithGroup = UserTestData.savedProfessor(userRepository, researchGroup);
            ResearchGroupRequestDTO requestDTO = new ResearchGroupRequestDTO(
                "Prof.",
                "Group",
                "User",
                userWithGroup.getUniversityId(),
                "Prof. Group",
                "Another Lab",
                testDepartment.getDepartmentId(),
                "group@tum.de",
                "AL",
                "https://group.tum.de",
                "Description",
                "Street",
                "12345",
                "City"
            );

            api
                .with(JwtPostProcessors.jwtUser(adminUserID, "ROLE_ADMIN"))
                .postAndRead(API_BASE_PATH + "/admin-create", requestDTO, Void.class, 400);
        }
    }

    /**
     * Exercises the repository query behind GET /api/users/available-for-research-group directly.
     * The endpoint itself delegates to {@link KeycloakUserService}, which is a mock in the test
     * context because it needs a live Keycloak admin client.
     */
    @Nested
    class AvailableUsersForResearchGroupQuery {

        @Test
        void shouldOfferEmployeesAndUnassignedUsersButNotProfessorsWhenTargetGroupIsGiven() {
            User otherEmployee = UserTestData.savedEmployee(userRepository, secondResearchGroup);
            User unassigned = UserTestData.createUserWithoutResearchGroup(userRepository, "free@tum.de", "Free", "Agent", "free01");

            List<User> available = userRepository.searchAvailableUsersForResearchGroup(null, researchGroup.getResearchGroupId(), false);

            assertThat(available)
                .extracting(User::getUserId)
                .contains(otherEmployee.getUserId(), unassigned.getUserId())
                .doesNotContain(secondResearchGroupUser.getUserId());
        }

        @Test
        void shouldOfferApplicantOnlyWhenCompleteEmailIsSearched() {
            User applicant = UserTestData.createUserWithoutResearchGroup(userRepository, "applicant@example.com", "Local", "Person", null);

            assertThat(userRepository.searchAvailableUsersForResearchGroup("applicant", null, false)).isEmpty();
            assertThat(userRepository.searchAvailableUsersForResearchGroup("applicant@example.com", null, false))
                .extracting(User::getUserId)
                .containsExactly(applicant.getUserId());
        }

        @Test
        void shouldOfferEmployeesButNotProfessorsWhenNoTargetGroupIsGiven() {
            User otherEmployee = UserTestData.savedEmployee(userRepository, secondResearchGroup);

            List<User> available = userRepository.searchAvailableUsersForResearchGroup(null, null, false);

            assertThat(available)
                .extracting(User::getUserId)
                .contains(otherEmployee.getUserId())
                .doesNotContain(secondResearchGroupUser.getUserId());
        }

        @Test
        void shouldExcludeEmployeeWhenExistingGroupMembersAreExcluded() {
            User otherEmployee = UserTestData.savedEmployee(userRepository, secondResearchGroup);

            List<User> available = userRepository.searchAvailableUsersForResearchGroup(null, null, true);

            assertThat(available).extracting(User::getUserId).doesNotContain(otherEmployee.getUserId());
        }
    }

    @Nested
    class AddMembersToResearchGroup {

        @Test
        void shouldAddMemberWhenProfessorAddsToOwnGroup() {
            User userToAdd = UserTestData.createUserWithoutResearchGroup(userRepository, "add.me@tum.de", "Add", "Me", "add123");
            KeycloakUserDTO kcUser = UserTestData.kcUserFrom(userToAdd);
            AddMembersToResearchGroupDTO dto = new AddMembersToResearchGroupDTO(List.of(kcUser), researchGroup.getResearchGroupId(), null);

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead(API_BASE_PATH + "/members", dto, Void.class, 204);

            User updatedUser = userRepository.findById(userToAdd.getUserId()).orElseThrow();
            assertThat(userResearchGroupRoleRepository.findByUserAndResearchGroup(updatedUser, researchGroup)).isPresent();
        }

        @Test
        void shouldCreateUserWhenAddedMemberDoesNotExistLocally() {
            UUID randomId = UUID.randomUUID();
            KeycloakUserDTO kcUser = UserTestData.newKeycloakUser(randomId, null, "New", "User", "new.user@tum.de", "ab12abc");
            when(keycloakUserService.findUserByUniversityId("ab12abc")).thenReturn(Optional.of(kcUser));
            AddMembersToResearchGroupDTO dto = new AddMembersToResearchGroupDTO(List.of(kcUser), researchGroup.getResearchGroupId(), null);

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead(API_BASE_PATH + "/members", dto, Void.class, 204);

            User created = userRepository.findById(randomId).orElseThrow();
            assertThat(userResearchGroupRoleRepository.findByUserAndResearchGroup(created, researchGroup)).isPresent();
            assertThat(created.getEmail()).isEqualTo("new.user@tum.de");
        }

        @Test
        void shouldKeepAccountUnchangedWhenRequestCarriesOtherDataForIt() {
            User applicant = UserTestData.createUserWithoutResearchGroup(userRepository, "applicant@example.com", "Local", "Person", null);
            UUID directoryId = UUID.randomUUID();
            when(keycloakUserService.findUserByUniversityId("ab12abc")).thenReturn(
                Optional.of(UserTestData.newKeycloakUser(directoryId, null, "New", "User", "new.user@tum.de", "ab12abc"))
            );
            KeycloakUserDTO forged = UserTestData.newKeycloakUser(applicant.getUserId(), null, "X", "Y", "other@example.com", "ab12abc");
            AddMembersToResearchGroupDTO dto = new AddMembersToResearchGroupDTO(List.of(forged), researchGroup.getResearchGroupId(), null);

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead(API_BASE_PATH + "/members", dto, Void.class, 204);

            User unchanged = userRepository.findById(applicant.getUserId()).orElseThrow();
            assertThat(unchanged.getEmail()).isEqualTo("applicant@example.com");
            assertThat(unchanged.getUniversityId()).isNull();
            assertThat(userResearchGroupRoleRepository.findByUserAndResearchGroup(unchanged, researchGroup)).isEmpty();
            assertThat(userRepository.findById(directoryId)).isPresent();
        }

        @ParameterizedTest
        @ValueSource(strings = { "", "ab12abc" })
        void shouldReturnNotFoundWhenAddedPersonIsUnknown(String universityId) {
            KeycloakUserDTO unknown = UserTestData.newKeycloakUser(UUID.randomUUID(), null, "X", "Y", "other@example.com", universityId);
            AddMembersToResearchGroupDTO dto = new AddMembersToResearchGroupDTO(List.of(unknown), researchGroup.getResearchGroupId(), null);

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead(API_BASE_PATH + "/members", dto, Void.class, 404);
        }

        @Test
        void shouldReturnForbiddenAndKeepRoleWhenAddedUserIsAdmin() {
            User admin = UserTestData.saveAdmin(userRepository);
            KeycloakUserDTO entry = UserTestData.newKeycloakUser(admin.getUserId(), null, "A", "B", admin.getEmail(), null);
            AddMembersToResearchGroupDTO dto = new AddMembersToResearchGroupDTO(List.of(entry), researchGroup.getResearchGroupId(), null);

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead(API_BASE_PATH + "/members", dto, Void.class, 403);

            assertThat(userResearchGroupRoleRepository.findAllByUser(admin))
                .singleElement()
                .satisfies(role -> assertThat(role.getRole()).isEqualTo(UserRole.ADMIN));
        }

        /**
         * The authorization check runs before the entity lookup, so an unknown group ID returns 403 (the user is not a
         * member) rather than 404.
         */
        @Test
        void shouldReturnForbiddenAndKeepUserWhenGroupDoesNotExist() {
            User userToAdd = UserTestData.createUserWithoutResearchGroup(userRepository, "add.fail@tum.de", "Add", "Fail", "fail123");
            KeycloakUserDTO kcUser = UserTestData.kcUserFrom(userToAdd);
            UUID nonExistentGroupId = UUID.randomUUID();
            AddMembersToResearchGroupDTO dto = new AddMembersToResearchGroupDTO(List.of(kcUser), nonExistentGroupId, null);

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead(API_BASE_PATH + "/members", dto, Void.class, 403);

            User unchangedUser = userRepository.findById(userToAdd.getUserId()).orElseThrow();
            assertThat(userResearchGroupRoleRepository.findAllByUser(unchangedUser)).isEmpty();
            assertThat(unchangedUser.getEmail()).isEqualTo("add.fail@tum.de");
        }

        @Test
        void shouldRejectWholeRequestWhenOneSelectedUserIsProfessorOfAnotherGroup() {
            User plainUser = UserTestData.createUserWithoutResearchGroup(userRepository, "plain@tum.de", "Plain", "User", "plain01");
            AddMembersToResearchGroupDTO dto = new AddMembersToResearchGroupDTO(
                List.of(UserTestData.kcUserFrom(plainUser), UserTestData.kcUserFrom(secondResearchGroupUser)),
                researchGroup.getResearchGroupId(),
                UserRole.EMPLOYEE
            );

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead(API_BASE_PATH + "/members", dto, Void.class, 400);

            assertThat(userResearchGroupRoleRepository.findAllByUser(plainUser)).isEmpty();
        }

        @Test
        void shouldAddMemberWhenUserIsEmployeeOfAnotherGroup() {
            User otherEmployee = UserTestData.savedEmployee(userRepository, secondResearchGroup);
            AddMembersToResearchGroupDTO dto = new AddMembersToResearchGroupDTO(
                List.of(UserTestData.kcUserFrom(otherEmployee)),
                researchGroup.getResearchGroupId(),
                UserRole.EMPLOYEE
            );

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead(API_BASE_PATH + "/members", dto, Void.class, 204);

            assertThat(userResearchGroupRoleRepository.findByUserAndResearchGroup(otherEmployee, researchGroup)).isPresent();
        }

        @Test
        void shouldAddProfessorOfAnotherGroupWhenAdminAssignsProfessorRole() {
            KeycloakUserDTO kcUser = UserTestData.kcUserFrom(secondResearchGroupUser);
            AddMembersToResearchGroupDTO dto = new AddMembersToResearchGroupDTO(
                List.of(kcUser),
                researchGroup.getResearchGroupId(),
                UserRole.PROFESSOR
            );
            User adminUser = UserTestData.saveAdmin(userRepository);

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .postAndRead(API_BASE_PATH + "/members", dto, Void.class, 204);

            assertThat(userResearchGroupRoleRepository.findByUserAndResearchGroup(secondResearchGroupUser, researchGroup))
                .get()
                .satisfies(role -> assertThat(role.getRole()).isEqualTo(UserRole.PROFESSOR));
        }

        @Test
        void shouldReturnForbiddenWhenEmployeeAddsMember() {
            User employee = UserTestData.savedEmployee(userRepository, researchGroup);
            User userToAdd = UserTestData.createUserWithoutResearchGroup(userRepository, "prof.byemp@tum.de", "Prof", "ByEmp", "pbe001");
            AddMembersToResearchGroupDTO dto = new AddMembersToResearchGroupDTO(
                List.of(UserTestData.kcUserFrom(userToAdd)),
                researchGroup.getResearchGroupId(),
                UserRole.PROFESSOR
            );

            api
                .with(JwtPostProcessors.jwtUser(employee.getUserId(), "ROLE_EMPLOYEE"))
                .postAndRead(API_BASE_PATH + "/members", dto, Void.class, 403);

            assertThat(userResearchGroupRoleRepository.findByUserAndResearchGroup(userToAdd, researchGroup)).isEmpty();
        }

        @Test
        void shouldReturnForbiddenWhenProfessorAddsMemberToOtherGroup() {
            User userToAdd = UserTestData.createUserWithoutResearchGroup(userRepository, "emp.othergroup@tum.de", "Emp", "Other", "eog001");
            AddMembersToResearchGroupDTO dto = new AddMembersToResearchGroupDTO(
                List.of(UserTestData.kcUserFrom(userToAdd)),
                secondResearchGroup.getResearchGroupId(),
                UserRole.EMPLOYEE
            );

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead(API_BASE_PATH + "/members", dto, Void.class, 403);

            assertThat(userResearchGroupRoleRepository.findByUserAndResearchGroup(userToAdd, secondResearchGroup)).isEmpty();
        }

        @Test
        void shouldReturnForbiddenWhenProfessorAssignsProfessorRole() {
            User userToAdd = UserTestData.createUserWithoutResearchGroup(userRepository, "prof.byprof@tum.de", "Prof", "ByProf", "pbp001");
            AddMembersToResearchGroupDTO dto = new AddMembersToResearchGroupDTO(
                List.of(UserTestData.kcUserFrom(userToAdd)),
                researchGroup.getResearchGroupId(),
                UserRole.PROFESSOR
            );

            api
                .with(JwtPostProcessors.jwtUser(researchGroupUser.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead(API_BASE_PATH + "/members", dto, Void.class, 403);

            assertThat(userResearchGroupRoleRepository.findByUserAndResearchGroup(userToAdd, researchGroup)).isEmpty();
        }

        @Test
        void shouldDefaultToEmployeeWhenRoleNull() {
            User userToAdd = UserTestData.createUserWithoutResearchGroup(userRepository, "emp.default@tum.de", "Emp", "Default", "emp001");
            KeycloakUserDTO kcUser = UserTestData.kcUserFrom(userToAdd);
            AddMembersToResearchGroupDTO dto = new AddMembersToResearchGroupDTO(List.of(kcUser), researchGroup.getResearchGroupId(), null);
            User adminUser = UserTestData.saveAdmin(userRepository);

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .postAndRead(API_BASE_PATH + "/members", dto, Void.class, 204);

            User updatedUser = userRepository.findById(userToAdd.getUserId()).orElseThrow();
            assertThat(userResearchGroupRoleRepository.findAllByUser(updatedUser)).anyMatch(
                role ->
                    role.getRole() == UserRole.EMPLOYEE &&
                    role.getResearchGroup() != null &&
                    role.getResearchGroup().getResearchGroupId().equals(researchGroup.getResearchGroupId())
            );
        }
    }
}
