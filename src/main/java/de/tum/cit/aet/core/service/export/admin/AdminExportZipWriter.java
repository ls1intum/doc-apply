package de.tum.cit.aet.core.service.export.admin;

import de.tum.cit.aet.core.constants.AdminExportType;
import de.tum.cit.aet.core.exception.UserDataExportException;
import de.tum.cit.aet.core.service.ZipExportService;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.zip.Deflater;
import java.util.zip.ZipOutputStream;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Orchestrates admin bulk exports: opens a {@link ZipOutputStream} on the supplied
 * {@link OutputStream} (typically a {@code FileOutputStream} pointing at the task's
 * temp file) and dispatches to the right strategy based on {@link AdminExportType}.
 *
 * The {@link ExportManifest} is owned by the calling task — counts and failures
 * recorded by the strategies flow back into the same instance the task exposes via
 * its polling endpoint, so progress is visible live without finalizing the manifest.
 * The same manifest is rendered to {@code manifest.json} at the ZIP root once the
 * build is finished.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminExportZipWriter {

    private final JobsExportStrategy jobsExportStrategy;
    private final FullAdminExportStrategy fullAdminExportStrategy;
    private final UsersAndOrgsExportStrategy usersAndOrgsExportStrategy;
    private final ApplicationsOnlyExportStrategy applicationsOnlyExportStrategy;
    private final ZipExportService zipExportService;
    private final ObjectMapper objectMapper;

    /**
     * Streams a fully built admin export ZIP into the supplied output stream.
     * The caller owns both the stream's lifecycle and the manifest — they can
     * call {@link ExportManifest#snapshot()} on the manifest at any time during
     * the build to read live progress. The manifest is written even on partial or aborted runs, so the
     * recipient sees {@code status=ABORTED} if any bytes still make it through a broken stream.
     *
     * @param out      destination stream to write the ZIP into
     * @param type     which kind of admin export to produce
     * @param manifest export-wide audit trail; must already be constructed by the caller
     */
    public void writeExport(@NonNull OutputStream out, @NonNull AdminExportType type, @NonNull ExportManifest manifest) {
        try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(out))) {
            zos.setLevel(Deflater.BEST_COMPRESSION);

            try {
                switch (type) {
                    case JOBS_OPEN, JOBS_EXPIRED, JOBS_CLOSED, JOBS_DRAFT -> jobsExportStrategy.exportJobs(zos, type, manifest);
                    case FULL_ADMIN -> fullAdminExportStrategy.exportFull(zos, manifest);
                    case USERS_AND_ORGS -> usersAndOrgsExportStrategy.exportUsersAndOrgs(zos, manifest);
                    case APPLICATIONS_ONLY -> applicationsOnlyExportStrategy.exportApplications(zos, manifest);
                }
            } catch (JobsExportStrategy.StreamAbortedException sae) {
                log.error("Admin export {} aborted: {}", type, sae.getMessage());
                manifest.aborted(sae.getMessage());
            }

            writeManifest(zos, manifest);

            zos.finish();
        } catch (IOException e) {
            throw new UserDataExportException("Failed to write admin export ZIP for " + type, e);
        }
    }

    /**
     * Writes {@code manifest.json} as the last entry. When even this fails, the ZIP is already broken, so
     * the failure is only logged.
     *
     * @param zos      open ZIP output stream
     * @param manifest export-wide audit trail
     */
    private void writeManifest(ZipOutputStream zos, ExportManifest manifest) {
        try {
            ExportManifest.Payload payload = manifest.finish();
            byte[] bytes = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(payload);
            zipExportService.addFileToZip(zos, "manifest.json", bytes);
        } catch (Exception e) {
            log.error("Failed to write manifest.json (export will not be verifiable)", e);
        }
    }
}
