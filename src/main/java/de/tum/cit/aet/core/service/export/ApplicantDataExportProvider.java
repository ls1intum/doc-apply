package de.tum.cit.aet.core.service.export;

import de.tum.cit.aet.application.domain.Application;
import de.tum.cit.aet.application.service.ApplicantService;
import de.tum.cit.aet.application.service.ApplicationService;
import de.tum.cit.aet.core.documents.service.DocumentService;
import de.tum.cit.aet.core.dto.exportdata.ApplicantDataExportDTO;
import de.tum.cit.aet.core.dto.exportdata.ApplicantReferenceRequestExportDTO;
import de.tum.cit.aet.core.dto.exportdata.ApplicationExportDTO;
import de.tum.cit.aet.core.dto.exportdata.DocumentExportDTO;
import de.tum.cit.aet.core.dto.exportdata.IntervieweeExportDTO;
import de.tum.cit.aet.interview.service.InterviewService;
import de.tum.cit.aet.reference.domain.ReferenceRequest;
import de.tum.cit.aet.reference.service.ReferenceRequestService;
import de.tum.cit.aet.usermanagement.domain.Applicant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Adds what an applicant provided, and the state of their applications, to their data export. Comments, ratings,
 * review reasons and interview assessments of the research group stay internal and are not part of it.
 */
@Component
@RequiredArgsConstructor
public class ApplicantDataExportProvider implements UserDataSectionProvider {

    private final ApplicantService applicantService;
    private final ApplicationService applicationService;
    private final DocumentService documentService;
    private final InterviewService interviewService;
    private final ReferenceRequestService referenceRequestService;

    @Override
    public void contribute(ExportContext context, UserDataExportBuilder builder) {
        if (!context.hasApplicantRole() || !applicantService.existsByUserId(context.user().getUserId())) {
            return;
        }
        builder.withApplicantData(buildApplicantData(context.user().getUserId()));
    }

    private ApplicantDataExportDTO buildApplicantData(UUID userId) {
        Applicant applicant = applicantService.findByUserId(userId).orElseThrow();

        Set<DocumentExportDTO> documents = documentService
            .listForApplicant(applicant)
            .stream()
            .map(doc ->
                new DocumentExportDTO(doc.getDocumentId(), doc.getName(), doc.getDocumentType(), doc.getMimeType(), doc.getSizeBytes())
            )
            .collect(Collectors.toSet());

        List<ApplicationExportDTO> applications = applicationService
            .findAllByApplicantUserId(userId)
            .stream()
            .map(application ->
                new ApplicationExportDTO(
                    application.getJob().getTitle(),
                    application.getState(),
                    application.getDesiredStartDate(),
                    application.getMotivation(),
                    application.getSpecialSkills(),
                    application.getProjects()
                )
            )
            .toList();

        List<IntervieweeExportDTO> interviewees = getInterviewees(userId);
        List<String> subjectAreaSubscriptions = getSubjectAreaSubscriptions(applicant);
        List<ApplicantReferenceRequestExportDTO> referenceRequests = getReferenceRequests(userId);

        return new ApplicantDataExportDTO(
            applicant.getStreet(),
            applicant.getPostalCode(),
            applicant.getCity(),
            applicant.getCountry(),
            applicant.getBachelorDegreeName(),
            applicant.getBachelorGradeUpperLimit(),
            applicant.getBachelorGradeLowerLimit(),
            applicant.getBachelorGrade(),
            applicant.getBachelorUniversity(),
            applicant.getMasterDegreeName(),
            applicant.getMasterGradeUpperLimit(),
            applicant.getMasterGradeLowerLimit(),
            applicant.getMasterGrade(),
            applicant.getMasterUniversity(),
            applicant.isNoBachelorDegree(),
            applicant.isNoMasterDegree(),
            applicant.getDegreeStatusExplanation(),
            documents,
            applications,
            interviewees,
            subjectAreaSubscriptions,
            referenceRequests
        );
    }

    private List<ApplicantReferenceRequestExportDTO> getReferenceRequests(UUID applicantUserId) {
        return applicationService
            .findAllByApplicantUserId(applicantUserId)
            .stream()
            .flatMap(application ->
                referenceRequestService
                    .findAllByApplicationIdOrdered(application.getApplicationId())
                    .stream()
                    .map(entry -> toReferenceRequestExportDto(application, entry))
            )
            .toList();
    }

    private ApplicantReferenceRequestExportDTO toReferenceRequestExportDto(Application application, ReferenceRequest entry) {
        return new ApplicantReferenceRequestExportDTO(
            application.getJob() != null ? application.getJob().getTitle() : null,
            entry.getTitle(),
            entry.getFirstName(),
            entry.getLastName(),
            entry.getEmail(),
            entry.getStatus()
        );
    }

    private List<IntervieweeExportDTO> getInterviewees(UUID userId) {
        return interviewService
            .findIntervieweesByApplicantUserId(userId)
            .stream()
            .map(interviewee ->
                new IntervieweeExportDTO(interviewee.getInterviewProcess().getJob().getTitle(), interviewee.getLastInvited())
            )
            .toList();
    }

    private List<String> getSubjectAreaSubscriptions(Applicant applicant) {
        return applicant.getSubjectAreaSubscriptions().stream().sorted().map(Enum::name).toList();
    }
}
