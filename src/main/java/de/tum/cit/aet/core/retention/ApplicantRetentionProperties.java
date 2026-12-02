package de.tum.cit.aet.core.retention;

import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for applicant data retention settings.
 *
 * Maps properties prefixed with {@code applicant.retention} from the application
 * configuration into this class. Unknown fields are not allowed to ensure strict
 * configuration validation.
 */
@Data
@ConfigurationProperties(prefix = "applicant.retention", ignoreUnknownFields = false)
public class ApplicantRetentionProperties {

    /**
     * Days before an applicant's data is deleted; at least six months because of GDPR compliance.
     */
    @Min(188)
    private Integer daysBeforeDeletion;

    private Boolean enabled;

    private Boolean dryRun;

    private Integer batchSize;

    private Integer maxRuntimeMinutes;

    private String cron;
}
