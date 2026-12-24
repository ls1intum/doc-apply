package de.tum.cit.aet.usermanagement.domain;

import de.tum.cit.aet.core.domain.export.ExportedUserData;
import de.tum.cit.aet.core.domain.export.UserDataExportProviderType;
import de.tum.cit.aet.usermanagement.constants.ResearchGroupState;
import de.tum.cit.aet.usermanagement.constants.UserRole;
import jakarta.persistence.*;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * A connection between a user, a research group and a role.
 */
@Getter
@Setter
@Entity
@ExportedUserData(by = UserDataExportProviderType.STAFF)
@Table(name = "user_research_group_roles")
public class UserResearchGroupRole {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "user_research_group_role_id", nullable = false)
    private UUID userResearchGroupRoleId;

    @ManyToOne
    @JoinColumn(name = "user_id")
    private User user;

    @ManyToOne
    @JoinColumn(name = "research_group_id")
    private ResearchGroup researchGroup;

    @Enumerated(EnumType.STRING)
    @Column(name = "role")
    private UserRole role;

    /**
     * Whether this role currently grants permissions. A professor or employee role counts only while its research
     * group is active, so withdrawing a group suspends its members without losing their membership.
     *
     * @return true if the role grants its permissions
     */
    public boolean isEffective() {
        boolean groupBound = role == UserRole.PROFESSOR || role == UserRole.EMPLOYEE;
        return !groupBound || researchGroup == null || researchGroup.getState() == ResearchGroupState.ACTIVE;
    }
}
