package de.tum.cit.aet.core.constants;

import java.time.Duration;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * The request limits enforced by {@link de.tum.cit.aet.core.service.RequestRateLimiter}. Limits per client address are
 * generous, because a whole campus can share one address; limits per account or recipient are strict.
 */
@Getter
@RequiredArgsConstructor
public enum RateLimit {
    LOGIN_PER_CLIENT(100, Duration.ofMinutes(10)),
    LOGIN_FAILURES_PER_ACCOUNT(10, Duration.ofMinutes(15)),
    SEND_CODE_PER_CLIENT(50, Duration.ofMinutes(10)),
    OTP_COMPLETE_PER_CLIENT(100, Duration.ofMinutes(10)),
    REGISTRATION_MAIL_PER_USER(3, Duration.ofDays(1)),
    SUBMISSION_PER_APPLICATION(5, Duration.ofDays(1)),
    REFEREE_INVITATION_PER_APPLICANT(20, Duration.ofDays(1)),
    REFEREE_INVITATION_PER_ADDRESS(1, Duration.ofDays(1)),
    AI_REQUEST_PER_USER(300, Duration.ofHours(1)),
    AI_EXTRACTION_PER_USER(30, Duration.ofHours(1)),
    ADDRESS_SUGGESTION_PER_CLIENT(60, Duration.ofMinutes(1)),
    ADDRESS_SUGGESTION_TOTAL(1_000, Duration.ofMinutes(1));

    private final int maxRequests;
    private final Duration window;
}
