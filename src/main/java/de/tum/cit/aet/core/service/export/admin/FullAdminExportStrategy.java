package de.tum.cit.aet.core.service.export.admin;

import de.tum.cit.aet.application.domain.Application;
import de.tum.cit.aet.application.repository.ApplicationRepository;
import de.tum.cit.aet.core.constants.AdminExportType;
import de.tum.cit.aet.core.dto.exportdata.admin.AdminApplicationExportDTO;
import de.tum.cit.aet.core.dto.exportdata.admin.AdminJobExportDTO;
import de.tum.cit.aet.core.dto.exportdata.admin.AdminUserExportDTO;
import de.tum.cit.aet.core.exception.UserDataExportException;
import de.tum.cit.aet.core.service.ZipExportService;
import de.tum.cit.aet.job.constants.JobState;
import de.tum.cit.aet.job.domain.Job;
import de.tum.cit.aet.job.repository.JobRepository;
import de.tum.cit.aet.usermanagement.constants.ResearchGroupState;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.zip.ZipOutputStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Composes the full admin export ZIP. Only research groups in state
 * {@link ResearchGroupState#ACTIVE} are included; each one becomes a top-level
 * folder containing its members and a {@code jobs/} subtree split by job state
 * (open / expired / closed / drafts). Jobs that have no research group at all
 * land in {@code orphans/jobs/}, and the top-level {@code _machine_readable/}
 * folder carries flat JSON dumps of every entity for re-import.
 *
 * The top level holds a README, {@code _machine_readable/} ({@code jobs.json}, {@code applications.json},
 * {@code users.json}, {@code research_groups.json}), {@code research_groups_overview.xlsx}, one folder
 * per research group and {@code orphans/jobs/}. Each research group folder holds
 * {@code _machine_readable/research_group.json}, {@code members_overview.xlsx} and
 * {@code jobs/open/}, {@code jobs/expired/}, {@code jobs/closed/} and {@code jobs/drafts/}.
 * Folder names carry no UUID suffix, because every entity's id is already in the JSON files; slug
 * collisions get an auto-incrementing suffix. Every bucket includes all application states, including
 * {@code SAVED}, because the full admin export is the comprehensive backup.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FullAdminExportStrategy {

    private final JobsExportStrategy jobsExportStrategy;
    private final ResearchGroupsExportStrategy researchGroupsExportStrategy;
    private final ResearchGroupRepository researchGroupRepository;
    private final JobRepository jobRepository;
    private final ApplicationRepository applicationRepository;
    private final UserRepository userRepository;
    private final ZipExportService zipExportService;
    private final ObjectMapper objectMapper;

    /**
     * Builds the full admin export into the supplied ZIP output stream.
     *
     * @param zos      open ZIP output stream rooted at the export's top-level folder
     * @param manifest export-wide audit trail recording every entity that makes it into the ZIP
     */
    public void exportFull(ZipOutputStream zos, ExportManifest manifest) {
        // 1) Active research groups only; DRAFT and DENIED groups are excluded by design
        List<ResearchGroup> allRgs = researchGroupRepository.findAll();
        List<ResearchGroup> groups = allRgs
            .stream()
            .filter(rg -> rg.getState() == ResearchGroupState.ACTIVE)
            .sorted(Comparator.comparing(ResearchGroup::getName, Comparator.nullsLast(Comparator.naturalOrder())))
            .toList();
        if (log.isDebugEnabled()) {
            log.debug(
                "Full admin export: {} research groups in DB, {} are ACTIVE and will be included. Excluded by state: {}",
                allRgs.size(),
                groups.size(),
                allRgs
                    .stream()
                    .filter(rg -> rg.getState() != ResearchGroupState.ACTIVE)
                    .map(rg -> rg.getName() + "[" + rg.getState() + "]")
                    .toList()
            );
        }

        // 2) Pre-group all jobs by research group id so each group folder can read its own list once
        List<Job> allJobs = jobRepository.findAll();
        Map<UUID, List<Job>> jobsByRg = allJobs
            .stream()
            .filter(j -> j.getResearchGroup() != null)
            .collect(Collectors.groupingBy(j -> j.getResearchGroup().getResearchGroupId()));

        manifest.expect(ExportManifest.Category.RESEARCH_GROUP, groups.size());

        // 3) One folder per research group, with its jobs split into the four state buckets
        FolderNameAllocator rgAllocator = new FolderNameAllocator(false);
        for (ResearchGroup rg : groups) {
            String rgFolder = rgAllocator.allocate(rg.getName(), rg.getResearchGroupId()) + "/";
            try {
                researchGroupsExportStrategy.writeGroupFolder(zos, rgFolder, rg, true);
                manifest.exported(ExportManifest.Category.RESEARCH_GROUP);
            } catch (JobsExportStrategy.StreamAbortedException sae) {
                throw sae;
            } catch (Exception e) {
                log.warn("Failed to write research group folder for {}", rg.getResearchGroupId(), e);
                manifest.failed(ExportManifest.Category.RESEARCH_GROUP, rg.getResearchGroupId(), rg.getName(), e);
                JobsExportStrategy.rethrowIfStreamBroken(e);
            }

            List<Job> rgJobs = jobsByRg.getOrDefault(rg.getResearchGroupId(), List.of());
            if (rgJobs.isEmpty()) {
                continue;
            }

            List<Job> openJobs = jobsExportStrategy.filterJobs(rgJobs, AdminExportType.JOBS_OPEN);
            List<Job> expiredJobs = jobsExportStrategy.filterJobs(rgJobs, AdminExportType.JOBS_EXPIRED);
            List<Job> closedJobs = jobsExportStrategy.filterJobs(rgJobs, AdminExportType.JOBS_CLOSED);
            List<Job> draftJobs = rgJobs
                .stream()
                .filter(j -> j.getState() == JobState.DRAFT)
                .toList();

            writeBucket(zos, rgFolder + "jobs/open/", openJobs, true, manifest);
            writeBucket(zos, rgFolder + "jobs/expired/", expiredJobs, true, manifest);
            writeBucket(zos, rgFolder + "jobs/closed/", closedJobs, true, manifest);
            writeBucket(zos, rgFolder + "jobs/drafts/", draftJobs, true, manifest);
        }

        // 4) Top-level research groups overview workbook, with the same active groups as the loop above
        researchGroupsExportStrategy.writeOverviewSheet(zos, "research_groups_overview.xlsx", groups);

        // 5) Orphan jobs without a research group; healthy data leaves this empty
        List<Job> orphanJobs = allJobs
            .stream()
            .filter(j -> j.getResearchGroup() == null)
            .toList();
        if (!orphanJobs.isEmpty()) {
            jobsExportStrategy.writeJobsInto(zos, "orphans/jobs/", orphanJobs, true, false, true, manifest);
        }

        // 6) Top-level machine-readable dumps: flat lists of every entity, not filtered by state
        List<AdminJobExportDTO> jobDtos = allJobs.stream().map(jobsExportStrategy::toJobDto).toList();
        writeJsonEntry(zos, "_machine_readable/jobs.json", jobDtos);

        List<Application> allApplications = applicationRepository.findAll();
        List<AdminApplicationExportDTO> appDtos = allApplications.stream().map(jobsExportStrategy::toApplicationDto).toList();
        writeJsonEntry(zos, "_machine_readable/applications.json", appDtos);

        List<User> allUsers = userRepository.findAll();
        manifest.expect(ExportManifest.Category.USER, allUsers.size());
        List<AdminUserExportDTO> userDtos = allUsers
            .stream()
            .map(u -> {
                try {
                    AdminUserExportDTO dto = AdminUserExportDTO.getFromEntity(u);
                    manifest.exported(ExportManifest.Category.USER);
                    return dto;
                } catch (Exception e) {
                    manifest.failed(ExportManifest.Category.USER, u.getUserId(), u.getEmail(), e);
                    return null;
                }
            })
            .filter(java.util.Objects::nonNull)
            .toList();
        writeJsonEntry(zos, "_machine_readable/users.json", userDtos);

        writeJsonEntry(zos, "_machine_readable/research_groups.json", groups.stream().map(researchGroupsExportStrategy::toDto).toList());
    }

    /**
     * Writes one job-state bucket of a research group. Folder names stay free of UUIDs, which live only
     * in the JSON files, and every machine-readable file is kept for re-import.
     *
     * @param zos              open ZIP output stream
     * @param basePath         the bucket folder inside the ZIP, ending in {@code "/"}
     * @param jobs             the jobs of the bucket
     * @param includeAllStates whether to include every application state
     * @param manifest         export-wide audit trail
     */
    private void writeBucket(ZipOutputStream zos, String basePath, List<Job> jobs, boolean includeAllStates, ExportManifest manifest) {
        if (jobs.isEmpty()) {
            return;
        }
        jobsExportStrategy.writeJobsInto(zos, basePath, jobs, includeAllStates, false, true, manifest);
    }

    private void writeJsonEntry(ZipOutputStream zos, String entryPath, Object payload) {
        try {
            byte[] bytes = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(payload);
            zipExportService.addFileToZip(zos, entryPath, bytes);
        } catch (IOException e) {
            throw new UserDataExportException("Failed to write JSON entry " + entryPath, e);
        }
    }
}
