package de.tum.cit.aet.application.constants;

import de.tum.cit.aet.usermanagement.constants.UserRole;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum ApplicationState {
    SAVED("SAVED", EnumSet.of(UserRole.APPLICANT)),
    SENT("SENT", EnumSet.of(UserRole.APPLICANT)),
    ACCEPTED("ACCEPTED", EnumSet.of(UserRole.PROFESSOR, UserRole.EMPLOYEE)),
    IN_REVIEW("IN_REVIEW", EnumSet.of(UserRole.PROFESSOR, UserRole.EMPLOYEE)),
    REJECTED("REJECTED", EnumSet.of(UserRole.PROFESSOR, UserRole.EMPLOYEE)),
    WITHDRAWN("WITHDRAWN", EnumSet.of(UserRole.APPLICANT)),
    JOB_CLOSED("JOB_CLOSED", EnumSet.of(UserRole.PROFESSOR, UserRole.EMPLOYEE)),
    JOB_CLOSED_DRAFT("JOB_CLOSED_DRAFT", EnumSet.of(UserRole.APPLICANT)),
    INTERVIEW("INTERVIEW", EnumSet.of(UserRole.PROFESSOR, UserRole.EMPLOYEE));

    private final String value;
    private final Set<UserRole> UserRoles;

    public static Set<ApplicationState> getPermittedStatesByUserRole(UserRole group) {
        return Arrays.stream(values())
            .filter(status -> status.getUserRoles().contains(group))
            .collect(Collectors.toSet());
    }

    /**
     * Checks whether the application is still an unsubmitted draft that only the applicant may see.
     *
     * @return true if the state is SAVED or JOB_CLOSED_DRAFT
     */
    public boolean isDraft() {
        return this == SAVED || this == JOB_CLOSED_DRAFT;
    }

    /**
     * Checks whether the application was submitted and still waits for a decision of the research group.
     *
     * @return true if the state is SENT, IN_REVIEW or INTERVIEW
     */
    public boolean isAwaitingDecision() {
        return this == SENT || this == IN_REVIEW || this == INTERVIEW;
    }
}
