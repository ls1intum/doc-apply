package de.tum.cit.aet.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tum.cit.aet.core.constants.Language;
import de.tum.cit.aet.core.documents.service.DocumentService;
import de.tum.cit.aet.notification.constants.EmailType;
import de.tum.cit.aet.notification.service.EmailTemplateService.EmailContent;
import de.tum.cit.aet.notification.service.mail.Email;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.User;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith({ MockitoExtension.class, OutputCaptureExtension.class })
class EmailServiceTest {

    @Mock
    private TemplateProcessingService templateProcessingService;

    @Mock
    private ObjectProvider<JavaMailSender> mailSenderProvider;

    @Mock
    private DocumentService documentService;

    @Mock
    private EmailSettingService emailSettingService;

    @Mock
    private EmailTemplateService emailTemplateService;

    @Mock
    private JavaMailSender mailSender;

    @InjectMocks
    private EmailService emailService;

    private Email.EmailBuilder baseEmail;

    @BeforeEach
    void init() {
        ReflectionTestUtils.setField(emailService, "from", "noreply@test.local");
        ReflectionTestUtils.setField(emailService, "fromName", "Test");
        baseEmail = Email.builder().to(user("to@test.local")).emailType(EmailType.APPLICATION_SENT).researchGroup(new ResearchGroup());
    }

    @ParameterizedTest(name = "should render {0} with notification settings link = {1}")
    @CsvSource({ "APPLICATION_SENT, true", "RESEARCH_GROUP_APPROVED, false" })
    void shouldRenderResolvedTemplateWhenNoCustomBodyOrSubjectIsSet(EmailType emailType, boolean userConfigurable) {
        ReflectionTestUtils.setField(emailService, "emailEnabled", false);
        when(emailTemplateService.resolveContent(any(ResearchGroup.class), eq(emailType), eq(Language.ENGLISH))).thenReturn(
            new EmailContent("Hello", "<p>body</p>", false)
        );
        when(templateProcessingService.renderSubject(eq("Hello"), any())).thenReturn("rendered-subject");
        when(
            templateProcessingService.renderTemplate(eq(Language.ENGLISH), eq("<p>body</p>"), any(), any(), eq(userConfigurable))
        ).thenReturn("rendered-body");
        lenient().when(emailSettingService.canNotify(any(), any())).thenReturn(true);

        Email email = baseEmail.emailType(emailType).content(new Object()).build();
        ReflectionTestUtils.invokeMethod(emailService, "send", email);

        verify(templateProcessingService).renderSubject(eq("Hello"), any());
        verify(templateProcessingService).renderTemplate(eq(Language.ENGLISH), eq("<p>body</p>"), any(), any(), eq(userConfigurable));
    }

    @Test
    void shouldKeepBodyOutOfTheLogWhenSendingIsDisabled(CapturedOutput output) {
        ReflectionTestUtils.setField(emailService, "emailEnabled", false);
        when(templateProcessingService.prefixSubject("Your code")).thenReturn("Your code");
        when(templateProcessingService.renderRawTemplate(any(), anyString(), any(), eq(true))).thenReturn("<p>code 482913</p>");

        ReflectionTestUtils.invokeMethod(emailService, "send", baseEmail.customSubject("Your code").customBody("<p>x</p>").build());

        assertThat(output).contains("Email sending is disabled").doesNotContain("482913").doesNotContain("to@test.local");
    }

    @Test
    void send_skipsTemplateLookup_whenCustomSubjectAndBodyAreSet() {
        ReflectionTestUtils.setField(emailService, "emailEnabled", false);
        when(templateProcessingService.prefixSubject("Custom")).thenReturn("Custom");
        when(templateProcessingService.renderRawTemplate(eq(Language.ENGLISH), anyString(), any(), eq(true))).thenReturn("body");
        lenient().when(emailSettingService.canNotify(any(), any())).thenReturn(true);

        Email email = baseEmail.customSubject("Custom").customBody("<p>x</p>").build();
        ReflectionTestUtils.invokeMethod(emailService, "send", email);

        verify(emailTemplateService, org.mockito.Mockito.never()).resolveContent(any(), any(), any());
    }

    @Test
    void shouldUseTemplateSubjectWhenOnlyBodyIsCustom() {
        ReflectionTestUtils.setField(emailService, "emailEnabled", false);
        when(emailTemplateService.resolveContent(any(), any(), any())).thenReturn(new EmailContent("Hello", "<p>body</p>", false));
        when(templateProcessingService.renderSubject(eq("Hello"), any())).thenReturn("rendered-subject");
        when(templateProcessingService.renderRawTemplate(eq(Language.ENGLISH), eq("<p>x</p>"), any(), eq(true))).thenReturn("body");
        lenient().when(emailSettingService.canNotify(any(), any())).thenReturn(true);

        ReflectionTestUtils.invokeMethod(emailService, "send", baseEmail.content(new Object()).customBody("<p>x</p>").build());

        verify(templateProcessingService).renderSubject(eq("Hello"), any());
    }

    @Test
    void send_doesNotThrow_whenNoRecipients() {
        ReflectionTestUtils.setField(emailService, "emailEnabled", true);
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);
        MimeMessage message = new JavaMailSenderImpl().createMimeMessage();
        when(mailSender.createMimeMessage()).thenReturn(message);
        lenient().when(emailSettingService.canNotify(any(), any())).thenReturn(false);
        when(emailTemplateService.resolveContent(any(), any(), any())).thenReturn(new EmailContent("s", "b", false));
        when(templateProcessingService.renderSubject(eq("s"), any())).thenReturn("s");
        when(templateProcessingService.renderTemplate(eq(Language.ENGLISH), eq("b"), any(), any(), eq(true))).thenReturn("b");

        Email email = baseEmail.content(new Object()).build();

        assertThatNoException().isThrownBy(() -> ReflectionTestUtils.invokeMethod(emailService, "send", email));
    }

    private static User user(String email) {
        User u = new User();
        u.setEmail(email);
        return u;
    }
}
