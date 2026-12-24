package de.tum.cit.aet.core.service.export.admin;

import de.tum.cit.aet.application.constants.ApplicationState;
import de.tum.cit.aet.application.domain.Application;
import de.tum.cit.aet.application.domain.dto.ApplicationDetailDTO;
import de.tum.cit.aet.application.repository.ApplicationRepository;
import de.tum.cit.aet.core.constants.AdminExportType;
import de.tum.cit.aet.core.documents.domain.ApplicationDocument;
import de.tum.cit.aet.core.documents.service.DocumentService;
import de.tum.cit.aet.core.dto.DocumentRefDTO;
import de.tum.cit.aet.core.dto.exportdata.admin.AdminApplicationExportDTO;
import de.tum.cit.aet.core.dto.exportdata.admin.AdminJobExportDTO;
import de.tum.cit.aet.core.exception.UserDataExportException;
import de.tum.cit.aet.core.service.PDFExportService;
import de.tum.cit.aet.core.service.SiteSettingService;
import de.tum.cit.aet.core.service.XlsxExportService;
import de.tum.cit.aet.core.service.ZipExportService;
import de.tum.cit.aet.evaluation.domain.Rating;
import de.tum.cit.aet.evaluation.domain.enumeration.RecommendationDecision;
import de.tum.cit.aet.evaluation.dto.ApplicationReviewDTO;
import de.tum.cit.aet.evaluation.dto.InternalCommentDetailDTO;
import de.tum.cit.aet.evaluation.dto.RatingDetailDTO;
import de.tum.cit.aet.evaluation.repository.RatingRepository;
import de.tum.cit.aet.interview.domain.InterviewSlot;
import de.tum.cit.aet.interview.domain.Interviewee;
import de.tum.cit.aet.interview.dto.InterviewDTO;
import de.tum.cit.aet.interview.repository.IntervieweeRepository;
import de.tum.cit.aet.job.constants.JobState;
import de.tum.cit.aet.job.domain.Job;
import de.tum.cit.aet.job.dto.JobFormDTO;
import de.tum.cit.aet.job.repository.JobRepository;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.dto.ApplicantDTO;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.zip.ZipOutputStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Builds the jobs portion of an admin bulk export. Handles the four job-centric
 * cases that share the same folder structure but differ in their job filter:
 *
 * - {@link AdminExportType#JOBS_OPEN}: {@code PUBLISHED} with deadline in the future or null.
 * - {@link AdminExportType#JOBS_EXPIRED}: {@code PUBLISHED} with deadline in the past.
 * - {@link AdminExportType#JOBS_CLOSED}: {@code CLOSED} or {@code APPLICANT_FOUND}.
 * - {@link AdminExportType#JOBS_DRAFT}: {@code DRAFT}. A job can be flipped back from {@code PUBLISHED}
 *   to draft and may still have real applications attached, so submitted applications are included
 *   the same way as in the other per-type exports.
 *
 * All four cases drop {@code SAVED} and {@code WITHDRAWN} applications
 * because these exports are handed to external research groups, where those
 * states are noise the recipients can't act on.
 *
 * This strategy is also reused by {@link FullAdminExportStrategy} via the
 * {@link #writeJobsInto(ZipOutputStream, String, List, boolean, boolean, boolean, ExportManifest)}
 * entry point so the same folder layout is produced under
 * {@code research_groups/<rg>/jobs/}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JobsExportStrategy {

    /**
     * Application states that are filtered out of the three research-group-
     * facing exports ({@code JOBS_OPEN}, {@code JOBS_EXPIRED}, {@code JOBS_CLOSED}).
     * These states represent applications the research group has nothing to
     * act on:
     * - {@code SAVED}: draft, never submitted
     * - {@code JOB_CLOSED_DRAFT}: draft on a job that was closed before submission
     * - {@code WITHDRAWN}: applicant pulled out of the process
     *
     * The full admin export ({@code FULL_ADMIN}) keeps every state because
     * it is a comprehensive backup, not a handover.
     */
    private static final Set<ApplicationState> STATES_EXCLUDED_FROM_RESEARCH_GROUP_EXPORTS = EnumSet.of(
        ApplicationState.SAVED,
        ApplicationState.JOB_CLOSED_DRAFT,
        ApplicationState.WITHDRAWN
    );

    private final JobRepository jobRepository;
    private final ApplicationRepository applicationRepository;
    private final ResearchGroupRepository researchGroupRepository;
    private final ResearchGroupsExportStrategy researchGroupsExportStrategy;
    private final RatingRepository ratingRepository;
    private final IntervieweeRepository intervieweeRepository;
    private final PDFExportService pdfExportService;
    private final SiteSettingService siteSettingService;
    private final ZipExportService zipExportService;
    private final DocumentService documentService;
    private final XlsxExportService xlsxWriter;
    private final ObjectMapper objectMapper;

    /**
     * Top-level entry point used by {@link AdminExportZipWriter} for the three
     * jobs-only export cases. Produces a research-group-centric layout (matching
     * the full admin export's per-rg structure) but contains only the relevant
     * job-state bucket and omits all JSON / UUID noise — the per-type exports
     * are handed to research groups directly, who don't need re-importable data.
     * The archive contains one folder per research group (named after its full title, which collides
     * less than the abbreviation) with {@code members_overview.xlsx} and a {@code jobs/} folder holding
     * {@code jobs_overview.xlsx} and one {@code job_[slug]/} folder per job. Each job folder has
     * {@code job_details.pdf}, {@code applications_overview.xlsx} and one folder per application with
     * {@code application_details.pdf}, an optional {@code interview/interview_summary.pdf} and the
     * {@code documents/}. Jobs without a research group go into {@code orphans/jobs/}; healthy data
     * leaves this empty. Drafts ({@code SAVED}) and withdrawn applications are filtered out, because
     * they are noise for anyone reviewing the bucket.
     *
     * @param zos      open ZIP output stream rooted at the top of the export
     * @param type     which jobs-only case to apply ({@code JOBS_OPEN}, {@code JOBS_EXPIRED} or {@code JOBS_CLOSED})
     * @param manifest export-wide audit trail; entities exported here are recorded against it
     */
    public void exportJobs(ZipOutputStream zos, AdminExportType type, ExportManifest manifest) {
        List<Job> matchingJobs = filterJobs(jobRepository.findAll(), type);
        boolean includeAllStates = false;

        Map<UUID, List<Job>> jobsByRg = matchingJobs
            .stream()
            .filter(j -> j.getResearchGroup() != null)
            .collect(Collectors.groupingBy(j -> j.getResearchGroup().getResearchGroupId()));

        List<ResearchGroup> groups = researchGroupRepository
            .findAll()
            .stream()
            .filter(rg -> jobsByRg.containsKey(rg.getResearchGroupId()))
            .sorted(Comparator.comparing(ResearchGroup::getName, Comparator.nullsLast(Comparator.naturalOrder())))
            .toList();

        manifest.expect(ExportManifest.Category.RESEARCH_GROUP, groups.size());
        manifest.expect(ExportManifest.Category.JOB, matchingJobs.size());

        FolderNameAllocator rgAllocator = new FolderNameAllocator(false);
        for (ResearchGroup rg : groups) {
            String rgFolder = rgAllocator.allocate(rg.getName(), rg.getResearchGroupId()) + "/";
            try {
                researchGroupsExportStrategy.writeGroupFolder(zos, rgFolder, rg, false);
                manifest.exported(ExportManifest.Category.RESEARCH_GROUP);
            } catch (StreamAbortedException sae) {
                throw sae;
            } catch (Exception e) {
                manifest.failed(ExportManifest.Category.RESEARCH_GROUP, rg.getResearchGroupId(), rg.getName(), e);
                rethrowIfStreamBroken(e);
            }
            writeJobsInternal(zos, rgFolder + "jobs/", jobsByRg.get(rg.getResearchGroupId()), includeAllStates, false, false, manifest);
        }

        List<Job> orphanJobs = matchingJobs
            .stream()
            .filter(j -> j.getResearchGroup() == null)
            .toList();
        if (!orphanJobs.isEmpty()) {
            writeJobsInternal(zos, "orphans/jobs/", orphanJobs, includeAllStates, false, false, manifest);
        }
    }

    /**
     * Writes a list of jobs into a sub-path of the ZIP, mirroring the same layout
     * used at the root by {@link #exportJobs}. Used by the full admin export so
     * the same builder produces stable, UUID-suffixed folder names suitable for
     * a re-importable archive.
     *
     * @param zos               open ZIP output stream
     * @param basePath          prefix inside the ZIP, ending in {@code "/"} or empty
     * @param jobs              jobs to write
     * @param includeAllStates  {@code true} to include every application state (full admin backup);
     *                          {@code false} to filter out states the research group has nothing
     *                          to act on ({@code SAVED}, {@code WITHDRAWN})
     * @param includeUuids      whether to suffix folder names with the entity's short UUID
     * @param includeJsonDumps  whether to write {@code _machine_readable/} JSON files
     * @param manifest          export-wide audit trail; jobs/apps/documents are recorded against it
     */
    void writeJobsInto(
        ZipOutputStream zos,
        String basePath,
        List<Job> jobs,
        boolean includeAllStates,
        boolean includeUuids,
        boolean includeJsonDumps,
        ExportManifest manifest
    ) {
        manifest.expect(ExportManifest.Category.JOB, jobs.size());
        writeJobsInternal(zos, basePath, jobs, includeAllStates, includeUuids, includeJsonDumps, manifest);
    }

    /**
     * Writes one folder per job plus the jobs overview. One bad job (for example a corrupt entity or a
     * missing relation) never aborts the surrounding ZIP; it gets an error placeholder instead.
     *
     * @param zos              open ZIP output stream
     * @param basePath         prefix inside the ZIP, ending in {@code "/"} or empty
     * @param jobs             jobs to write
     * @param includeAllStates whether to include every application state
     * @param includeUuids     whether to suffix folder names with the entity's short UUID
     * @param includeJsonDumps whether to write {@code _machine_readable/} JSON files
     * @param manifest         export-wide audit trail
     */
    private void writeJobsInternal(
        ZipOutputStream zos,
        String basePath,
        List<Job> jobs,
        boolean includeAllStates,
        boolean includeUuids,
        boolean includeJsonDumps,
        ExportManifest manifest
    ) {
        FolderNameAllocator jobAllocator = new FolderNameAllocator(includeUuids);
        for (Job job : jobs) {
            String folder = basePath + "job_" + jobAllocator.allocate(job.getTitle(), job.getJobId()) + "/";
            try {
                writeJobFolder(zos, folder, job, includeAllStates, includeUuids, includeJsonDumps, manifest);
                manifest.exported(ExportManifest.Category.JOB);
            } catch (StreamAbortedException sae) {
                manifest.failed(ExportManifest.Category.JOB, job.getJobId(), job.getTitle(), sae);
                throw sae;
            } catch (Exception e) {
                log.error("Failed to write job folder for job {} ({}): {}", job.getJobId(), job.getTitle(), e.getMessage(), e);
                manifest.failed(ExportManifest.Category.JOB, job.getJobId(), job.getTitle(), e);
                rethrowIfStreamBroken(e);
                writeTextEntry(zos, folder + "_error.txt", "Failed to export job " + job.getJobId() + ": " + e.getMessage());
            }
        }
        if (!jobs.isEmpty()) {
            writeJobsOverviewSheet(zos, basePath + "jobs_overview.xlsx", jobs, includeJsonDumps);
            if (includeJsonDumps) {
                writeJsonEntry(zos, basePath + "_machine_readable/jobs.json", jobs.stream().map(this::toJobDto).toList());
            }
        }
    }

    /**
     * Filters a list of jobs to those matching the given admin export type, in the
     * same way the standalone exports do. Exposed for {@link FullAdminExportStrategy}
     * so it can split a research group's jobs into open / expired / closed buckets.
     *
     * @param jobs candidate jobs
     * @param type which admin export bucket to apply
     * @return jobs that satisfy the type's filter, sorted newest-first
     */
    List<Job> filterJobs(List<Job> jobs, AdminExportType type) {
        LocalDate today = LocalDate.now();
        return jobs
            .stream()
            .filter(job -> matchesType(job, type, today))
            .sorted(Comparator.comparing(Job::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())).reversed())
            .toList();
    }

    /**
     * Checks whether a job belongs to the given export bucket. The full admin export accepts every job;
     * {@code USERS_AND_ORGS} and {@code APPLICATIONS_ONLY} never use this filter, but the switch must be
     * exhaustive.
     *
     * @param job   the job to check
     * @param type  the export bucket
     * @param today the reference date for deadline checks
     * @return whether the job matches the bucket
     */
    private boolean matchesType(Job job, AdminExportType type, LocalDate today) {
        return switch (type) {
            case JOBS_OPEN -> job.getState() == JobState.PUBLISHED && (job.getEndDate() == null || !job.getEndDate().isBefore(today));
            case JOBS_EXPIRED -> job.getState() == JobState.PUBLISHED && job.getEndDate() != null && job.getEndDate().isBefore(today);
            case JOBS_CLOSED -> EnumSet.of(JobState.CLOSED, JobState.APPLICANT_FOUND).contains(job.getState());
            case JOBS_DRAFT -> job.getState() == JobState.DRAFT;
            case FULL_ADMIN, USERS_AND_ORGS, APPLICATIONS_ONLY -> true;
        };
    }

    /**
     * Writes the folder of one job. Applications are fetched with an explicit query, because the lazy
     * collection or the second-level cache can return a stale subset of the rows. The per-type exports
     * drop states the research group cannot act on, while the full admin export keeps every state.
     *
     * @param zos              open ZIP output stream
     * @param folder           the job folder inside the ZIP, ending in {@code "/"}
     * @param job              the job to write
     * @param includeAllStates whether to include every application state
     * @param includeUuids     whether to suffix folder names with the entity's short UUID
     * @param includeJsonDumps whether to write {@code _machine_readable/} JSON files
     * @param manifest         export-wide audit trail
     */
    private void writeJobFolder(
        ZipOutputStream zos,
        String folder,
        Job job,
        boolean includeAllStates,
        boolean includeUuids,
        boolean includeJsonDumps,
        ExportManifest manifest
    ) {
        // 1) Job details PDF, reusing the public job-export PDF
        try {
            Resource pdf = pdfExportService.exportJobToPDFWithoutChecks(
                job.getJobId(),
                AdminPdfLabels.forJob(siteSettingService.getSiteName())
            );
            zipExportService.addFileToZip(zos, folder + "job_details.pdf", pdf.getInputStream());
        } catch (StreamAbortedException sae) {
            throw sae;
        } catch (Exception e) {
            log.warn("Failed to write job_details.pdf for job {}", job.getJobId(), e);
            rethrowIfStreamBroken(e);
            writeTextEntry(zos, folder + "job_details.pdf.error.txt", "Failed to render PDF: " + e.getMessage());
        }

        // 2) Fetch the applications and filter them by state
        List<Application> rawApps = applicationRepository.findAllByJobId(job.getJobId());
        List<Application> apps = rawApps
            .stream()
            .filter(a -> includeAllStates || !STATES_EXCLUDED_FROM_RESEARCH_GROUP_EXPORTS.contains(a.getState()))
            .sorted(Comparator.comparing(Application::getApplicantLastName, Comparator.nullsLast(Comparator.naturalOrder())))
            .toList();
        if (rawApps.size() != apps.size()) {
            log.debug(
                "Job {} ({}): fetched {} applications, exporting {} after state filter (includeAllStates={})",
                job.getJobId(),
                job.getTitle(),
                rawApps.size(),
                apps.size(),
                includeAllStates
            );
        }

        // 3) Per-job overview xlsx + (optionally) machine-readable JSON dumps.
        writeApplicationsOverviewSheet(zos, folder + "applications_overview.xlsx", apps, includeJsonDumps);
        if (includeJsonDumps) {
            writeJsonEntry(zos, folder + "_machine_readable/job.json", toJobDto(job));
            writeJsonEntry(zos, folder + "_machine_readable/applications.json", apps.stream().map(this::toApplicationDto).toList());
        }

        // 4) One folder per application, with a fresh allocator scoped to this job
        manifest.expect(ExportManifest.Category.APPLICATION, apps.size());
        FolderNameAllocator appAllocator = new FolderNameAllocator(includeUuids);
        for (Application app : apps) {
            String label =
                (app.getApplicantLastName() == null ? "applicant" : app.getApplicantLastName()) +
                "_" +
                (app.getApplicantFirstName() == null ? "" : app.getApplicantFirstName());
            String appFolder = folder + "applications/" + appAllocator.allocate(label, app.getApplicationId()) + "/";
            writeApplicationFolder(zos, appFolder, app, job, includeJsonDumps, manifest);
        }
    }

    /**
     * Writes the folder of one application. The application counts as exported once its
     * {@code application_details.pdf} is in the ZIP; documents and the interview PDF are tracked
     * separately, so a missing CV does not mark the whole application as failed. Document filenames
     * come from the document type rather than the free-form name column, which is unreliable and can
     * produce names like {@code pdf.pdf}. Each document is read fully into memory before it touches
     * the ZIP stream: a partial write would leave the deflater between {@code putNextEntry} and
     * {@code closeEntry} and corrupt the central directory, so buffering keeps a failure isolated to
     * that one document.
     *
     * @param zos              open ZIP output stream
     * @param folder           the application folder inside the ZIP, ending in {@code "/"}
     * @param app              the application to write
     * @param job              the job the application belongs to
     * @param includeJsonDumps whether to write {@code _machine_readable/} JSON files
     * @param manifest         export-wide audit trail
     */
    private void writeApplicationFolder(
        ZipOutputStream zos,
        String folder,
        Application app,
        Job job,
        boolean includeJsonDumps,
        ExportManifest manifest
    ) {
        boolean appPdfWritten = false;
        // 1) Application details PDF, reusing the per-applicant PDF
        try {
            ApplicationDetailDTO dto = ApplicationDetailDTO.getFromEntity(app, job);
            Resource pdf = pdfExportService.exportApplicationToPDFWithoutChecks(
                dto,
                AdminPdfLabels.forApplication(siteSettingService.getSiteName())
            );
            zipExportService.addFileToZip(zos, folder + "application_details.pdf", pdf.getInputStream());
            appPdfWritten = true;
        } catch (StreamAbortedException sae) {
            manifest.failed(
                ExportManifest.Category.APPLICATION,
                app.getApplicationId(),
                app.getApplicantLastName() + ", " + app.getApplicantFirstName(),
                sae
            );
            throw sae;
        } catch (Exception e) {
            log.warn("Failed to write application_details.pdf for {}", app.getApplicationId(), e);
            manifest.failed(
                ExportManifest.Category.APPLICATION,
                app.getApplicationId(),
                app.getApplicantLastName() + ", " + app.getApplicantFirstName(),
                e
            );
            rethrowIfStreamBroken(e);
            writeTextEntry(zos, folder + "application_details.pdf.error.txt", "Failed to render PDF: " + e.getMessage());
        }
        if (appPdfWritten) {
            manifest.exported(ExportManifest.Category.APPLICATION);
        }

        // 2) Machine-readable JSON (review, ratings, comments), only for the full admin export
        if (includeJsonDumps) {
            writeJsonEntry(zos, folder + "_machine_readable/application.json", toApplicationDto(app));
        }

        // 3) Interview subfolder, only when interview data exists for this application.
        Interviewee interviewee = lookupInterviewee(app);
        if (interviewee != null) {
            if (includeJsonDumps) {
                writeJsonEntry(zos, folder + "interview/interview.json", toIntervieweeDto(interviewee));
            }
            try {
                Resource interviewPdf = pdfExportService.exportInterviewToPDF(
                    interviewee,
                    app,
                    job,
                    AdminPdfLabels.forInterview(siteSettingService.getSiteName())
                );
                zipExportService.addFileToZip(zos, folder + "interview/interview_summary.pdf", interviewPdf.getInputStream());
            } catch (StreamAbortedException sae) {
                throw sae;
            } catch (Exception e) {
                log.warn("Failed to write interview_summary.pdf for application {}", app.getApplicationId(), e);
                rethrowIfStreamBroken(e);
                writeTextEntry(
                    zos,
                    folder + "interview/interview_summary.pdf.error.txt",
                    "Failed to render interview PDF: " + e.getMessage()
                );
            }
        }

        // 4) Applicant documents, each caught separately so a missing or corrupted blob never aborts the ZIP
        Set<ApplicationDocument> appDocs = app.getApplicationDocuments() == null ? Set.of() : app.getApplicationDocuments();
        manifest.expect(ExportManifest.Category.DOCUMENT, appDocs.size());
        FolderNameAllocator docAllocator = new FolderNameAllocator(false);
        for (ApplicationDocument doc : appDocs) {
            String typeLabel = doc.getDocumentType() == null ? "document" : doc.getDocumentType().name().toLowerCase(java.util.Locale.ROOT);
            String baseName = docAllocator.allocate(typeLabel, doc.getDocumentId());
            String filename = baseName + AdminExportNaming.extensionForMime(doc.getMimeType());
            try {
                Resource resource = documentService.downloadDocument(doc.getDocumentId());
                byte[] bytes;
                try (InputStream is = resource.getInputStream()) {
                    bytes = is.readAllBytes();
                }
                zipExportService.addFileToZip(zos, folder + "documents/" + filename, bytes);
                manifest.exported(ExportManifest.Category.DOCUMENT);
            } catch (StreamAbortedException sae) {
                manifest.failed(ExportManifest.Category.DOCUMENT, doc.getDocumentId(), filename, sae);
                throw sae;
            } catch (Exception e) {
                log.warn("Failed to add document {} for application {}: {}", doc.getDocumentId(), app.getApplicationId(), e.getMessage());
                manifest.failed(ExportManifest.Category.DOCUMENT, doc.getDocumentId(), filename, e);
                rethrowIfStreamBroken(e);
                writeTextEntry(
                    zos,
                    folder + "documents/" + filename + ".error.txt",
                    "Failed to load document " + doc.getDocumentId() + ": " + e.getMessage()
                );
            }
        }
    }

    private void writeJobsOverviewSheet(ZipOutputStream zos, String entryPath, List<Job> jobs, boolean includeIds) {
        List<String> headers = new ArrayList<>();
        if (includeIds) {
            headers.add("Job ID");
        }
        headers.addAll(
            List.of(
                "Title",
                "State",
                "Supervising Professor",
                "Research Group",
                "Subject Area",
                "Location",
                "Start Date",
                "Application Deadline",
                "Application Count",
                "Created"
            )
        );
        List<List<Object>> rows = new ArrayList<>(jobs.size());
        for (Job job : jobs) {
            List<Object> row = new ArrayList<>();
            if (includeIds) {
                row.add(nullSafe(job.getJobId()));
            }
            row.add(nullSafe(job.getTitle()));
            row.add(nullSafe(job.getState()));
            row.add(
                job.getSupervisingProfessor() == null
                    ? ""
                    : (
                          nullSafe(job.getSupervisingProfessor().getFirstName()) +
                          " " +
                          nullSafe(job.getSupervisingProfessor().getLastName())
                      ).trim()
            );
            row.add(job.getResearchGroup() == null ? "" : nullSafe(job.getResearchGroup().getName()));
            row.add(job.getSubjectArea() == null ? "" : job.getSubjectArea().name());
            row.add(job.getLocation() == null ? "" : job.getLocation().name());
            row.add(nullSafe(job.getStartDate()));
            row.add(nullSafe(job.getEndDate()));
            row.add(applicationRepository.findAllByJobId(job.getJobId()).size());
            row.add(nullSafe(job.getCreatedAt()));
            rows.add(row);
        }
        xlsxWriter.writeSheet(zos, entryPath, "Jobs", headers, rows);
    }

    private void writeApplicationsOverviewSheet(ZipOutputStream zos, String entryPath, List<Application> apps, boolean includeIds) {
        List<String> headers = new ArrayList<>();
        if (includeIds) {
            headers.add("Application ID");
        }
        headers.addAll(
            List.of(
                "Last Name",
                "First Name",
                "Email",
                "Phone Number",
                "State",
                "Average Rating",
                "Interview Rating",
                "Interview Date",
                "Interview Location",
                "Interview Notes",
                "Applied At",
                "Desired Start Date",
                "Bachelor Degree",
                "Bachelor University",
                "Bachelor Grade",
                "Master Degree",
                "Master University",
                "Master Grade",
                "Degree Status Explanation"
            )
        );
        List<List<Object>> rows = new ArrayList<>(apps.size());
        for (Application app : apps) {
            Set<Rating> ratings = ratingRepository.findByApplicationApplicationId(app.getApplicationId());
            Double avg = ratings.isEmpty()
                ? null
                : ratings
                      .stream()
                      .map(Rating::getRating)
                      .filter(Objects::nonNull)
                      .mapToInt(RecommendationDecision::getValue)
                      .average()
                      .orElse(0d);
            Interviewee interviewee = lookupInterviewee(app);
            String interviewRating = interviewee == null || interviewee.getRating() == null ? "" : interviewee.getRating().name();
            InterviewSlot slot = interviewee == null ? null : interviewee.getScheduledSlot();
            Object interviewDate = slot == null ? "" : slot.getStartDateTime();
            String interviewLocation = slot == null ? "" : nullSafeString(slot.getLocation());
            String interviewNotes = interviewee == null ? "" : truncate(nullSafeString(interviewee.getAssessmentNotes()), 500);

            List<Object> row = new ArrayList<>();
            if (includeIds) {
                row.add(nullSafe(app.getApplicationId()));
            }
            row.add(nullSafe(app.getApplicantLastName()));
            row.add(nullSafe(app.getApplicantFirstName()));
            row.add(nullSafe(app.getApplicantEmail()));
            row.add(nullSafe(app.getApplicantPhoneNumber()));
            row.add(nullSafe(app.getState()));
            row.add(avg == null ? "" : avg);
            row.add(interviewRating);
            row.add(interviewDate);
            row.add(interviewLocation);
            row.add(interviewNotes);
            row.add(nullSafe(app.getAppliedAt()));
            row.add(nullSafe(app.getDesiredStartDate()));
            addDegreeCells(
                row,
                app.isApplicantNoBachelorDegree(),
                AdminPdfLabels.NO_BACHELOR_DEGREE,
                app.getApplicantBachelorDegreeName(),
                app.getApplicantBachelorUniversity(),
                app.getApplicantBachelorGrade()
            );
            addDegreeCells(
                row,
                app.isApplicantNoMasterDegree(),
                AdminPdfLabels.NO_MASTER_DEGREE,
                app.getApplicantMasterDegreeName(),
                app.getApplicantMasterUniversity(),
                app.getApplicantMasterGrade()
            );
            row.add(nullSafe(app.getApplicantDegreeStatusExplanation()));
            rows.add(row);
        }
        xlsxWriter.writeSheet(zos, entryPath, "Applications", headers, rows);
    }

    /**
     * Adds the degree, university and grade cells of one degree to an application row. A degree the applicant has
     * ticked as not held shows that it is missing instead of any degree data that may still be stored.
     *
     * @param row         the row to add the cells to
     * @param notHeld     whether the applicant has ticked that they do not hold the degree
     * @param notHeldText the text shown in the degree cell when the degree is not held
     * @param degreeName  the stored name of the degree
     * @param university  the stored university of the degree
     * @param grade       the stored grade of the degree
     */
    private static void addDegreeCells(
        List<Object> row,
        boolean notHeld,
        String notHeldText,
        String degreeName,
        String university,
        String grade
    ) {
        if (notHeld) {
            row.add(notHeldText);
            row.add("");
            row.add("");
            return;
        }
        row.add(nullSafe(degreeName));
        row.add(nullSafe(university));
        row.add(nullSafe(grade));
    }

    private static String nullSafeString(String value) {
        return value == null ? "" : value;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() > max ? value.substring(0, max) + "…" : value;
    }

    AdminJobExportDTO toJobDto(Job job) {
        return new AdminJobExportDTO(
            JobFormDTO.getFromEntity(job),
            job.getResearchGroup() == null ? null : job.getResearchGroup().getResearchGroupId(),
            job.getCreatedAt(),
            job.getLastModifiedAt()
        );
    }

    /**
     * Converts an application into its export DTO. Document paths mirror the filename allocation in
     * {@link #writeApplicationFolder}, so each path matches the file inside the ZIP. Interview data is
     * not inlined; it lives in its own {@code interview/interview.json} so it can be browsed and
     * re-imported independently.
     *
     * @param app the application to convert
     * @return the export DTO
     */
    AdminApplicationExportDTO toApplicationDto(Application app) {
        ApplicationReviewDTO reviewDto = ApplicationReviewDTO.getFromEntity(app.getApplicationReview());

        List<RatingDetailDTO> ratingDtos = ratingRepository
            .findByApplicationApplicationId(app.getApplicationId())
            .stream()
            .map(RatingDetailDTO::getFromEntity)
            .toList();

        List<InternalCommentDetailDTO> commentDtos =
            app.getInternalComments() == null
                ? List.of()
                : app.getInternalComments().stream().map(InternalCommentDetailDTO::getFromEntity).toList();

        Set<ApplicationDocument> appDocs = app.getApplicationDocuments() == null ? Set.of() : app.getApplicationDocuments();
        FolderNameAllocator docPathAllocator = new FolderNameAllocator(false);
        List<DocumentRefDTO> docRefs = appDocs
            .stream()
            .map(doc -> {
                String typeLabel =
                    doc.getDocumentType() == null ? "document" : doc.getDocumentType().name().toLowerCase(java.util.Locale.ROOT);
                String baseName = docPathAllocator.allocate(typeLabel, doc.getDocumentId());
                return new DocumentRefDTO(
                    doc.getDocumentId(),
                    doc.getName(),
                    doc.getDocumentType(),
                    doc.getMimeType(),
                    doc.getSizeBytes(),
                    "documents/" + baseName + AdminExportNaming.extensionForMime(doc.getMimeType())
                );
            })
            .toList();

        return new AdminApplicationExportDTO(
            app.getApplicationId(),
            app.getJob() == null ? null : app.getJob().getJobId(),
            app.getState(),
            app.getDesiredStartDate(),
            app.getAppliedAt(),
            app.getMotivation(),
            app.getSpecialSkills(),
            app.getProjects(),
            ApplicantDTO.getFromApplicationSnapshot(app),
            reviewDto,
            ratingDtos,
            commentDtos,
            docRefs,
            null,
            app.getCreatedAt(),
            app.getLastModifiedAt()
        );
    }

    InterviewDTO toIntervieweeDto(Interviewee interviewee) {
        return InterviewDTO.getFromEntity(interviewee);
    }

    /**
     * Finds the interviewee of an application. Each job has at most one interview process, and an
     * applicant joins it as one interviewee at most.
     *
     * @param app the application
     * @return the interviewee, or {@code null} when the applicant has none for this job
     */
    private Interviewee lookupInterviewee(Application app) {
        if (app.getJob() == null) {
            return null;
        }
        return intervieweeRepository
            .findByApplicantUserIdWithDetails(app.getApplicant().getUser().getUserId())
            .stream()
            .filter(i -> i.getInterviewProcess() != null && i.getInterviewProcess().getJob() != null)
            .filter(i -> i.getInterviewProcess().getJob().getJobId().equals(app.getJob().getJobId()))
            .findFirst()
            .orElse(null);
    }

    private void writeJsonEntry(ZipOutputStream zos, String entryPath, Object payload) {
        try {
            byte[] bytes = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(payload);
            zipExportService.addFileToZip(zos, entryPath, bytes);
        } catch (IOException e) {
            throw new UserDataExportException("Failed to write JSON entry " + entryPath, e);
        }
    }

    /**
     * Writes a text entry, used for error placeholders. Writing is best-effort: when it fails, the
     * stream is almost certainly broken, so the failure is surfaced and the outer loops abort instead of
     * failing on thousands of further entries.
     *
     * @param zos       open ZIP output stream
     * @param entryPath the entry path inside the ZIP
     * @param content   the text to write
     */
    private void writeTextEntry(ZipOutputStream zos, String entryPath, String content) {
        try {
            zipExportService.addFileToZip(zos, entryPath, content.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            log.warn("Failed to write text entry {}: {}", entryPath, e.getMessage());
            rethrowIfStreamBroken(e);
        }
    }

    /**
     * Aborts the export immediately when the underlying response/ZIP stream is
     * no longer writable. Symptoms we treat as fatal: Spring's
     * {@code AsyncRequestNotUsableException} (response already committed and
     * closed by the container) and Java's {@code Deflater has been closed} —
     * once those happen, every subsequent write will fail with the same error,
     * so we save the server (and the logs) by stopping right away.
     *
     * @param e the failure to inspect, including its causes
     */
    static void rethrowIfStreamBroken(Throwable e) {
        Throwable cur = e;
        while (cur != null) {
            String msg = cur.getMessage();
            String name = cur.getClass().getName();
            if (
                name.endsWith("AsyncRequestNotUsableException") ||
                (cur instanceof IllegalStateException && msg != null && msg.contains("Deflater has been closed")) ||
                (cur instanceof IOException && msg != null && msg.contains("Stream closed"))
            ) {
                throw new StreamAbortedException("Export stream is no longer writable: " + msg, e);
            }
            cur = cur.getCause();
        }
    }

    /** Sentinel thrown to short-circuit the export when the response stream dies. */
    static final class StreamAbortedException extends RuntimeException {

        StreamAbortedException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static Object nullSafe(Object value) {
        return value == null ? "" : value;
    }
}
