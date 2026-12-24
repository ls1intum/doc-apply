package de.tum.cit.aet.usermanagement.service;

import de.tum.cit.aet.core.constants.Language;
import de.tum.cit.aet.core.dto.PageDTO;
import de.tum.cit.aet.core.dto.PageResponseDTO;
import de.tum.cit.aet.core.dto.SortDTO;
import de.tum.cit.aet.core.exception.AccessDeniedException;
import de.tum.cit.aet.core.exception.AlreadyMemberOfResearchGroupException;
import de.tum.cit.aet.core.exception.BadRequestException;
import de.tum.cit.aet.core.exception.EntityNotFoundException;
import de.tum.cit.aet.core.exception.InvalidParameterException;
import de.tum.cit.aet.core.exception.OperationNotAllowedException;
import de.tum.cit.aet.core.exception.ResourceAlreadyExistsException;
import de.tum.cit.aet.core.service.CurrentUserService;
import de.tum.cit.aet.core.util.HtmlSanitizer;
import de.tum.cit.aet.core.util.PageUtil;
import de.tum.cit.aet.core.util.StringUtil;
import de.tum.cit.aet.notification.constants.EmailType;
import de.tum.cit.aet.notification.dto.ResearchGroupEmailContextDTO;
import de.tum.cit.aet.notification.service.AsyncEmailSender;
import de.tum.cit.aet.notification.service.mail.Email;
import de.tum.cit.aet.usermanagement.constants.ResearchGroupState;
import de.tum.cit.aet.usermanagement.constants.UserRole;
import de.tum.cit.aet.usermanagement.domain.Department;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.domain.UserResearchGroupRole;
import de.tum.cit.aet.usermanagement.dto.*;
import de.tum.cit.aet.usermanagement.repository.DepartmentRepository;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.usermanagement.repository.UserResearchGroupRoleRepository;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

