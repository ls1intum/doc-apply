package de.tum.cit.aet.usermanagement.dto.auth;

import jakarta.validation.constraints.Size;

/**
 * Minimal, safe profile payload used for OTP-based registration flows.
 * Only includes fields that applicants are allowed to set.
 */
public record UserProfileDTO(@Size(max = 255) String firstName, @Size(max = 255) String lastName) {}
