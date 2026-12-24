package de.tum.cit.aet.usermanagement.web;

import de.tum.cit.aet.core.constants.RateLimit;
import de.tum.cit.aet.core.security.annotations.Authenticated;
import de.tum.cit.aet.core.security.annotations.Public;
import de.tum.cit.aet.core.service.CurrentUserService;
import de.tum.cit.aet.core.service.RequestRateLimiter;
import de.tum.cit.aet.core.util.HttpUtils;
import de.tum.cit.aet.usermanagement.service.EmailVerificationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for handling email verification-related endpoints.
 * The verify-code endpoint is optional in production environments because the /otp-complete endpoint orchestrates verification.
 */
@Slf4j
@RestController
@RequestMapping("/api/auth")
public class EmailVerificationResource {

    private final EmailVerificationService service;
    private final CurrentUserService currentUserService;
    private final RequestRateLimiter requestRateLimiter;

    public EmailVerificationResource(
        EmailVerificationService service,
        CurrentUserService currentUserService,
        RequestRateLimiter requestRateLimiter
    ) {
        this.service = service;
        this.currentUserService = currentUserService;
        this.requestRateLimiter = requestRateLimiter;
    }

    /**
     * Sends a welcome/confirmation email to the current user after successful registration.
     *
     * @return HTTP 202 Accepted if the email was queued for sending
     */
    @Authenticated
    @PostMapping("/send-registration-email")
    public ResponseEntity<Void> sendRegistrationEmail() {
        log.info("POST /api/auth/send-registration-email - Sending registration confirmation to the current user");
        requestRateLimiter.acquire(RateLimit.REGISTRATION_MAIL_PER_USER, currentUserService.getUserId());
        service.sendRegistrationConfirmationEmail(currentUserService.getUser().getEmail());
        return ResponseEntity.accepted().build();
    }

    /**
     * Exposes side-effect-free OTP operations such as sending verification codes and optionally verifying them.
     * Handles the request to send a verification code to the specified email.
     * Extracts the email and client IP address from the request, then delegates
     * the sending of the code to the email verification service.
     *
     * @param body    the request body containing the email address and optional registration flag
     * @param request the HTTP servlet request, used to extract the client IP address
     * @return HTTP 202 Accepted if the request to send a code was processed
     */
    @Public
    @PostMapping("/send-code")
    public ResponseEntity<Void> send(@Valid @RequestBody SendCodeRequest body, HttpServletRequest request) {
        log.info("POST /api/auth/send-code - Sending verification code (registration={})", body.registration());
        String clientIp = HttpUtils.getClientIp(request);
        requestRateLimiter.acquire(RateLimit.SEND_CODE_PER_CLIENT, clientIp);
        service.sendCode(body.email(), clientIp, body.registration());
        return ResponseEntity.accepted().build();
    }

    public record SendCodeRequest(@NotBlank @Email String email, boolean registration) {}
}
