package de.tum.cit.aet.core.domain.export;

/**
 * Provider categories used by {@link ExportedUserData} to declare ownership of export logic.
 *
 * The values model which export section/provider is responsible for an entity:
 * - {@link #APPLICANT}: applicant-related data, exported into the {@code applicantData} section
 * - {@link #STAFF}: staff/professor/employee/admin-related data, exported into {@code staffData}
 * - {@link #USER_SETTINGS}: base account/profile/settings data, exported independently of staff/applicant sections
 *
 * Runtime effect:
 * - APPLICANT section contribution is only considered if the user has APPLICANT role.
 * - STAFF section contribution is only considered if the user has PROFESSOR/EMPLOYEE/ADMIN role.
 * - USER_SETTINGS is always considered.
 */
public enum UserDataExportProviderType {
    APPLICANT,
    STAFF,
    USER_SETTINGS,
}
