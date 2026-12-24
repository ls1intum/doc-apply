package de.tum.cit.aet.core.retention;

import de.tum.cit.aet.application.domain.Application;
import de.tum.cit.aet.application.repository.ApplicationRepository;
import de.tum.cit.aet.core.config.UserRetentionProperties;
import de.tum.cit.aet.core.constants.Language;
import de.tum.cit.aet.core.documents.service.DocumentService;
import de.tum.cit.aet.core.repository.ImageRepository;
import de.tum.cit.aet.core.service.ImageService;
import de.tum.cit.aet.core.service.UserDataExportService;
import de.tum.cit.aet.evaluation.repository.ApplicationReviewRepository;
import de.tum.cit.aet.evaluation.repository.InternalCommentRepository;
import de.tum.cit.aet.evaluation.repository.RatingRepository;
import de.tum.cit.aet.interview.repository.InterviewSlotRepository;
import de.tum.cit.aet.interview.repository.IntervieweeRepository;
import de.tum.cit.aet.job.constants.JobState;
import de.tum.cit.aet.job.repository.JobRepository;
import de.tum.cit.aet.notification.constants.EmailType;
import de.tum.cit.aet.notification.repository.EmailSettingRepository;
import de.tum.cit.aet.notification.repository.EmailTemplateRepository;
import de.tum.cit.aet.notification.service.AsyncEmailSender;
import de.tum.cit.aet.notification.service.mail.Email;
import de.tum.cit.aet.usermanagement.constants.UserRole;
import de.tum.cit.aet.usermanagement.domain.DeletedUser;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.domain.UserResearchGroupRole;
import de.tum.cit.aet.usermanagement.repository.AppRefreshTokenRepository;
import de.tum.cit.aet.usermanagement.repository.ApplicantRepository;
import de.tum.cit.aet.usermanagement.repository.DeletedUserRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.usermanagement.repository.UserResearchGroupRoleRepository;
import de.tum.cit.aet.usermanagement.repository.UserSettingRepository;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialUserEntity;
import org.springframework.security.web.webauthn.management.PublicKeyCredentialUserEntityRepository;
import org.springframework.security.web.webauthn.management.UserCredentialRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserRetentionService {

    private final UserRetentionProperties userRetentionProperties;

    private final UserRepository userRepository;

    private final AsyncEmailSender sender;

    private final ApplicantRepository applicantRepository;
    private final DeletedUserRepository deletedUserRepository;
    private final ApplicationRepository applicationRepository;
    private final ApplicationReviewRepository applicationReviewRepository;
    private final DocumentService documentService;
    private final EmailSettingRepository emailSettingRepository;
    private final EmailTemplateRepository emailTemplateRepository;
    private final ImageRepository imageRepository;
    private final ImageService imageService;
    private final InternalCommentRepository internalCommentRepository;
    private final InterviewSlotRepository interviewSlotRepository;
    private final IntervieweeRepository intervieweeRepository;
    private final JobRepository jobRepository;
    private final RatingRepository ratingRepository;
    private final UserResearchGroupRoleRepository userResearchGroupRoleRepository;
    private final UserSettingRepository userSettingRepository;
    private final UserDataExportService userDataExportService;
    private final AppRefreshTokenRepository appRefreshTokenRepository;
    private final UserCredentialRepository passkeyRepository;
    private final PublicKeyCredentialUserEntityRepository passkeyOwnerRepository;
    private final PlatformTransactionManager transactionManager;

    public enum RetentionCategory {
        SKIP_ADMIN,
        APPLICANT,
        PROFESSOR_OR_EMPLOYEE,
        UNKNOWN,
    }

    /**
     * Processes a list of candidate user IDs for retention handling.
     *
     * Admins are skipped as a safety net, even though the repository query already excludes them. Every user is
     * handled in an own transaction, so a user who cannot be deleted does not keep the others from being deleted.
     *
     * @param userIds list of candidate user IDs
     * @param cutoff inactivity cutoff timestamp used for logging
     * @param dryRun whether to only log without applying changes
     * @return how many of the users were deleted
     */
    public int processUserIdsList(List<UUID> userIds, LocalDateTime cutoff, boolean dryRun) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        int deleted = 0;
        for (UUID userId : userIds) {
            try {
                if (Boolean.TRUE.equals(transaction.execute(status -> processUser(userId, cutoff, dryRun)))) {
                    deleted++;
                }
            } catch (RuntimeException e) {
                log.error("User retention: processing userId={} failed", userId, e);
            }
        }
        return deleted;
    }

    private boolean processUser(UUID userId, LocalDateTime cutoff, boolean dryRun) {
        Optional<User> userOpt = userRepository.findWithResearchGroupRolesByUserId(userId);
        if (userOpt.isEmpty()) {
            log.debug("User retention: candidate userId={} no longer exists (cutoff={})", userId, cutoff);
            return false;
        }

        User user = userOpt.get();
        UUID resolvedUserId = user.getUserId();
        RetentionCategory category = classify(user);

        log.info(
            "User retention preview: userId={} category={} rolesCount={} dryRun={} cutoff={}",
            resolvedUserId,
            category,
            user.getResearchGroupRoles() == null ? 0 : user.getResearchGroupRoles().size(),
            dryRun,
            cutoff
        );

        if (category == RetentionCategory.SKIP_ADMIN) {
            log.warn("User retention preview: userId={} classified as ADMIN - skipping", resolvedUserId);
            return false;
        }

        if (category == RetentionCategory.PROFESSOR_OR_EMPLOYEE) {
            handleProfessorOrEmployee(user, dryRun);
        } else if (category == RetentionCategory.APPLICANT) {
            handleApplicant(user, dryRun);
        } else if (category == RetentionCategory.UNKNOWN) {
            log.info("User retention: processing UNKNOWN userId={}", resolvedUserId);
            log.info("No specific handling for UNKNOWN users.");
            return false;
        }
        handleGeneralData(user, dryRun);
        return !dryRun;
    }

    /**
     * Sends a one-time warning email to inactive non-admin users whose inactivity date matches the given warning day.
     *
     * The repository compares only the calendar date (ignoring time) against {@code warningDate}, so users are warned
     * exactly on that day. Admins are still filtered out defensively, even though the query already excludes them.
     *
     * @param warningDate the day on which to send warnings (time component is ignored in the query)
     */
    public void warnUserOfDataDeletion(LocalDateTime warningDate) {
        List<UUID> userIds = userRepository.findInactiveNonAdminUserIdsForWarning(warningDate);

        for (UUID userId : userIds) {
            Optional<User> userOpt = userRepository.findById(userId);
            if (userOpt.isEmpty()) {
                log.error("User retention warning: candidate userId={} no longer exists (warningDate={})", userId, warningDate);
                continue;
            }

            User user = userOpt.get();
            RetentionCategory category = classify(user);

            if (category == RetentionCategory.SKIP_ADMIN) {
                continue;
            }

            Email email = Email.builder()
                .to(user)
                .language(Language.fromCode(user.getSelectedLanguage()))
                .emailType(EmailType.USER_DATA_DELETION_WARNING)
                .content(user)
                .build();

            sender.sendAsync(email);
        }
    }

    /**
     * Deletes a single user on demand from the admin "Manage Users" page. Reuses the
     * existing per-category anonymisation helpers and finally removes the user row.
     * Unlike {@link #processUserIdsList(List, LocalDateTime, boolean)}, this method
     * does not skip admins — the caller is responsible for preventing self-delete.
     *
     * @param userId the user UUID to delete
     */
    @Transactional
    public void deleteUserByAdmin(UUID userId) {
        Optional<User> userOpt = userRepository.findWithResearchGroupRolesByUserId(userId);
        if (userOpt.isEmpty()) {
            log.info("Admin delete: userId={} not found, nothing to do", userId);
            return;
        }
        User user = userOpt.get();
        RetentionCategory category = classify(user);

        if (category == RetentionCategory.PROFESSOR_OR_EMPLOYEE || category == RetentionCategory.SKIP_ADMIN) {
            // 1) Anonymise category-specific data, treating admins like professors and employees
            handleProfessorOrEmployee(user, false);
        } else if (category == RetentionCategory.APPLICANT) {
            handleApplicant(user, false);
        }
        // 2) General cleanup for every user; UNKNOWN users have no foreign keys to anonymise
        handleGeneralData(user, false);
    }

    private RetentionCategory classify(User user) {
        List<UserResearchGroupRole> roles =
            user.getResearchGroupRoles() == null ? List.of() : user.getResearchGroupRoles().stream().toList();

        boolean isAdmin = roles.stream().anyMatch(r -> r.getRole() == UserRole.ADMIN);
        if (isAdmin) {
            return RetentionCategory.SKIP_ADMIN;
        }

        boolean isProfessorOrEmployee = roles.stream().anyMatch(r -> r.getRole() == UserRole.PROFESSOR || r.getRole() == UserRole.EMPLOYEE);
        if (isProfessorOrEmployee) {
            return RetentionCategory.PROFESSOR_OR_EMPLOYEE;
        }

        boolean isApplicant = roles.stream().anyMatch(r -> r.getRole() == UserRole.APPLICANT);
        if (isApplicant) {
            return RetentionCategory.APPLICANT;
        }

        return RetentionCategory.UNKNOWN;
    }

    private void handleApplicant(User user, boolean dryRun) {
        if (dryRun) {
            log.info("User retention (dry-run): would process APPLICANT userId={}", user.getUserId());
            return;
        }
        log.info("User retention: processing APPLICANT userId={}", user.getUserId());

        // 1) Delete applications with their reviews, ratings, interviews, internal comments and documents
        List<Application> applications = applicationRepository.findAllByApplicantId(user.getUserId());
        if (!applications.isEmpty()) {
            List<UUID> applicationIds = applications.stream().map(Application::getApplicationId).toList();

            interviewSlotRepository.deleteByIntervieweeApplicationIdIn(applicationIds);
            intervieweeRepository.deleteByApplicationIdIn(applicationIds);

            applicationReviewRepository.deleteByApplicationIdIn(applicationIds);
            ratingRepository.deleteByApplicationIdIn(applicationIds);
            internalCommentRepository.deleteByApplicationIdIn(applicationIds);

            for (UUID applicationId : applicationIds) {
                documentService.deleteAllByApplicationId(applicationId);
            }
            applicationRepository.deleteAllInBatch(applications);
        }

        // 2) Delete applicant-owned profile and custom documents, rows and orphan files together
        UUID userId = user.getUserId();
        documentService.deleteAllByApplicantId(userId);

        // 3) Delete applicant data
        applicantRepository.deleteById(userId);
    }

    private void handleProfessorOrEmployee(User user, boolean dryRun) {
        if (dryRun) {
            log.info("User retention (dry-run): would process PROFESSOR_OR_EMPLOYEE userId={}", user.getUserId());
            return;
        }
        log.info("User retention: processing PROFESSOR_OR_EMPLOYEE userId={}", user.getUserId());

        UUID deletedUserId = userRetentionProperties.getDeletedUserId();
        if (deletedUserId == null || !userRepository.existsById(deletedUserId)) {
            log.warn("User retention: deletedUserId is not configured or missing; skipping anonymization for userId={}", user.getUserId());
            return;
        }
        User deletedUser = userRepository.getReferenceById(deletedUserId);
        imageRepository.dissociateImagesFromUser(user, deletedUser);
        jobRepository.anonymiseJobByUserId(user, deletedUser, JobState.CLOSED);
        internalCommentRepository.anonymiseByCreatedBy(user, deletedUser);
        emailTemplateRepository.anonymiseByCreatedBy(user, deletedUser);
    }

    private void handleGeneralData(User user, boolean dryRun) {
        if (dryRun) {
            log.info("User retention (dry-run): would process general data for userId={}", user.getUserId());
            return;
        }
        log.info("User retention: processing general data for userId={}", user.getUserId());

        emailSettingRepository.deleteByUser(user);
        UUID resolvedUserId = user.getUserId();
        imageService.deleteProfilePictureByUserId(resolvedUserId);
        userSettingRepository.deleteByUser(user);
        userResearchGroupRoleRepository.deleteByUserId(resolvedUserId);
        userDataExportService.deleteAllForUser(resolvedUserId);
        deleteCredentials(resolvedUserId);
        userRepository.deleteByUserId(resolvedUserId);
        recordDeletion(resolvedUserId);
    }

    /**
     * Deletes the sessions and passkeys of a user. Both are stored by user id only, so they would work again if an
     * account with the same id came back.
     *
     * @param userId the id of the account that is being removed
     */
    private void deleteCredentials(UUID userId) {
        appRefreshTokenRepository.deleteAllForUser(userId);
        PublicKeyCredentialUserEntity passkeyOwner = passkeyOwnerRepository.findByUsername(userId.toString());
        if (passkeyOwner == null) {
            return;
        }
        passkeyRepository.findByUserId(passkeyOwner.getId()).forEach(passkey -> passkeyRepository.delete(passkey.getCredentialId()));
        passkeyOwnerRepository.delete(passkeyOwner.getId());
    }

    /**
     * Marks the id as deleted so a token issued before now cannot provision the account again. The
     * marker is replaced on each deletion, and cleared when the person signs in or is imported again.
     *
     * @param userId the id of the account that was just removed
     */
    private void recordDeletion(UUID userId) {
        DeletedUser tombstone = new DeletedUser();
        tombstone.setUserId(userId);
        tombstone.setDeletedAt(LocalDateTime.now(ZoneOffset.UTC));
        deletedUserRepository.save(tombstone);
    }
}
