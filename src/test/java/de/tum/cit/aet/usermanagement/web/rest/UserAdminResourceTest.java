package de.tum.cit.aet.usermanagement.web.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.usermanagement.constants.UserRole;
import de.tum.cit.aet.usermanagement.domain.DeletedUser;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.domain.UserResearchGroupRole;
import de.tum.cit.aet.usermanagement.dto.AdminUserOverviewDTO;
import de.tum.cit.aet.usermanagement.dto.CreateUserDTO;
import de.tum.cit.aet.usermanagement.dto.ImportUserDTO;
import de.tum.cit.aet.usermanagement.dto.KeycloakUserDTO;
import de.tum.cit.aet.usermanagement.dto.UpdateUserDTO;
import de.tum.cit.aet.usermanagement.repository.DeletedUserRepository;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.usermanagement.repository.UserResearchGroupRoleRepository;
import de.tum.cit.aet.usermanagement.service.KeycloakUserService;
import de.tum.cit.aet.usermanagement.service.UserService;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.MvcTestClient;
import de.tum.cit.aet.utility.PageResponse;
import de.tum.cit.aet.utility.security.JwtPostProcessors;
import de.tum.cit.aet.utility.testdata.ResearchGroupTestData;
import de.tum.cit.aet.utility.testdata.UserTestData;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.core.type.TypeReference;

/**
 * Integration tests for {@link de.tum.cit.aet.usermanagement.web.UserAdminResource}.
 * Verifies admin success and professor 403 paths plus validation/auth edge cases.
 */
