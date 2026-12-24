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
    REGISTRATION_MAIL_PER_USER(3, Duration.ofDays(1));

    private final int maxRequests;
    private final Duration window;
}
