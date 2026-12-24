package de.tum.cit.aet.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import de.tum.cit.aet.application.domain.Application;
import de.tum.cit.aet.core.constants.Language;
import de.tum.cit.aet.core.service.SiteSettingService;
import de.tum.cit.aet.job.domain.Job;
import de.tum.cit.aet.notification.constants.SignoffType;
import de.tum.cit.aet.usermanagement.domain.Applicant;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.User;
import freemarker.template.Configuration;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

class TemplateProcessingServiceTest {

    private TemplateProcessingService service;

    /**
     * An uninitialized SiteSettingService returns the default site name without touching the repository.
     */
    @BeforeEach
    void init() {
        Configuration cfg = new Configuration(Configuration.VERSION_2_3_34);
        cfg.setClassLoaderForTemplateLoading(getClass().getClassLoader(), "/templates");
        service = new TemplateProcessingService(cfg, new SiteSettingService(null));
        ReflectionTestUtils.setField(service, "url", "http://localhost:9000");
    }

    @Nested
    class RenderSubjectTests {

        @Test
        void renderSubject_withRawString_substitutesVariables() {
            Application application = sampleApplication("Alice", "Smith");

            String rendered = service.renderSubject("Hello ${APPLICANT_FIRST_NAME}", application);

            assertThat(rendered).isEqualTo("DocApply - Hello Alice");
        }

        @Test
        void shouldKeepSubjectAsWrittenWhenItIsNoKnownPlaceholder() {
            String rendered = service.renderSubject("${1+1} <#if true>x</#if> ${UNKNOWN!}\r\nBcc: x", sampleApplication("Alice", "Smith"));

            assertThat(rendered).isEqualTo("DocApply - ${1+1} <#if true>x</#if> ${UNKNOWN!} Bcc: x");
        }
    }

    @Nested
    class RenderTemplateTests {

        @Test
        void renderTemplate_buildsHtmlWithVariableSubstitution() {
            Application application = sampleApplication("Bob", "Smith");
            String body = "<p>Hi ${APPLICANT_FIRST_NAME}</p>";

            String rendered = service.renderTemplate(Language.ENGLISH, body, application);

            assertThat(rendered).contains("Hi Bob");
        }

        @Test
        void shouldOnlyFillKnownPlaceholdersWhenBodyWasWrittenByResearchGroup() {
            Application application = sampleApplication("<b>Bob</b>", "Smith");
            application.getJob().getResearchGroup().setName("A <b>B</b>");
            String body = "<p>Hi ${APPLICANT_FIRST_NAME!}, ${1+1} ${JOB_TITLE?upper_case}</p>";

            String rendered = service.renderCustomTemplate(Language.ENGLISH, body, application, SignoffType.RESEARCH_GROUP, false);

            assertThat(rendered)
                .contains("Hi &lt;b&gt;Bob&lt;/b&gt;, ${1+1} ${JOB_TITLE?upper_case}")
                .contains("Your A &lt;b&gt;B&lt;/b&gt; Team");
        }

        @ParameterizedTest(name = "should append the {1} signoff in {0}")
        @CsvSource(
            {
                "ENGLISH, SYSTEM, Your DocApply Team, Your RG Team",
                "GERMAN, RESEARCH_GROUP, Dein RG Team, Dein DocApply Team",
                "GERMAN, SYSTEM_FORMAL, Ihr DocApply Team, Dein DocApply Team",
                "ENGLISH, NONE, Hi, Your DocApply Team",
            }
        )
        void shouldAppendMatchingSignoffWhenSignoffTypeIsGiven(Language language, SignoffType signoff, String expected, String forbidden) {
            Application application = sampleApplication("Alice", "Smith");

            String rendered = service.renderTemplate(language, "<p>Hi</p>", application, signoff, false);

            assertThat(rendered).contains(expected).doesNotContain(forbidden);
        }
    }

    @Nested
    class NotificationSettingsLinkTests {

        @ParameterizedTest(name = "should link to notification settings in {0}")
        @CsvSource({ "ENGLISH, Manage your email notifications", "GERMAN, E-Mail-Benachrichtigungen verwalten" })
        void shouldLinkToNotificationSettingsWhenEmailIsUserConfigurable(Language language, String linkText) {
            Application application = sampleApplication("Alice", "Smith");

            String rendered = service.renderTemplate(language, "<p>Hi</p>", application, SignoffType.NONE, true);

            assertThat(rendered).contains("href=\"http://localhost:9000/settings?tab=notifications\"").contains(linkText);
        }

        @Test
        void shouldNotLinkToNotificationSettingsWhenEmailIsMandatory() {
            Application application = sampleApplication("Alice", "Smith");

            String rendered = service.renderTemplate(Language.ENGLISH, "<p>Hi</p>", application, SignoffType.NONE, false);

            assertThat(rendered).doesNotContain("/settings?tab=notifications").doesNotContain("Manage your email notifications");
        }

        @Test
        void shouldLinkToNotificationSettingsWhenCustomBodyIsUserConfigurable() {
            String rendered = service.renderRawTemplate(Language.ENGLISH, "<p>Congratulations</p>", SignoffType.NONE, true);

            assertThat(rendered).contains("Congratulations").contains("/settings?tab=notifications");
        }
    }

    private Application sampleApplication(String firstName, String lastName) {
        User user = new User();
        user.setFirstName(firstName);
        user.setLastName(lastName);
        user.setEmail(firstName + "@test.local");

        Applicant applicant = new Applicant();
        applicant.setUser(user);

        Job job = new Job();
        job.setJobId(UUID.randomUUID());
        job.setTitle("Test Job");
        ResearchGroup rg = new ResearchGroup();
        rg.setName("RG");
        job.setResearchGroup(rg);

        User professor = new User();
        professor.setFirstName("Prof");
        professor.setLastName("Smith");
        professor.setEmail("prof@test.local");
        job.setSupervisingProfessor(professor);

        Application app = new Application();
        app.setApplicationId(UUID.randomUUID());
        app.setApplicant(applicant);
        app.setJob(job);
        return app;
    }
}