class UserAdminResourceTest extends AbstractResourceTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    DeletedUserRepository deletedUserRepository;

    @Autowired
    ResearchGroupRepository researchGroupRepository;

    @Autowired
    UserResearchGroupRoleRepository userResearchGroupRoleRepository;

    @Autowired
    UserService userService;

    @Autowired
    KeycloakUserService keycloakUserService;

    @Autowired
    DatabaseCleaner databaseCleaner;

    @Autowired
    MvcTestClient api;

    ResearchGroup researchGroup;
    User adminUser;
    User professor;

    @BeforeEach
    void setup() {
        databaseCleaner.clean();
        reset(userService, keycloakUserService);
        api.withoutPostProcessors();

        researchGroup = ResearchGroupTestData.savedAll(
            researchGroupRepository,
            "Prof. Doe",
            "Algorithms Group",
            "ALG",
            "Munich",
            "We do cool stuff",
            "alg@example.com",
            "80333",
            "CIT",
            "Arcisstr. 21",
            "https://alg.tum.de",
            "ACTIVE"
        );

        adminUser = UserTestData.saveAdmin(userRepository);
        professor = UserTestData.saveProfessor(researchGroup, userRepository);
    }

    @Nested
    class GetAllUsers {

        @Test
        void shouldReturnUsersWhenUserIsAdmin() {
            PageResponse<AdminUserOverviewDTO> page = api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .getAndRead("/api/admin/users", Map.of("pageNumber", "0", "pageSize", "10"), new TypeReference<>() {}, 200);

            assertThat(page.content()).isNotNull();
            assertThat(page.totalElements()).isGreaterThanOrEqualTo(1);
        }

        @Test
        void shouldReturnForbiddenWhenUserIsProfessor() {
            api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .getAndRead("/api/admin/users", Map.of("pageNumber", "0", "pageSize", "10"), Void.class, 403);
        }
    }

    @Nested
    class GetUserById {

        @Test
        void shouldReturnNotFoundWhenUserIsUnknown() {
            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .getAndRead("/api/admin/users/" + UUID.randomUUID(), null, Void.class, 404);
        }
    }

    @Nested
    class DeleteUser {

        @Test
        void shouldRejectDeleteWhenAdminDeletesOwnAccount() {
            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .deleteAndRead("/api/admin/users/" + adminUser.getUserId(), null, Void.class, 400);
        }
    }

    @Nested
    class CreateUser {

        @Test
        void shouldCreateLocalUserWithoutKeycloakWhenEmailIsNew() {
            User created = UserTestData.savedUser(userRepository);
            doReturn(Optional.empty()).when(userService).findByEmail("new.user@tum.de");
            doReturn(created).when(userService).provisionExternalUser("new.user@tum.de", "New", "User");
            doReturn(true).when(userService).setLocalPassword(created.getUserId().toString(), "supersecure1");

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .postAndRead("/api/admin/users", createPayload(), Void.class, 201);

            verify(userService).provisionExternalUser("new.user@tum.de", "New", "User");
            verify(userService).setLocalPassword(created.getUserId().toString(), "supersecure1");
            verifyNoInteractions(keycloakUserService);
        }

        /**
         * The user service stays unstubbed, because the real create path has to run for the rollback to mean anything.
         * The payload asks for a group-bound role without a research group, which setPrimaryRole refuses after the user
         * exists.
         */
        @Test
        void shouldRollBackUserWhenRequestedRoleIsRejected() {
            Map<String, Object> payload = new HashMap<>();
            payload.put("firstName", "Half");
            payload.put("lastName", "Created");
            payload.put("email", "half.created@example.com");
            payload.put("password", "supersecure1");
            payload.put("primaryRole", "PROFESSOR");

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .postAndRead("/api/admin/users", payload, Void.class, 400);

            assertThat(userRepository.findTopByEmailIgnoreCaseOrderByCreatedAtAsc("half.created@example.com")).isEmpty();
        }

        @Test
        void shouldRejectCreateWhenEmailBelongsToExistingAccount() {
            doReturn(Optional.of(professor)).when(userService).findByEmail("new.user@tum.de");

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .postAndRead("/api/admin/users", createPayload(), Void.class, 400);

            verify(userService, never()).provisionExternalUser(anyString(), anyString(), anyString());
            verify(userService, never()).setLocalPassword(anyString(), anyString());
        }

        private CreateUserDTO createPayload() {
            return new CreateUserDTO(
                "New",
                "User",
                "new.user@tum.de",
                "supersecure1",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
            );
        }
    }

    @Nested
    class ImportUser {

        @Test
        void shouldImportTumMemberWhenUniversityIdIsKnown() {
            User imported = UserTestData.savedUser(userRepository);
            KeycloakUserDTO kcUser = new KeycloakUserDTO(imported.getUserId(), "kc.user", "Key", "Cloak", "key.cloak@tum.de", "ab12cde");
            when(keycloakUserService.findUserByUniversityId("ab12cde")).thenReturn(Optional.of(kcUser));
            doReturn(imported).when(userService).upsertUser(imported.getUserId().toString(), "key.cloak@tum.de", "Key", "Cloak");

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .postAndRead("/api/admin/users/import", new ImportUserDTO("ab12cde", null, null), Void.class, 201);

            verify(keycloakUserService).findUserByUniversityId("ab12cde");
            assertThat(userRepository.findById(imported.getUserId()).orElseThrow().getUniversityId()).isEqualTo("ab12cde");
        }

        @Test
        void shouldAssignRequestedRoleWhenImporting() {
            User imported = UserTestData.savedUser(userRepository);
            KeycloakUserDTO kcUser = new KeycloakUserDTO(imported.getUserId(), "kc.prof", "Key", "Cloak", "kc.prof@tum.de", "cd34efg");
            when(keycloakUserService.findUserByUniversityId("cd34efg")).thenReturn(Optional.of(kcUser));
            doReturn(imported).when(userService).upsertUser(imported.getUserId().toString(), "kc.prof@tum.de", "Key", "Cloak");

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .postAndRead(
                    "/api/admin/users/import",
                    new ImportUserDTO("cd34efg", UserRole.PROFESSOR, researchGroup.getResearchGroupId()),
                    Void.class,
                    201
                );

            assertThat(userResearchGroupRoleRepository.findAllByUser(imported))
                .singleElement()
                .satisfies(role -> {
                    assertThat(role.getRole()).isEqualTo(UserRole.PROFESSOR);
                    assertThat(role.getResearchGroup().getResearchGroupId()).isEqualTo(researchGroup.getResearchGroupId());
                });
        }

        @Test
        void shouldClearDeletionMarkerWhenSamePersonIsImportedAgain() {
            User imported = UserTestData.savedUser(userRepository);
            DeletedUser tombstone = new DeletedUser();
            tombstone.setUserId(imported.getUserId());
            tombstone.setDeletedAt(LocalDateTime.now(ZoneOffset.UTC));
            deletedUserRepository.saveAndFlush(tombstone);

            KeycloakUserDTO kcUser = new KeycloakUserDTO(imported.getUserId(), "kc.back", "Key", "Cloak", "kc.back@tum.de", "gh78ijk");
            when(keycloakUserService.findUserByUniversityId("gh78ijk")).thenReturn(Optional.of(kcUser));
            doReturn(imported).when(userService).upsertUser(imported.getUserId().toString(), "kc.back@tum.de", "Key", "Cloak");

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .postAndRead("/api/admin/users/import", new ImportUserDTO("gh78ijk", null, null), Void.class, 201);

            assertThat(deletedUserRepository.findById(imported.getUserId())).isEmpty();
        }

        @Test
        void shouldReturnNotFoundWhenUniversityIdIsUnknownInKeycloak() {
            when(keycloakUserService.findUserByUniversityId("zz99zzz")).thenReturn(Optional.empty());

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .postAndRead("/api/admin/users/import", new ImportUserDTO("zz99zzz", null, null), Void.class, 404);
        }
    }

    private static UserResearchGroupRole roleOf(User user, ResearchGroup group, UserRole role) {
        UserResearchGroupRole mapping = new UserResearchGroupRole();
        mapping.setUser(user);
        mapping.setResearchGroup(group);
        mapping.setRole(role);
        return mapping;
    }

    @Nested
    class UpdateUser {

        @Test
        void shouldUpdateProfileFieldsWhenNoRoleIsGiven() {
            User target = UserTestData.savedUser(userRepository);
            UpdateUserDTO dto = new UpdateUserDTO(
                "Renamed",
                null,
                "+49 89 0000",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
            );

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .putAndRead("/api/admin/users/" + target.getUserId(), dto, Void.class, 200);

            User reloaded = userRepository.findById(target.getUserId()).orElseThrow();
            assertThat(reloaded.getFirstName()).isEqualTo("Renamed");
            assertThat(reloaded.getPhoneNumber()).isEqualTo("+49 89 0000");
            verify(userService, never()).setPrimaryRole(target.getUserId(), null, null);
        }

        @Test
        void shouldReplaceAdminRoleWhenUserBecomesProfessor() {
            User target = UserTestData.saveAdmin(userRepository);

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .putAndRead(
                    "/api/admin/users/" + target.getUserId(),
                    roleUpdate(UserRole.PROFESSOR, researchGroup.getResearchGroupId()),
                    Void.class,
                    200
                );

            assertThat(userResearchGroupRoleRepository.findAllByUser(target))
                .extracting(UserResearchGroupRole::getRole)
                .containsExactly(UserRole.PROFESSOR);
        }

        @Test
        void shouldKeepOtherResearchGroupMembershipsWhenChangingRole() {
            ResearchGroup otherGroup = ResearchGroupTestData.saved(researchGroupRepository);
            User target = UserTestData.savedProfessor(userRepository, researchGroup);
            userResearchGroupRoleRepository.save(roleOf(target, otherGroup, UserRole.EMPLOYEE));
            UpdateUserDTO dto = roleUpdate(UserRole.EMPLOYEE, researchGroup.getResearchGroupId());

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .putAndRead("/api/admin/users/" + target.getUserId(), dto, Void.class, 200);

            assertThat(userResearchGroupRoleRepository.findAllByUser(target))
                .extracting(role -> role.getResearchGroup().getResearchGroupId(), UserResearchGroupRole::getRole)
                .containsExactlyInAnyOrder(
                    tuple(researchGroup.getResearchGroupId(), UserRole.EMPLOYEE),
                    tuple(otherGroup.getResearchGroupId(), UserRole.EMPLOYEE)
                );
        }

        @Test
        void shouldIgnoreUniversityIdWhenUpdatingLocalAccount() {
            User target = UserTestData.createUserWithoutResearchGroup(userRepository, "local.only@example.com", "Local", "Only", null);

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .putAndRead(
                    "/api/admin/users/" + target.getUserId(),
                    Map.of("firstName", "Renamed", "universityId", "ab12cde"),
                    Void.class,
                    200
                );

            User updated = userRepository.findById(target.getUserId()).orElseThrow();
            assertThat(updated.getFirstName()).isEqualTo("Renamed");
            assertThat(updated.getUniversityId()).isNull();
        }

        @Test
        void shouldClearAllResearchGroupsWhenNewRoleHasNoGroup() {
            ResearchGroup otherGroup = ResearchGroupTestData.saved(researchGroupRepository);
            User target = UserTestData.savedProfessor(userRepository, researchGroup);
            userResearchGroupRoleRepository.save(roleOf(target, otherGroup, UserRole.EMPLOYEE));
            UpdateUserDTO dto = roleUpdate(UserRole.APPLICANT, null);

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .putAndRead("/api/admin/users/" + target.getUserId(), dto, Void.class, 200);

            assertThat(userResearchGroupRoleRepository.findAllByUser(target))
                .singleElement()
                .satisfies(role -> {
                    assertThat(role.getRole()).isEqualTo(UserRole.APPLICANT);
                    assertThat(role.getResearchGroup()).isNull();
                });
        }

        @Test
        void shouldRecordDeletionMarkerWhenAdminDeletesUser() {
            User target = UserTestData.savedUser(userRepository);

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .deleteAndRead("/api/admin/users/" + target.getUserId(), null, Void.class, 204);

            assertThat(userRepository.findById(target.getUserId())).isEmpty();
            assertThat(deletedUserRepository.findById(target.getUserId())).isPresent();
        }

        @Test
        void shouldRejectRoleChangeWhenAdminUpdatesOwnAccount() {
            UpdateUserDTO dto = roleUpdate(UserRole.APPLICANT, null);

            api
                .with(JwtPostProcessors.jwtUser(adminUser.getUserId(), "ROLE_ADMIN"))
                .putAndRead("/api/admin/users/" + adminUser.getUserId(), dto, Void.class, 400);

            verify(userService, never()).setPrimaryRole(adminUser.getUserId(), UserRole.APPLICANT, null);
        }

        private UpdateUserDTO roleUpdate(UserRole role, UUID researchGroupId) {
            return new UpdateUserDTO(null, null, null, null, null, null, null, null, null, null, null, role, researchGroupId);
        }
    }
}
