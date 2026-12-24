package de.tum.cit.aet.ai.constants;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Identifies which AI feature a recorded usage event belongs to. Used by the admin
 * analytics dashboard to plot how often each feature is triggered over time.
 */
@Schema(enumAsRef = true)
public enum AiUsageFeature {
    /** The "Write with DocApply" job description generation on the job creation form. */
    JOB_DESCRIPTION_GENERATION,
    /** The AI translation of a job description between German and English. */
    TRANSLATION,
    /** The applicant-facing extraction of data from uploaded CV / certificate PDFs. */
    DOCUMENT_EXTRACTION,
    /** The automatic translation of a research group email template into its missing language. */
    EMAIL_TEMPLATE_TRANSLATION,
    /** The check of a job description for legal and gender-biased wording, including its transfer to the other language. */
    JOB_DESCRIPTION_ANALYSIS,
}
