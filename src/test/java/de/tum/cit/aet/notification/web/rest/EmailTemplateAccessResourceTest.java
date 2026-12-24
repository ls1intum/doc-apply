package de.tum.cit.aet.notification.web.rest;

import static org.assertj.core.api.Assertions.assertThat;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.notification.constants.EmailType;
import de.tum.cit.aet.notification.domain.EmailTemplate;
import de.tum.cit.aet.notification.dto.EmailTemplateDTO;
import de.tum.cit.aet.notification.dto.EmailTemplateTranslationDTO;
import de.tum.cit.aet.notification.repository.EmailTemplateRepository;
import de.tum.cit.aet.usermanagement.constants.UserRole;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.domain.UserResearchGroupRole;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.usermanagement.repository.UserResearchGroupRoleRepository;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.MvcTestClient;
import de.tum.cit.aet.utility.security.JwtPostProcessors;
import de.tum.cit.aet.utility.testdata.ResearchGroupTestData;
import de.tum.cit.aet.utility.testdata.UserTestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class EmailTemplateAccessResourceTest extends AbstractResourceTest {

    @Autowired
    DatabaseCleaner databaseCleaner;

    @Autowired
    EmailTemplateRepository emailTemplateRepository;

    @Autowired
    ResearchGroupRepository researchGroupRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    UserResearchGroupRoleRepository userResearchGroupRoleRepository;

    @Autowired
    MvcTestClient api;

    @BeforeEach
    void setup() {
        databaseCleaner.clean();
    }

    @Test
    void shouldRejectTemplateWhenBodyIsTooLong() {
        User professor = UserTestData.savedProfessor(userRepository, ResearchGroupTestData.saved(researchGroupRepository));
        EmailTemplateTranslationDTO longText = new EmailTemplateTranslationDTO("Subject", "a".repeat(50_001));
        EmailTemplateTranslationDTO shortText = new EmailTemplateTranslationDTO("Betreff", "Text");

        api
            .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
            .postAndRead(
                "/api/email-templates",
                new EmailTemplateDTO(null, EmailType.APPLICATION_ACCEPTED, longText, shortText),
                Void.class,
                400
            );

        assertThat(emailTemplateRepository.count()).isZero();
    }

    @Test
    void shouldReturnForbiddenWhenProfessorOfAnotherGroupIsOnlyEmployeeOfTheTemplateGroup() {
        ResearchGroup templateGroup = ResearchGroupTestData.saved(researchGroupRepository);
        User professor = UserTestData.savedProfessor(userRepository, ResearchGroupTestData.saved(researchGroupRepository));
        UserResearchGroupRole membership = new UserResearchGroupRole();
        membership.setUser(professor);
        membership.setResearchGroup(templateGroup);
        membership.setRole(UserRole.EMPLOYEE);
        userResearchGroupRoleRepository.save(membership);
        EmailTemplate template = new EmailTemplate();
        template.setResearchGroup(templateGroup);
        template.setEmailType(EmailType.APPLICATION_ACCEPTED);
        template.setSubjectEn("Subject");
        template.setBodyHtmlEn("Body");
        template.setSubjectDe("Betreff");
        template.setBodyHtmlDe("Text");
        template.setCreatedBy(professor);
        template = emailTemplateRepository.save(template);

        api
            .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
            .deleteAndRead("/api/email-templates/" + template.getEmailTemplateId(), null, Void.class, 403);

        assertThat(emailTemplateRepository.findById(template.getEmailTemplateId())).isPresent();
    }
}