/**
 * Service for managing research groups.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ResearchGroupService {

    private static final String EMPLOYEE_ACCESS_REQUESTED = "employeeAccessRequested";

    private final UserRepository userRepository;
    private final CurrentUserService currentUserService;
    private final ResearchGroupRepository researchGroupRepository;
    private final DepartmentRepository departmentRepository;

    private final UserResearchGroupRoleRepository userResearchGroupRoleRepository;
    private final KeycloakUserService keycloakUserService;
    private final AsyncEmailSender emailSender;
    private final UserSettingService userSettingService;

    @Value("${aet.contact-email:docapply.aet@xcit.tum.de}")
    private String supportEmail;

    @Value("${aet.environment:}")
    private String environmentName;

    /**
     * Get all members of the current user's research group.
     *
     * @param pageDTO pagination information
     * @return paginated list of research group members
     */
    public PageResponseDTO<UserShortDTO> getResearchGroupMembers(PageDTO pageDTO) {
        // 1) Page the user IDs of the current user's research group first, to avoid the N+1 query problem
        UUID researchGroupId = currentUserService.getResearchGroupIdIfMember();

        Pageable pageable = PageRequest.of(pageDTO.pageNumber(), pageDTO.pageSize());
        Page<UUID> userIdsPage = userRepository.findUserIdsByResearchGroupId(researchGroupId, pageable);

        if (userIdsPage.isEmpty()) {
            return new PageResponseDTO<>(List.of(), 0L);
        }

        // 2) Fetch the full user data with collections for the paged IDs
        UUID currentUserId = currentUserService.getUserId();
        List<User> members = userRepository.findUsersWithRolesByIdsForResearchGroup(userIdsPage.getContent(), currentUserId);

        return new PageResponseDTO<>(members.stream().map(UserShortDTO::new).toList(), userIdsPage.getTotalElements());
    }

    /**
     * Get all professors of the current user's research group.
     *
     * @return list of professors in the current research group
     */
    public List<UserShortDTO> getResearchGroupProfessors() {
        UUID researchGroupId = currentUserService.getResearchGroupIdIfMember();
        List<UUID> userIds = userRepository.findUserIdsByResearchGroupId(researchGroupId);
        if (userIds.isEmpty()) {
            return List.of();
        }

        UUID currentUserId = currentUserService.getUserId();
        List<User> members = userRepository.findUsersWithRolesByIdsForResearchGroup(userIds, currentUserId);
        return members
            .stream()
            .map(UserShortDTO::new)
            .filter(dto -> dto.getRoles() != null && dto.getRoles().contains(UserRole.PROFESSOR))
            .toList();
    }

    /**
     * Get every professor across all research groups. Intended for admin views that need a global
     * professor picker (e.g. the All Applications filter dropdown).
     *
     * @return list of all users with the PROFESSOR role
     */
    public List<UserShortDTO> getAllProfessorsForAdmin() {
        return userRepository.findAllProfessors().stream().map(UserShortDTO::new).toList();
    }

    /**
     * Get all members of the research group by id.
     *
     * @param researchGroupId the ID of the research group
     * @param pageDTO pagination information
     * @return paginated list of research group members
     */
    public PageResponseDTO<UserShortDTO> getResearchGroupMembersById(UUID researchGroupId, PageDTO pageDTO) {
        // 1) Page the user IDs first, to avoid the N+1 query problem
        Pageable pageable = PageRequest.of(pageDTO.pageNumber(), pageDTO.pageSize());
        Page<UUID> userIdsPage = userRepository.findUserIdsByResearchGroupId(researchGroupId, pageable);

        if (userIdsPage.isEmpty()) {
            return new PageResponseDTO<>(List.of(), 0L);
        }

        // 2) Fetch the full user data for the paged IDs; a null current user ID orders them alphabetically
        //    without pinning any user first
        List<User> members = userRepository.findUsersWithRolesByIdsForResearchGroup(userIdsPage.getContent(), null);

        return new PageResponseDTO<>(members.stream().map(UserShortDTO::new).toList(), userIdsPage.getTotalElements());
    }

    /**
     * Removes a member from the current user's research group.
     * This operation removes both associated roles and direct research group membership.
     * @param userId the ID of the user to remove from the research group
     * @param researchGroupId the group to remove the user from; only used for admins, who may leave it out
     * @throws EntityNotFoundException if the user is not found or not in the same research group
     */
    @Transactional
    public void removeMemberFromResearchGroup(UUID userId, UUID researchGroupId) {
        // 1) Load the user to remove
        User userToRemove = userRepository
            .findWithResearchGroupRolesByUserId(userId)
            .orElseThrow(() -> EntityNotFoundException.forId("User", userId));

        // 2) Resolve the active research group for the current request; non-admins must
        //    also be a professor of the group the target user belongs to
        UUID activeGroupId = currentUserService.isAdmin() ? researchGroupId : currentUserService.getResearchGroupIdIfProfessor();

        if (!currentUserService.isAdmin()) {
            boolean sharesGroup = userToRemove
                .getResearchGroupRoles()
                .stream()
                .anyMatch(
                    role ->
                        role.getResearchGroup() != null &&
                        activeGroupId != null &&
                        activeGroupId.equals(role.getResearchGroup().getResearchGroupId())
                );
            if (!sharesGroup) {
                throw new AccessDeniedException("User is not a member of your research group");
            }
        }

        // 3) Prevent removing oneself
        UUID currentUserId = currentUserService.getUserId();
        if (userId.equals(currentUserId)) {
            throw new BadRequestException("Cannot remove yourself from the research group");
        }

        // 4) Determine which group to detach from: for non-admins it's the active group,
        //    for admins the named group, or without one the user's first PROFESSOR/EMPLOYEE membership
        ResearchGroup groupToRemoveFrom = null;
        if (activeGroupId != null) {
            groupToRemoveFrom = userToRemove
                .getResearchGroupRoles()
                .stream()
                .map(UserResearchGroupRole::getResearchGroup)
                .filter(rg -> rg != null && activeGroupId.equals(rg.getResearchGroupId()))
                .findFirst()
                .orElse(null);
        } else {
            groupToRemoveFrom = userToRemove
                .getResearchGroupRoles()
                .stream()
                .filter(role -> role.getRole() == UserRole.PROFESSOR || role.getRole() == UserRole.EMPLOYEE)
                .map(UserResearchGroupRole::getResearchGroup)
                .filter(rg -> rg != null)
                .findFirst()
                .orElse(null);
        }

        // 5) Turn the role in that group back into an applicant role and clear any open employee access request
        if (groupToRemoveFrom != null) {
            ResearchGroup target = groupToRemoveFrom;
            userResearchGroupRoleRepository
                .findByUserAndResearchGroup(userToRemove, target)
                .ifPresent(role -> {
                    role.setRole(UserRole.APPLICANT);
                    role.setResearchGroup(null);
                    userResearchGroupRoleRepository.save(role);
                });
            userSettingService.setBool(userToRemove.getUserId(), EMPLOYEE_ACCESS_REQUESTED, false);
        }
    }

    /**
     * Retrieves a research group by its ID.
     *
     * @param researchGroupId the ID of the research group to retrieve
     * @return the research group DTO
     */
    public ResearchGroupDTO getResearchGroup(UUID researchGroupId) {
        ResearchGroup researchGroup = researchGroupRepository.findByIdElseThrow(researchGroupId);
        currentUserService.isAdminOrMemberOf(researchGroupId);
        return ResearchGroupDTO.getFromEntity(researchGroup);
    }

    /**
     * Retrieves the details of a research group by its ID.
     * Only users belonging to the research group can access its details.
     * @param researchGroupId the unique identifier of the research group
     * @return a {@link ResearchGroupLargeDTO} containing detailed information about
     *         the research group
     * @throws EntityNotFoundException if the research group is not found or user
     *                                 doesn't have access
     */

    public ResearchGroupLargeDTO getResearchGroupDetails(UUID researchGroupId) {
        currentUserService.isAdminOrMemberOf(researchGroupId);
        ResearchGroup researchGroup = researchGroupRepository
            .findById(researchGroupId)
            .orElseThrow(() -> EntityNotFoundException.forId("ResearchGroup", researchGroupId));

        return new ResearchGroupLargeDTO(
            HtmlSanitizer.sanitize(researchGroup.getDescription()),
            researchGroup.getEmail(),
            researchGroup.getWebsite(),
            researchGroup.getStreet(),
            researchGroup.getPostalCode(),
            researchGroup.getCity()
        );
    }

    /**
     * Retrieves all research groups.
     *
     * @param pageDTO the pagination parameters
     * @return list of all research group DTOs
     */
    public PageResponseDTO<ResearchGroupDTO> getAllResearchGroups(PageDTO pageDTO) {
        Pageable pageable = PageRequest.of(pageDTO.pageNumber(), pageDTO.pageSize(), Sort.by(Sort.Direction.ASC, "name"));
        Page<ResearchGroup> page = researchGroupRepository.findByState(ResearchGroupState.ACTIVE, pageable);
        return new PageResponseDTO<>(page.get().map(ResearchGroupDTO::getFromEntity).toList(), page.getTotalElements());
    }

    /**
     * Updates an existing research group.
     *
     * @param researchGroupId the ID of the research group to update
     * @param researchGroupDTO the research group data to apply
     * @return the updated research group DTO
     */
    public ResearchGroupDTO updateResearchGroup(UUID researchGroupId, ResearchGroupDTO researchGroupDTO) {
        currentUserService.isAdminOrMemberOf(researchGroupId);
        ResearchGroup researchGroup = researchGroupRepository.findByIdElseThrow(researchGroupId);
        assertCanChangeApprovedFields(researchGroup, researchGroupDTO);
        updateEntityFromDTO(researchGroup, researchGroupDTO);
        ResearchGroup updatedResearchGroup = researchGroupRepository.save(researchGroup);
        return ResearchGroupDTO.getFromEntity(updatedResearchGroup);
    }

    /**
     * Protects the fields an admin approved. Only admins may change the head or move the group to a different
     * department; a new name additionally needs a professor of the group and must not be taken.
     *
     * @param researchGroup the group as it is stored
     * @param dto           the requested values
     */
    private void assertCanChangeApprovedFields(ResearchGroup researchGroup, ResearchGroupDTO dto) {
        boolean nameChanged = !dto.name().equals(researchGroup.getName());
        boolean headChanged = !dto.head().equals(researchGroup.getHead());
        boolean departmentChanged =
            dto.departmentId() != null &&
            researchGroup.getDepartment() != null &&
            !dto.departmentId().equals(researchGroup.getDepartment().getDepartmentId());

        if ((headChanged || departmentChanged) && !currentUserService.isAdmin()) {
            throw new AccessDeniedException("Only admins can change the head or department of a research group.");
        }
        if (nameChanged) {
            currentUserService.assertAdminOrProfessorOf(researchGroup.getResearchGroupId());
            boolean onlyCaseChanged = dto.name().equalsIgnoreCase(researchGroup.getName());
            if (!onlyCaseChanged && researchGroupRepository.existsByNameIgnoreCase(dto.name())) {
                throw new ResourceAlreadyExistsException("Research group with name '" + dto.name() + "' already exists");
            }
        }
    }

    /**
     * Updates a ResearchGroup entity with values from the provided DTO.
     * Includes department updates when departmentId is provided.
     */
    private void updateEntityFromDTO(ResearchGroup entity, ResearchGroupDTO dto) {
        entity.setName(dto.name());
        entity.setAbbreviation(dto.abbreviation());
        entity.setHead(dto.head());
        entity.setEmail(dto.email());
        entity.setWebsite(dto.website());
        entity.setDescription(HtmlSanitizer.sanitize(dto.description()));
        entity.setStreet(dto.street());
        entity.setPostalCode(dto.postalCode());
        entity.setCity(dto.city());

        if (dto.departmentId() != null) {
            Department department = departmentRepository.findByIdElseThrow(dto.departmentId());
            entity.setDepartment(department);
        }
    }

    /**
     * Populates a ResearchGroup entity with values from a ResearchGroupRequestDTO.
     * Normalizes name, abbreviation, and universityId fields.
     * Fetches and sets the department from the provided departmentId.
     *
     * @param entity the research group entity to populate
     * @param request the request DTO containing the data
     * @throws EntityNotFoundException if the department does not exist
     */
    private void populateResearchGroupFromRequest(ResearchGroup entity, ResearchGroupRequestDTO request) {
        entity.setName(StringUtil.normalize(request.researchGroupName(), false));
        entity.setUniversityId(StringUtil.normalize(request.universityId(), false));
        entity.setHead(request.researchGroupHead());
        entity.setAbbreviation(StringUtil.normalize(request.abbreviation(), false));
        entity.setEmail(request.contactEmail());
        entity.setWebsite(request.website());

        Department department = departmentRepository.findByIdElseThrow(request.departmentId());
        entity.setDepartment(department);

        entity.setDescription(HtmlSanitizer.sanitize(request.description()));
        entity.setStreet(request.street());
        entity.setPostalCode(request.postalCode());
        entity.setCity(request.city());
    }

    /**
     * Activates a DRAFT research group (admin only).
     * Changes the state from DRAFT to ACTIVE, allowing the research group to be used.
     * This operation can only be performed on research groups in DRAFT state.
     *
     * @param researchGroupId the unique identifier of the research group to activate
     * @return the activated research group with updated state
     * @throws EntityNotFoundException if the research group does not exist
     * @throws IllegalStateException if the research group is not in DRAFT state
     */
    @Transactional
    public ResearchGroup activateResearchGroup(UUID researchGroupId) {
        ResearchGroup group = researchGroupRepository.findByIdElseThrow(researchGroupId);
        if (group.getState() != ResearchGroupState.DRAFT && group.getState() != ResearchGroupState.DENIED) {
            throw new IllegalStateException("Only DRAFT or DENIED groups can be activated");
        }
        group.setState(ResearchGroupState.ACTIVE);
        ResearchGroup saved = researchGroupRepository.save(group);

        Set<UserResearchGroupRole> roles = userResearchGroupRoleRepository.findAllByResearchGroup(group);

        if (roles.isEmpty()) {
            log.warn("Expected at least 1 user for draft research group {}, found none", researchGroupId);
        }

        roles
            .stream()
            .filter(role -> role.getRole() == UserRole.APPLICANT)
            .forEach(role -> {
                role.setRole(UserRole.PROFESSOR);
                userResearchGroupRoleRepository.save(role);
                sendApprovedResearchGroupEmail(role.getUser(), saved);
            });

        return saved;
    }

    /**
     * Denies a DRAFT research group (admin only).
     * Changes the state from DRAFT to DENIED, preventing the research group from being used.
     * This operation can only be performed on research groups in DRAFT state.
     *
     * @param researchGroupId the unique identifier of the research group to deny
     * @return the denied research group with updated state
     * @throws EntityNotFoundException if the research group does not exist
     * @throws IllegalStateException if the research group is not in DRAFT state
     */
    @Transactional
    public ResearchGroup denyResearchGroup(UUID researchGroupId) {
        ResearchGroup group = researchGroupRepository.findByIdElseThrow(researchGroupId);
        if (group.getState() != ResearchGroupState.DRAFT) {
            throw new IllegalStateException("Only DRAFT groups can be denied");
        }
        group.setState(ResearchGroupState.DENIED);
        return researchGroupRepository.save(group);
    }

    /**
     * Withdraws an ACTIVE research group back to DRAFT state (admin only).
     * Changes the state from ACTIVE to DRAFT, allowing the research group to be reviewed again.
     * This operation can only be performed on research groups in ACTIVE state.
     *
     * @param researchGroupId the unique identifier of the research group to withdraw
     * @return the withdrawn research group with updated state
     * @throws EntityNotFoundException if the research group does not exist
     * @throws IllegalStateException if the research group is not in ACTIVE state
     */
    @Transactional
    public ResearchGroup withdrawResearchGroup(UUID researchGroupId) {
        ResearchGroup group = researchGroupRepository.findByIdElseThrow(researchGroupId);
        if (group.getState() != ResearchGroupState.ACTIVE) {
            throw new IllegalStateException("Only ACTIVE groups can be withdrawn");
        }
        group.setState(ResearchGroupState.DRAFT);
        return researchGroupRepository.save(group);
    }

    /**
     * Retrieves research groups for admin view with filtering, sorting, and pagination.
     *
     * @param pageDTO the pagination parameters
     * @param filterDTO the filter parameters including status and search query
     * @param sortDTO the sorting parameters
     *
     * @return a paginated response containing research groups matching the criteria
     */
    public PageResponseDTO<ResearchGroupAdminDTO> getResearchGroupsForAdmin(
        PageDTO pageDTO,
        AdminResearchGroupFilterDTO filterDTO,
        SortDTO sortDTO
    ) {
        Pageable pageable = PageUtil.createPageRequest(pageDTO, sortDTO, PageUtil.ColumnMapping.RESEARCH_GROUPS_ADMIN, true);
        String normalizedSearchQuery = StringUtil.normalizeSearchQuery(filterDTO.getSearchQuery());

        Page<ResearchGroupAdminDTO> pageResult = researchGroupRepository.findAllForAdmin(
            filterDTO.getStatus(),
            normalizedSearchQuery,
            pageable
        );
        return new PageResponseDTO<>(pageResult.getContent(), pageResult.getTotalElements());
    }

    /**
     * Gets all DRAFT research groups for admin review.
     * Returns a paginated list of research groups that are waiting for admin approval.
     * Research groups are sorted by name in ascending order.
     *
     * @param pageDTO pagination information including page number and page size
     * @return paginated response containing DRAFT research groups and total count
     */
    public PageResponseDTO<ResearchGroupDTO> getDraftResearchGroups(PageDTO pageDTO) {
        Pageable pageable = PageRequest.of(pageDTO.pageNumber(), pageDTO.pageSize(), Sort.by(Sort.Direction.ASC, "name"));
        Page<ResearchGroup> page = researchGroupRepository.findByState(ResearchGroupState.DRAFT, pageable);
        return new PageResponseDTO<>(page.get().map(ResearchGroupDTO::getFromEntity).toList(), page.getTotalElements());
    }

    /**
     * Creates a research group request from a professor during onboarding.
     * The research group starts in DRAFT state and needs admin approval.
     * The professor is associated with the research group using the provided universityId and assigned the APPLICANT role.
     * An email notification is sent to support/administrators to review the new research group request.
     * A user who is already a PROFESSOR or EMPLOYEE of an existing group cannot request a new one.
     *
     * @param request the professor's research group request
     * @return the created research group in DRAFT state
     */
    @Transactional
    public ResearchGroup createProfessorResearchGroupRequest(ResearchGroupRequestDTO request) {
        User currentUser = currentUserService.getUser();

        boolean alreadyMember = currentUser
            .getResearchGroupRoles()
            .stream()
            .anyMatch(
                role -> role.getResearchGroup() != null && (role.getRole() == UserRole.PROFESSOR || role.getRole() == UserRole.EMPLOYEE)
            );
        if (alreadyMember) {
            throw new AlreadyMemberOfResearchGroupException("User already belongs to a research group");
        }
        assertNoPendingAccessRequest();

        if (researchGroupRepository.existsByNameIgnoreCase(request.researchGroupName())) {
            throw new ResourceAlreadyExistsException("Research group with name '" + request.researchGroupName() + "' already exists");
        }

        ResearchGroup researchGroup = new ResearchGroup();
        populateResearchGroupFromRequest(researchGroup, request);
        researchGroup.setState(ResearchGroupState.DRAFT);

        ResearchGroup saved = researchGroupRepository.save(researchGroup);

        boolean universityIdConfirmed = linkUniversityIdFromDirectory(currentUser, request.universityId());

        ensureUserRoleInGroup(currentUser, saved, UserRole.APPLICANT);

        notifySupportOfNewResearchGroupRequest(saved, universityIdConfirmed);

        return saved;
    }

    /**
     * Checks whether the current user has asked for access to the professor area and still waits for an admin, either
     * with a research group request that is not yet approved or with an employee access request.
     *
     * @return whether an access request of the current user is still pending
     */
    public boolean hasPendingAccessRequest() {
        return (
            userSettingService.getBool(EMPLOYEE_ACCESS_REQUESTED) ||
            userResearchGroupRoleRepository.existsByUserUserIdAndResearchGroupState(
                currentUserService.getUserId(),
                ResearchGroupState.DRAFT
            )
        );
    }

    /**
     * Rejects a second access request of the current user while the first one still waits for an admin.
     *
     * @throws OperationNotAllowedException if the current user already has a pending access request
     */
    private void assertNoPendingAccessRequest() {
        if (hasPendingAccessRequest()) {
            throw new OperationNotAllowedException("User already has a pending research group access request");
        }
    }

    /**
     * Creates a research group directly as ACTIVE state (admin only).
     * Associated with professor submitted in the request using universityId, creating a local user from
     * Keycloak data if needed. The admin create flow is for users who are not yet running a group, so a
     * professor who is already a PROFESSOR or EMPLOYEE of any group is rejected.
     *
     * @param request the research group creation request
     * @return the created research group in ACTIVE state
     */
    @Transactional
    public ResearchGroup createResearchGroupAsAdmin(ResearchGroupRequestDTO request) {
        if (researchGroupRepository.existsByNameIgnoreCase(request.researchGroupName())) {
            throw new ResourceAlreadyExistsException("Research group with name '" + request.researchGroupName() + "' already exists");
        }

        User professor = resolveDirectoryUser(request.universityId());

        ResearchGroup existingMembership = professor
            .getResearchGroupRoles()
            .stream()
            .filter(
                role -> role.getResearchGroup() != null && (role.getRole() == UserRole.PROFESSOR || role.getRole() == UserRole.EMPLOYEE)
            )
            .map(UserResearchGroupRole::getResearchGroup)
            .findFirst()
            .orElse(null);
        if (existingMembership != null) {
            throw new AlreadyMemberOfResearchGroupException(
                "User with universityId '%s' is already a member of research group '%s'".formatted(
                    request.universityId(),
                    existingMembership.getName()
                )
            );
        }

        ResearchGroup researchGroup = new ResearchGroup();
        populateResearchGroupFromRequest(researchGroup, request);
        researchGroup.setState(ResearchGroupState.ACTIVE);

        ResearchGroup saved;
        try {
            saved = researchGroupRepository.save(researchGroup);
        } catch (DataIntegrityViolationException e) {
            throw new ResourceAlreadyExistsException("Research group with name '" + request.researchGroupName() + "' already exists");
        }

        ensureUserRoleInGroup(professor, saved, UserRole.PROFESSOR);

        return saved;
    }

    /**
     * Resolves a person from the university directory and returns their local account. The directory decides who
     * holds a university ID, never the request or the value stored on a local account.
     *
     * @param universityId the university ID of the person
     * @return the managed local user
     * @throws EntityNotFoundException        if the directory does not know the university ID
     * @throws ResourceAlreadyExistsException if a different local account carries the university ID
     */
    private User resolveDirectoryUser(String universityId) {
        // 1) Ask the directory for the person
        String normalizedUniversityId = StringUtil.normalize(universityId, false);
        KeycloakUserDTO directoryUser = keycloakUserService
            .findUserByUniversityId(normalizedUniversityId)
            .orElseThrow(() -> new EntityNotFoundException("User with universityId '%s' not found".formatted(normalizedUniversityId)));

        // 2) The directory identity must not be claimed by another local account
        boolean claimedByOtherAccount = userRepository
            .findByUniversityIdIgnoreCase(normalizedUniversityId)
            .filter(user -> !user.getUserId().equals(directoryUser.id()))
            .isPresent();
        if (claimedByOtherAccount) {
            throw new ResourceAlreadyExistsException("The universityId is linked to a different account");
        }

        // 3) Reuse the account of that identity and only add the missing university ID, or create it
        return userRepository
            .findById(directoryUser.id())
            .map(user -> {
                if (user.getUniversityId() == null) {
                    user.setUniversityId(StringUtil.normalize(directoryUser.universityId(), false));
                }
                return userRepository.save(user);
            })
            .orElseGet(() -> createLocalUserFromKeycloak(directoryUser));
    }

    /**
     * Creates the local account of a person who is not known locally yet.
     *
     * @param keycloakUser the person as the university directory describes them
     * @return the created user
     */
    private User createLocalUserFromKeycloak(KeycloakUserDTO keycloakUser) {
        User user = new User();
        user.setUserId(keycloakUser.id());
        user.setEmail(StringUtil.normalize(keycloakUser.email(), true));
        user.setFirstName(StringUtil.normalize(keycloakUser.firstName(), false));
        user.setLastName(StringUtil.normalize(keycloakUser.lastName(), false));
        user.setUniversityId(StringUtil.normalize(keycloakUser.universityId(), false));
        user.setSelectedLanguage("en");
        return userRepository.save(user);
    }

    /**
     * Creates an employee research group access request during onboarding.
     * Sends an email to support/administrators with user information and professor name.
     * This is a temporary solution until the employee role is implemented.
     *
     * @param request the employee's research group request containing professor name
     */
    @Transactional
    public void createEmployeeResearchGroupRequest(EmployeeResearchGroupRequestDTO request) {
        User currentUser = currentUserService.getUser();
        assertNoPendingAccessRequest();

        String emailBody = String.format(
            """
            <html>
            <body>
                <h2>Employee Research Group Access Request</h2>
                <p>A user has requested access to a research group as an employee.</p>

                <h3>User Information:</h3>
                <ul>
                    <li><strong>Name:</strong> %s %s</li>
                    <li><strong>Email:</strong> %s</li>
                    <li><strong>User ID:</strong> %s</li>
                    <li><strong>University ID:</strong> %s</li>
                </ul>

                <h3>Professor Information:</h3>
                <ul>
                    <li><strong>Professor Name:</strong> %s</li>
                </ul>

                <p>Please assign this user to the appropriate research group.</p>
            </body>
            </html>
            """,
            escapeOrDefault(currentUser.getFirstName(), "N/A"),
            escapeOrDefault(currentUser.getLastName(), "N/A"),
            escapeOrDefault(currentUser.getEmail(), "N/A"),
            currentUser.getUserId(),
            escapeOrDefault(currentUser.getUniversityId(), "Not provided"),
            escapeOrDefault(request.professorName(), "N/A")
        );

        User support = new User();
        support.setEmail(supportEmail);
        support.setSelectedLanguage(Language.ENGLISH.getCode());

        Email email = Email.builder()
            .to(support)
            .customSubject(buildSubjectWithEnvironment("Employee Research Group Access Request - " + currentUser.getEmail()))
            .customBody(emailBody)
            .sendAlways(true)
            .language(Language.ENGLISH)
            .content(currentUser)
            .build();

        emailSender.sendAsync(email);
        userSettingService.setBool(EMPLOYEE_ACCESS_REQUESTED, true);
    }

    /**
     * Adds multiple members to a research group.
     *
     * Verifies that the current user is an admin or a professor of the target research group
     * before proceeding. TUM users are resolved through the university directory and created locally when they
     * are not known yet; all other users must already have a local account. The user is then
     * assigned to the specified research group with the role specified on the DTO (defaulting
     * to {@link UserRole#EMPLOYEE} when none is supplied). An email notification is sent only
     * if the user is newly created or if their research group assignment has changed.
     *
     * @param dto the payload describing which users to add, the target research group and the
     *            role to assign to each user
     * @throws AccessDeniedException                 if the current user is neither an admin nor a professor of the
     *                                               target group, or requests the PROFESSOR role without being an admin
     * @throws InvalidParameterException             if the requested role is neither {@link UserRole#EMPLOYEE}
     *                                               nor {@link UserRole#PROFESSOR}
     * @throws AlreadyMemberOfResearchGroupException if a user already belongs to the target group, or would
     *                                               become an employee while leading another group
     */
    @Transactional
    public void addMembersToResearchGroup(AddMembersToResearchGroupDTO dto) {
        // 1) Resolve the requested role and the target group, and reject callers who are neither an
        //    admin nor a professor of that group; only admins may grant PROFESSOR
        UserRole targetRole = dto.roleOrDefault();
        if (targetRole != UserRole.EMPLOYEE && targetRole != UserRole.PROFESSOR) {
            throw new InvalidParameterException("Only EMPLOYEE or PROFESSOR roles can be assigned via add-members.");
        }

        UUID researchGroupId = dto.researchGroupId();
        List<KeycloakUserDTO> keycloakUsers = dto.keycloakUsers();
        UUID targetGroupId = researchGroupId != null ? researchGroupId : currentUserService.getResearchGroupIdIfMember();
        currentUserService.assertAdminOrProfessorOf(targetGroupId);
        if (targetRole == UserRole.PROFESSOR && !currentUserService.isAdmin()) {
            throw new AccessDeniedException("Only admins can add professors to a research group.");
        }
        ResearchGroup researchGroup = researchGroupRepository.findByIdElseThrow(targetGroupId);

        for (KeycloakUserDTO keycloakUser : keycloakUsers) {
            // 2) Resolve the person: TUM users through the university directory, everyone else by their local account.
            //    Only the identifiers of the request are used, so it cannot change or invent an account
            boolean isDirectoryUser = keycloakUser.universityId() != null && !keycloakUser.universityId().isBlank();
            User user = isDirectoryUser
                ? resolveDirectoryUser(keycloakUser.universityId())
                : userRepository.findById(keycloakUser.id()).orElseThrow(() -> EntityNotFoundException.forId("User", keycloakUser.id()));

            // 3) Reject admins, users who already belong to this group, and, when adding an employee, professors of
            //    another group: they keep global PROFESSOR authority, so their permissions would be ambiguous
            if (userResearchGroupRoleRepository.existsByUserAndRole(user, UserRole.ADMIN)) {
                throw new AccessDeniedException("Admins cannot be added to a research group.");
            }
            if (userResearchGroupRoleRepository.existsByUserAndResearchGroup(user, researchGroup)) {
                throw new AlreadyMemberOfResearchGroupException(
                    "User '%s %s' is already a member of this research group.".formatted(user.getFirstName(), user.getLastName())
                );
            }
            if (
                targetRole == UserRole.EMPLOYEE &&
                userResearchGroupRoleRepository.existsByUserAndRoleAndResearchGroupIsNotNull(user, UserRole.PROFESSOR)
            ) {
                throw new AlreadyMemberOfResearchGroupException(
                    "User '%s %s' is a professor of another research group.".formatted(user.getFirstName(), user.getLastName())
                );
            }

            // 4) Give them the requested role in the target group, which also settles an open employee access request
            ensureUserRoleInGroup(user, researchGroup, targetRole);
            userSettingService.setBool(user.getUserId(), EMPLOYEE_ACCESS_REQUESTED, false);

            // 5) Tell the user they were added to the group
            sendWelcomeToResearchGroupEmail(user, researchGroup);
        }
    }

    /**
     * Ensures a user has a specific role within a research group.
     * If the user already has a role in the group, it will be updated to the new role if different.
     * If the user has no role in the group, a role without a research group (the applicant role, never the admin
     * role) is reused when present; otherwise a new role mapping is created.
     *
     * @param user          The user to assign the role to.
     * @param researchGroup The research group for the role.
     * @param targetRole    The role to assign (e.g., PROFESSOR, APPLICANT).
     */
    private void ensureUserRoleInGroup(User user, ResearchGroup researchGroup, UserRole targetRole) {
        Optional<UserResearchGroupRole> existingRole = userResearchGroupRoleRepository.findByUserAndResearchGroup(user, researchGroup);

        if (existingRole.isPresent()) {
            UserResearchGroupRole role = existingRole.get();
            boolean changed = false;
            if (role.getRole() != targetRole) {
                role.setRole(targetRole);
                changed = true;
            }
            if (
                role.getResearchGroup() == null || !role.getResearchGroup().getResearchGroupId().equals(researchGroup.getResearchGroupId())
            ) {
                role.setResearchGroup(researchGroup);
                changed = true;
            }
            if (role.getUser() == null || !role.getUser().getUserId().equals(user.getUserId())) {
                role.setUser(user);
                changed = true;
            }
            if (changed) {
                userResearchGroupRoleRepository.save(role);
            }
        } else {
            Optional<UserResearchGroupRole> roleWithoutGroup = userResearchGroupRoleRepository
                .findAllByUser(user)
                .stream()
                .filter(role -> role.getResearchGroup() == null && role.getRole() != UserRole.ADMIN)
                .findFirst();

            if (roleWithoutGroup.isPresent()) {
                UserResearchGroupRole role = roleWithoutGroup.get();
                role.setUser(user);
                role.setResearchGroup(researchGroup);
                role.setRole(targetRole);
                userResearchGroupRoleRepository.save(role);
            } else {
                UserResearchGroupRole newRole = new UserResearchGroupRole();
                newRole.setUser(user);
                newRole.setResearchGroup(researchGroup);
                newRole.setRole(targetRole);
                userResearchGroupRoleRepository.save(newRole);
            }
        }
    }

    /**
     * Stores the university ID on the user's account if the directory confirms that it belongs to them.
     *
     * @param user         the signed-in user
     * @param universityId the university ID the user entered
     * @return whether the directory confirmed the university ID
     */
    private boolean linkUniversityIdFromDirectory(User user, String universityId) {
        boolean confirmed = keycloakUserService
            .findUserByUniversityId(universityId)
            .filter(directoryUser -> user.getUserId().equals(directoryUser.id()))
            .isPresent();
        if (confirmed && user.getUniversityId() == null) {
            user.setUniversityId(StringUtil.normalize(universityId, false));
            userRepository.save(user);
        }
        return confirmed;
    }

    private void notifySupportOfNewResearchGroupRequest(ResearchGroup rg, boolean universityIdConfirmed) {
        String emailBody = String.format(
            """
            <html>
            <body>
                <h2>New Research Group Request</h2>
                <p>A new research group has been requested and is awaiting approval.</p>

                <p>%s</p>

                <p>Please review and approve or deny this research group request in the admin panel.</p>
            </body>
            </html>
            """,
            universityIdConfirmed
                ? "The university ID in the request belongs to the account that sent it."
                : "The university ID in the request could not be confirmed for the account that sent it. Please check who sent it."
        );

        User support = new User();
        support.setEmail(supportEmail);
        support.setSelectedLanguage(Language.ENGLISH.getCode());

        Email email = Email.builder()
            .to(support)
            .customSubject(buildSubjectWithEnvironment("New Research Group Request - " + rg.getName()))
            .customBody(emailBody)
            .sendAlways(true)
            .language(Language.ENGLISH)
            .build();

        emailSender.sendAsync(email);
    }

    /**
     * Sends a welcome email to a user who has been added to a new research group.
     *
     * @param user          The user who was added.
     * @param researchGroup The research group they were added to.
     */
    private void sendWelcomeToResearchGroupEmail(User user, ResearchGroup researchGroup) {
        Language language = user.getSelectedLanguage() != null ? Language.fromCode(user.getSelectedLanguage()) : Language.ENGLISH;

        Email email = Email.builder()
            .to(user)
            .language(language)
            .emailType(EmailType.RESEARCH_GROUP_MEMBER_ADDED)
            .content(ResearchGroupEmailContextDTO.fromEntities(user, researchGroup))
            .researchGroup(researchGroup)
            .build();

        emailSender.sendAsync(email);
    }

    private static String escapeOrDefault(String value, String fallback) {
        return value == null ? fallback : HtmlUtils.htmlEscape(value, StandardCharsets.UTF_8.name());
    }

    /**
     * Sends a welcome email to the professor whose research group was approved.
     *
     * @param prof          The professor who was approved.
     * @param researchGroup The research group that was approved.
     */
    private void sendApprovedResearchGroupEmail(User prof, ResearchGroup researchGroup) {
        Language language = prof.getSelectedLanguage() != null ? Language.fromCode(prof.getSelectedLanguage()) : Language.ENGLISH;

        Email email = Email.builder()
            .to(prof)
            .language(language)
            .emailType(EmailType.RESEARCH_GROUP_APPROVED)
            .content(ResearchGroupEmailContextDTO.fromEntities(prof, researchGroup))
            .researchGroup(researchGroup)
            .build();

        emailSender.sendAsync(email);
    }

    private String buildSubjectWithEnvironment(String subject) {
        if (environmentName == null || environmentName.isBlank()) {
            return subject;
        }
        return "[" + environmentName.toUpperCase() + "] " + subject;
    }
}
