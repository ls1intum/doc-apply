package de.tum.cit.aet.usermanagement.service;

import de.tum.cit.aet.application.service.ApplicantService;
import de.tum.cit.aet.core.service.CurrentUserService;
import de.tum.cit.aet.job.constants.SubjectArea;
import de.tum.cit.aet.usermanagement.domain.Applicant;
import de.tum.cit.aet.usermanagement.repository.ApplicantRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service for managing applicant subject area subscriptions.
 * Handles loading, adding, and removing individual subject area subscriptions.
 */
@Service
public class SubjectAreaSubscriptionService {

    private final ApplicantRepository applicantRepository;
    private final ApplicantService applicantService;
    private final CurrentUserService currentUserService;

    public SubjectAreaSubscriptionService(
        ApplicantRepository applicantRepository,
        ApplicantService applicantService,
        CurrentUserService currentUserService
    ) {
        this.applicantRepository = applicantRepository;
        this.applicantService = applicantService;
        this.currentUserService = currentUserService;
    }

    /**
     * Retrieves all subject area subscriptions for the authenticated applicant.
     *
     * @return list of subscriptions for the current user; empty list if none exist
     */
    @Transactional(readOnly = true)
    public List<SubjectArea> getSubscriptionsForCurrentUser() {
        UUID userId = currentUserService.getUserId();
        return applicantRepository
            .findById(userId)
            .map(applicant -> applicant.getSubjectAreaSubscriptions().stream().sorted(Comparator.naturalOrder()).toList())
            .orElseGet(List::of);
    }

    /**
     * Adds a subject area subscription for the authenticated applicant.
     * If the subscription already exists, it is not added again. A concurrent request may create the same
     * subscription after the existence check, so a constraint violation is accepted when the subscription
     * now exists.
     *
     * @param subjectArea the subject area to subscribe to
     */
    @Transactional
    public void addSubscription(SubjectArea subjectArea) {
        UUID userId = currentUserService.getUserId();
        Applicant applicant = applicantService.findOrCreateApplicant(userId);
        Set<SubjectArea> subscriptions = applicant.getSubjectAreaSubscriptions();

        if (subscriptions.contains(subjectArea)) {
            return;
        }

        subscriptions.add(subjectArea);

        try {
            applicantRepository.saveAndFlush(applicant);
        } catch (DataIntegrityViolationException e) {
            applicantRepository
                .findById(userId)
                .filter(existingApplicant -> existingApplicant.getSubjectAreaSubscriptions().contains(subjectArea))
                .orElseThrow(() -> e);
        }
    }

    /**
     * Removes a subject area subscription for the authenticated applicant.
     *
     * @param subjectArea the subject area to unsubscribe from
     */
    @Transactional
    public void removeSubscription(SubjectArea subjectArea) {
        UUID userId = currentUserService.getUserId();
        applicantRepository
            .findById(userId)
            .filter(applicant -> applicant.getSubjectAreaSubscriptions().remove(subjectArea))
            .ifPresent(applicantRepository::save);
    }
}
