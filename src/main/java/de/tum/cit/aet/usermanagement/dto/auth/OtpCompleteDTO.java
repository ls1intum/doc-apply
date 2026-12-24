package de.tum.cit.aet.usermanagement.dto.auth;

import de.tum.cit.aet.usermanagement.constants.OtpPurpose;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Single-call OTP completion request. Validates the OTP and performs the requested purpose.
 */
public record OtpCompleteDTO(
    @NotBlank @Email @Size(max = 320) String email,
    @NotBlank @Size(max = 32) String code,
    @NotNull OtpPurpose purpose,
    @Valid UserProfileDTO profile
) {}
