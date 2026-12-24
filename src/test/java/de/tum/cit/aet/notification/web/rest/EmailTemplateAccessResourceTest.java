package de.tum.cit.aet.notification.web.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.application.domain.Application;
import de.tum.cit.aet.application.repository.ApplicationRepository;
import de.tum.cit.aet.evaluation.constants.RejectReason;
import de.tum.cit.aet.evaluation.dto.AcceptDTO;
import de.tum.cit.aet.evaluation.dto.RejectDTO;
import de.tum.cit.aet.evaluation.service.ApplicationEvaluationService;
import de.tum.cit.aet.job.constants.JobState;
import de.tum.cit.aet.job.domain.Job;
import de.tum.cit.aet.job.repository.JobRepository;
import de.tum.cit.aet.notification.constants.EmailType;
import de.tum.cit.aet.notification.domain.EmailTemplate;
import de.tum.cit.aet.notification.dto.EmailTemplateDTO;
import de.tum.cit.aet.notification.dto.EmailTemplateTranslationDTO;
import de.tum.cit.aet.notification.repository.EmailTemplateRepository;
import de.tum.cit.aet.notification.service.AsyncEmailSender;
import de.tum.cit.aet.notification.service.EmailService;
import de.tum.cit.aet.usermanagement.constants.UserRole;
import de.tum.cit.aet.usermanagement.domain.Applicant;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.repository.ApplicantRepository;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.usermanagement.repository.UserResearchGroupRoleRepository;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.MvcTestClient;
import de.tum.cit.aet.utility.security.JwtPostProcessors;
import de.tum.cit.aet.utility.testdata.ApplicantTestData;
import de.tum.cit.aet.utility.testdata.ApplicationTestData;
import de.tum.cit.aet.utility.testdata.EmailTemplateTestData;
import de.tum.cit.aet.utility.testdata.JobTestData;
import de.tum.cit.aet.utility.testdata.ResearchGroupTestData;
import de.tum.cit.aet.utility.testdata.UserTestData;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.time.LocalDate;
import java.util.Map;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.util.ReflectionTestUtils;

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
    ApplicantRepository applicantRepository;

    @Autowired
    ApplicationRepository applicationRepository;

    @Autowired
    JobRepository jobRepository;

    @Autowired
    ApplicationEvaluationService applicationEvaluationService;

    @Autowired
    EmailService emailService;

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
    void shouldKeepEscapedTextWhenTemplateIsOpenedForEditing() {
        User professor = UserTestData.savedProfessor(userRepository, ResearchGroupTestData.saved(researchGroupRepository));
        String body =
            "<p>a &lt; b &lt;img src=\"https://example.com/x.png\"&gt; " +
            "<span class=\"mention\" data-id=\"JOB_TITLE\">Job</span> <span class=\"mention\" data-id=\"UNKNOWN\">Other</span></p>";
        EmailTemplateTranslationDTO translation = new EmailTemplateTranslationDTO("Subject", body);
        api.with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"));

        EmailTemplateDTO created = api.postAndRead(
            "/api/email-templates",
            new EmailTemplateDTO(null, EmailType.APPLICATION_ACCEPTED, translation, translation),
            EmailTemplateDTO.class,
            201
        );
        String opened = api
            .getAndRead("/api/email-templates/" + created.emailTemplateId(), Map.of(), EmailTemplateDTO.class, 200)
            .english()
            .body();

        assertThat(Jsoup.parse(opened).select("img")).isEmpty();
        assertThat(Jsoup.parse(opened).text()).startsWith("a < b <img src=\"https://example.com/x.png\">").endsWith("Other");
        assertThat(Jsoup.parse(opened).select("span.mention").eachAttr("data-id")).containsExactly("JOB_TITLE");
    }

    @Nested
    class SendDecisionEmails {

        private final JavaMailSender mailSender = mock(JavaMailSender.class);
        private Object originalSender;
        private Object originalMailSenderProvider;
        private ResearchGroup group;
        private User professor;
        private Application application;

        @BeforeEach
        void setUpMail() {
            // 1) Send emails without a separate thread and hand them to a mail server mock
            ObjectProvider<JavaMailSender> mailSenderProvider = mock();
            when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);
            when(mailSender.createMimeMessage()).thenReturn(new JavaMailSenderImpl().createMimeMessage());
            originalSender = ReflectionTestUtils.getField(applicationEvaluationService, "sender");
            originalMailSenderProvider = ReflectionTestUtils.getField(emailService, "mailSenderProvider");
            ReflectionTestUtils.setField(applicationEvaluationService, "sender", new AsyncEmailSender(emailService));
            ReflectionTestUtils.setField(emailService, "mailSenderProvider", mailSenderProvider);

            // 2) Save an application whose applicant and research group have markup in their names
            group = ResearchGroupTestData.saved(researchGroupRepository);
            group.setName("A <b>B</b>");
            group = researchGroupRepository.save(group);
            professor = UserTestData.savedProfessor(userRepository, group);
            Applicant applicant = ApplicantTestData.savedWithNewUser(applicantRepository, userRepository);
            applicant.getUser().setFirstName("<b>Bob</b>");
            userRepository.save(applicant.getUser());
            Job job = JobTestData.saved(jobRepository, professor, group, "Job", JobState.PUBLISHED, LocalDate.now().plusDays(7));
            application = ApplicationTestData.savedSent(applicationRepository, job, applicant);
            api.with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"));
        }

        @AfterEach
        void restoreMail() {
            ReflectionTestUtils.setField(applicationEvaluationService, "sender", originalSender);
            ReflectionTestUtils.setField(emailService, "mailSenderProvider", originalMailSenderProvider);
        }

        private MimeMessage sentMessage() {
            ArgumentCaptor<MimeMessage> message = ArgumentCaptor.forClass(MimeMessage.class);
            verify(mailSender).send(message.capture());
            return message.getValue();
        }

        private static String textOf(Object content) throws IOException, MessagingException {
            return content instanceof Multipart multipart ? textOf(multipart.getBodyPart(0).getContent()) : content.toString();
        }

        @Test
        void shouldOnlyFillKnownPlaceholdersWhenResearchGroupWroteTheTemplate() throws IOException, MessagingException {
            EmailTemplateTranslationDTO translation = new EmailTemplateTranslationDTO(
                "${1+1} <#if true>x</#if> ${UNKNOWN!}\r\nBcc: x",
                "<p>Hi <span class=\"mention\" data-id=\"APPLICANT_FIRST_NAME\">Name</span>, ${1+1} ${JOB_TITLE?upper_case}</p>"
            );
            api.postAndRead(
                "/api/email-templates",
                new EmailTemplateDTO(null, EmailType.APPLICATION_REJECTED_JOB_FILLED, translation, translation),
                EmailTemplateDTO.class,
                201
            );

            api.postAndRead(
                "/api/evaluation/applications/" + application.getApplicationId() + "/reject",
                new RejectDTO(RejectReason.JOB_FILLED, true),
                Void.class,
                204
            );

            MimeMessage message = sentMessage();
            assertThat(message.getSubject()).isEqualTo("DocApply - ${1+1} <#if true>x</#if> ${UNKNOWN!} Bcc: x");
            assertThat(textOf(message.getContent()))
                .contains("Hi &lt;b&gt;Bob&lt;/b&gt;, ${1+1} ${JOB_TITLE?upper_case}")
                .contains("Your A &lt;b&gt;B&lt;/b&gt; Team");
        }

        @Test
        void shouldUseTemplateSubjectWhenOnlyTheMessageIsCustom() throws IOException, MessagingException {
            EmailTemplate template = EmailTemplateTestData.saved(emailTemplateRepository, group, professor, EmailType.APPLICATION_ACCEPTED);

            api.postAndRead(
                "/api/evaluation/applications/" + application.getApplicationId() + "/accept",
                new AcceptDTO("<p>Welcome on board</p>", true, false),
                Void.class,
                204
            );

            MimeMessage message = sentMessage();
            assertThat(message.getSubject()).isEqualTo("DocApply - " + template.getSubjectEn());
            assertThat(textOf(message.getContent())).contains("Welcome on board");
        }
    }

    @Test
    void shouldReturnForbiddenWhenProfessorOfAnotherGroupIsOnlyEmployeeOfTheTemplateGroup() {
        ResearchGroup templateGroup = ResearchGroupTestData.saved(researchGroupRepository);
        User professor = UserTestData.savedProfessor(userRepository, ResearchGroupTestData.saved(researchGroupRepository));
        UserTestData.savedMembership(userResearchGroupRoleRepository, professor, templateGroup, UserRole.EMPLOYEE);
        EmailTemplate template = EmailTemplateTestData.saved(
            emailTemplateRepository,
            templateGroup,
            professor,
            EmailType.APPLICATION_ACCEPTED
        );

        api
            .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
            .deleteAndRead("/api/email-templates/" + template.getEmailTemplateId(), null, Void.class, 403);

        assertThat(emailTemplateRepository.findById(template.getEmailTemplateId())).isPresent();
    }
}
