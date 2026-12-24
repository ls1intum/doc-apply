package de.tum.cit.aet.ai.web.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.ai.constants.AiUsageFeature;
import de.tum.cit.aet.ai.constants.ComplianceAction;
import de.tum.cit.aet.ai.constants.ComplianceCategory;
import de.tum.cit.aet.ai.domain.ComplianceIssue;
import de.tum.cit.aet.ai.dto.ComplianceIssueDTO;
import de.tum.cit.aet.ai.dto.ExtractedApplicationDataDTO;
import de.tum.cit.aet.ai.dto.JobAnalysisDTO;
import de.tum.cit.aet.ai.dto.MapComplianceIssuesRequestDTO;
import de.tum.cit.aet.ai.dto.TranslateComplianceDTO;
import de.tum.cit.aet.ai.service.AiFeatureToggleService;
import de.tum.cit.aet.ai.service.AiPriorityService;
import de.tum.cit.aet.ai.service.AiService;
import de.tum.cit.aet.ai.service.AiUsageEventService;
import de.tum.cit.aet.ai.web.AiResource;
import de.tum.cit.aet.application.service.ApplicationService;
import de.tum.cit.aet.core.constants.GenderCategory;
import de.tum.cit.aet.core.documents.service.DocumentService;
import de.tum.cit.aet.core.domain.BiasedIssue;
import de.tum.cit.aet.core.dto.AnalyzeJobDescriptionRequestDTO;
import de.tum.cit.aet.core.exception.AccessDeniedException;
import de.tum.cit.aet.core.service.CurrentUserService;
import de.tum.cit.aet.core.service.GenderBiasAnalysisService;
import de.tum.cit.aet.core.service.GenderBiasAnalyzer;
import de.tum.cit.aet.core.service.RequestRateLimiter;
import de.tum.cit.aet.job.constants.Campus;
import de.tum.cit.aet.job.constants.JobState;
import de.tum.cit.aet.job.constants.SubjectArea;
import de.tum.cit.aet.job.domain.Job;
import de.tum.cit.aet.job.dto.JobFormDTO;
import de.tum.cit.aet.job.repository.JobRepository;
import de.tum.cit.aet.job.service.JobService;
import de.tum.cit.aet.notification.dto.EmailTemplateTranslationDTO;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.MvcTestClient;
import de.tum.cit.aet.utility.security.JwtPostProcessors;
import de.tum.cit.aet.utility.testdata.JobTestData;
import de.tum.cit.aet.utility.testdata.ResearchGroupTestData;
import de.tum.cit.aet.utility.testdata.UserTestData;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.converter.StructuredOutputConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.util.MimeType;
import reactor.core.publisher.Flux;
import tools.jackson.core.type.TypeReference;

class AiResourceTest extends AbstractResourceTest {

    private static final UUID PROFESSOR_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000111");
    private static final UUID APPLICANT_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000222");
    private static final UUID SUPERVISING_PROFESSOR_ID = UUID.fromString("00000000-0000-0000-0000-000000000333");
    private static final UUID JOB_ID = UUID.fromString("00000000-0000-0000-0000-000000000444");

    @Autowired
    private MvcTestClient api;

    @Autowired
    private AiResource aiResource;

    @Autowired
    private AiFeatureToggleService aiFeatureToggleService;

    private AiService aiService;

    private final String TRANSLATE_STREAM_URL = "/api/ai/translateJobDescriptionStream";
    private final String ANALYZE_URL = "/api/ai/analyze-job-description";
    private final String MAP_COMPLIANCE_URL = "/api/ai/map-compliance-issues";

    private final String input = "Hello World";

    @BeforeEach
    void setUp() {
        aiService = Mockito.mock(AiService.class);
        ReflectionTestUtils.setField(aiResource, "aiService", aiService);
        aiFeatureToggleService.setEnabled(true);
        aiFeatureToggleService.resetCircuitBreaker();
    }

    @Nested
    class TranslateJobDescriptionStreamTests {

        @Test
        void shouldReturnStreamWhenProfessorTranslatesJobDescription() {
            String toLang = "de";
            TranslateComplianceDTO request = new TranslateComplianceDTO(input, JOB_ID);

            given(aiService.translateTextStream(anyString(), anyString(), any(UUID.class))).willReturn(Flux.just("Hallo", " Welt"));

            String url = TRANSLATE_STREAM_URL + "?toLang=" + toLang;
            api
                .with(JwtPostProcessors.jwtUser(PROFESSOR_USER_ID, "ROLE_PROFESSOR"))
                .putAndRead(url, request, Void.class, 200, MediaType.TEXT_EVENT_STREAM);
        }

        @Test
        void shouldReturnForbiddenWhenApplicantTranslatesJobDescription() {
            String url = TRANSLATE_STREAM_URL + "?toLang=de";
            TranslateComplianceDTO request = new TranslateComplianceDTO(input, JOB_ID);
            api
                .with(JwtPostProcessors.jwtUser(APPLICANT_USER_ID, "ROLE_APPLICANT"))
                .putAndRead(url, request, Void.class, 403, MediaType.TEXT_EVENT_STREAM);
        }
    }

    @ParameterizedTest
    @CsvSource({ "fr, 10", "de, 50001" })
    void shouldRejectTranslationWhenLanguageOrLengthIsNotAllowed(String toLang, int length) {
        api
            .with(JwtPostProcessors.jwtUser(PROFESSOR_USER_ID, "ROLE_PROFESSOR"))
            .putAndRead(
                TRANSLATE_STREAM_URL + "?toLang=" + toLang,
                new TranslateComplianceDTO("a".repeat(length), JOB_ID),
                Void.class,
                400,
                MediaType.APPLICATION_JSON,
                MediaType.TEXT_EVENT_STREAM
            );
    }

    @Nested
    class TranslateEmailTemplateTests {

        private static final String URL = "/api/ai/translate-email-template?toLang=de";
        private static final String MENTION =
            "<span class=\"mention\" data-index=\"0\" data-denotation-char=\"$\" data-id=\"APPLICANT_FIRST_NAME\" data-value=\"Applicant first name\">";

        private ChatClient chatClient;
        private AiUsageEventService usageEventService;

        @BeforeEach
        void setUpTranslationService() {
            ChatClient.Builder chatClientBuilder = mock(ChatClient.Builder.class);
            chatClient = mock(ChatClient.class, RETURNS_DEEP_STUBS);
            when(chatClientBuilder.build()).thenReturn(chatClient);
            usageEventService = mock(AiUsageEventService.class);
            AiService translationService = new AiService(
                chatClientBuilder,
                mock(JobService.class),
                mock(ApplicationService.class),
                mock(DocumentService.class),
                createCurrentUserService(true),
                mock(GenderBiasAnalysisService.class),
                mock(AiFeatureToggleService.class),
                usageEventService,
                mock(AiPriorityService.class),
                mock(RequestRateLimiter.class)
            );
            ReflectionTestUtils.setField(aiResource, "aiService", translationService);
        }

        private void givenModelAnswers(String subject, String body) {
            when(
                chatClient
                    .prompt()
                    .user(Mockito.<Consumer<ChatClient.PromptUserSpec>>any())
                    .call()
                    .responseEntity(EmailTemplateTranslationDTO.class)
            ).thenReturn(
                new ResponseEntity<ChatResponse, EmailTemplateTranslationDTO>(null, new EmailTemplateTranslationDTO(subject, body))
            );
        }

        @Test
        void shouldReturnTranslationWithVariablesWhenProfessorTranslatesEmailTemplate() {
            givenModelAnswers("Ihre Bewerbung", "<p>Hallo ${APPLICANT_FIRST_NAME!},</p>");
            EmailTemplateTranslationDTO request = new EmailTemplateTranslationDTO(
                "Your application",
                "<p>Hello " + MENTION + "</span>,</p>"
            );

            EmailTemplateTranslationDTO result = api
                .with(JwtPostProcessors.jwtUser(PROFESSOR_USER_ID, "ROLE_PROFESSOR"))
                .postAndRead(URL, request, EmailTemplateTranslationDTO.class, 200);

            assertThat(result.subject()).isEqualTo("Ihre Bewerbung");
            assertThat(result.body()).startsWith("<p>Hallo <span class=\"mention\"").contains("data-id=\"APPLICANT_FIRST_NAME\"");
            verify(usageEventService).record(eq(AiUsageFeature.EMAIL_TEMPLATE_TRANSLATION), eq(true), any(), any(), any());
        }

        @Test
        void shouldReturnInternalServerErrorWhenTranslationDropsVariable() {
            givenModelAnswers("Ihre Bewerbung", "<p>Hallo,</p>");
            EmailTemplateTranslationDTO request = new EmailTemplateTranslationDTO(
                "Your application",
                "<p>Hello " + MENTION + "</span>,</p>"
            );

            api.with(JwtPostProcessors.jwtUser(PROFESSOR_USER_ID, "ROLE_PROFESSOR")).postAndRead(URL, request, Void.class, 500);
        }
    }

    @Test
    void shouldScaleLargePagesDownWhenExtractingPdfData() throws IOException {
        // 1) Build a document with one page of about 70 by 70 inches
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage(new PDRectangle(5000, 5000)));
            document.save(content);
        }

        // 2) Record the pages that are handed to the model
        List<Resource> pages = new ArrayList<>();
        ChatClient chatClient = mock(ChatClient.class);
        ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class, RETURNS_DEEP_STUBS);
        ChatClient.PromptUserSpec userSpec = mock(ChatClient.PromptUserSpec.class, Mockito.RETURNS_SELF);
        when(userSpec.media(any(MimeType.class), any(Resource.class))).thenAnswer(call -> {
            pages.add(call.getArgument(1));
            return userSpec;
        });
        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.user(Mockito.<Consumer<ChatClient.PromptUserSpec>>any())).thenAnswer(call -> {
            Consumer<ChatClient.PromptUserSpec> consumer = call.getArgument(0);
            consumer.accept(userSpec);
            return requestSpec;
        });
        when(requestSpec.call().responseEntity(ExtractedApplicationDataDTO.class)).thenReturn(new ResponseEntity<>(null, null));
        ChatClient.Builder chatClientBuilder = mock(ChatClient.Builder.class);
        when(chatClientBuilder.build()).thenReturn(chatClient);
        AiService extractionService = new AiService(
            chatClientBuilder,
            mock(JobService.class),
            mock(ApplicationService.class),
            mock(DocumentService.class),
            createCurrentUserService(true),
            mock(GenderBiasAnalysisService.class),
            mock(AiFeatureToggleService.class),
            mock(AiUsageEventService.class),
            mock(AiPriorityService.class),
            mock(RequestRateLimiter.class)
        );

        // 3) Extract the data and check the size of the page the model received
        extractionService.extractAndPersistPdfData(
            null,
            null,
            List.of(new MockMultipartFile("files", "cv.pdf", "application/pdf", content.toByteArray())),
            true,
            false
        );

        BufferedImage page = ImageIO.read(pages.getFirst().getInputStream());
        assertThat(page.getWidth()).isEqualTo(2500);
        assertThat(page.getHeight()).isEqualTo(2500);
    }

    @Nested
    class MapComplianceIssuesTests {

        private ChatClient chatClient;
        private JobService jobService;
        private AiFeatureToggleService mappingFeatureToggleService;

        @BeforeEach
        void setUpMappingService() {
            ChatClient.Builder chatClientBuilder = mock(ChatClient.Builder.class);
            chatClient = mock(ChatClient.class, RETURNS_DEEP_STUBS);
            when(chatClientBuilder.build()).thenReturn(chatClient);
            jobService = mock(JobService.class);
            mappingFeatureToggleService = mock(AiFeatureToggleService.class);
            AiService mappingService = new AiService(
                chatClientBuilder,
                jobService,
                mock(ApplicationService.class),
                mock(DocumentService.class),
                createCurrentUserService(true),
                mock(GenderBiasAnalysisService.class),
                mappingFeatureToggleService,
                mock(AiUsageEventService.class),
                mock(AiPriorityService.class),
                mock(RequestRateLimiter.class)
            );
            ReflectionTestUtils.setField(aiResource, "aiService", mappingService);
        }

        @Test
        void shouldReturnMappedComplianceIssuesWhenProfessorMapsComplianceIssues() {
            List<ComplianceIssueDTO> sourceIssues = List.of(createComplianceIssue("young and dynamic", "en"));
            ComplianceIssue storedIssue = createStoredIssue("young and dynamic", "en");
            storedIssue.setArticle("§ 7 AGG");
            given(jobService.getComplianceIssuesInOtherLanguage(JOB_ID, "de")).willReturn(List.of(storedIssue));
            MapComplianceIssuesRequestDTO request = new MapComplianceIssuesRequestDTO(
                "de",
                JOB_ID,
                "young and dynamic",
                "jung und dynamisch",
                sourceIssues
            );

            when(
                chatClient
                    .prompt()
                    .user(Mockito.<Consumer<ChatClient.PromptUserSpec>>any())
                    .call()
                    .responseEntity(Mockito.<StructuredOutputConverter<List<String>>>any())
            ).thenReturn(new ResponseEntity<ChatResponse, List<String>>(null, List.of("jung und dynamisch", "")));

            List<ComplianceIssueDTO> response = api
                .with(JwtPostProcessors.jwtUser(PROFESSOR_USER_ID, "ROLE_PROFESSOR"))
                .postAndRead(MAP_COMPLIANCE_URL, request, new TypeReference<List<ComplianceIssueDTO>>() {}, 200);

            assertThat(response)
                .hasSize(1)
                .first()
                .satisfies(mapped -> {
                    assertThat(mapped.id()).isEqualTo(sourceIssues.getFirst().id());
                    assertThat(mapped.category()).isEqualTo(sourceIssues.getFirst().category());
                    assertThat(mapped.text()).isEqualTo("jung und dynamisch");
                    assertThat(mapped.article()).isEqualTo("§ 7 AGG");
                    assertThat(mapped.explanation()).isEqualTo(sourceIssues.getFirst().explanation());
                    assertThat(mapped.action()).isEqualTo(sourceIssues.getFirst().action());
                    assertThat(mapped.language()).isEqualTo("de");
                });
            verify(jobService).updateComplianceIssues(
                eq(JOB_ID),
                argThat(issues -> issues.size() == 1 && "jung und dynamisch".equals(issues.getFirst().getText())),
                eq("de")
            );
            verify(mappingFeatureToggleService).recordSuccess();
        }

        @Test
        void shouldClearTargetIssuesWithoutCallingTheLlmWhenSourceIssuesAreEmpty() {
            MapComplianceIssuesRequestDTO request = new MapComplianceIssuesRequestDTO(
                "de",
                JOB_ID,
                "source text",
                "translated text",
                List.of()
            );

            List<ComplianceIssueDTO> response = api
                .with(JwtPostProcessors.jwtUser(PROFESSOR_USER_ID, "ROLE_PROFESSOR"))
                .postAndRead(MAP_COMPLIANCE_URL, request, new TypeReference<List<ComplianceIssueDTO>>() {}, 200);

            assertThat(response).isEmpty();
            verify(jobService).updateComplianceIssues(JOB_ID, List.of(), "de");
            verify(chatClient, never()).prompt();
        }

        @Test
        void shouldReturnServerErrorAndRecordFailureWhenTheLlmCallFails() {
            MapComplianceIssuesRequestDTO request = new MapComplianceIssuesRequestDTO(
                "de",
                JOB_ID,
                "source text",
                "translated text",
                List.of(createComplianceIssue("source text", "en"))
            );
            when(
                chatClient
                    .prompt()
                    .user(Mockito.<Consumer<ChatClient.PromptUserSpec>>any())
                    .call()
                    .responseEntity(Mockito.<StructuredOutputConverter<List<String>>>any())
            ).thenThrow(new RuntimeException("LLM error"));

            api
                .with(JwtPostProcessors.jwtUser(PROFESSOR_USER_ID, "ROLE_PROFESSOR"))
                .postAndRead(MAP_COMPLIANCE_URL, request, Void.class, 500);

            verify(mappingFeatureToggleService).recordFailure(any(RuntimeException.class));
        }

        @Test
        void shouldMapButNotStoreIssueWhenItIsNotStoredForTheSourceLanguage() {
            MapComplianceIssuesRequestDTO request = new MapComplianceIssuesRequestDTO(
                "de",
                JOB_ID,
                "young",
                "jung",
                List.of(createComplianceIssue("young", "en"))
            );
            when(
                chatClient
                    .prompt()
                    .user(Mockito.<Consumer<ChatClient.PromptUserSpec>>any())
                    .call()
                    .responseEntity(Mockito.<StructuredOutputConverter<List<String>>>any())
            ).thenReturn(new ResponseEntity<ChatResponse, List<String>>(null, List.of("jung", "")));

            List<ComplianceIssueDTO> response = api
                .with(JwtPostProcessors.jwtUser(PROFESSOR_USER_ID, "ROLE_PROFESSOR"))
                .postAndRead(MAP_COMPLIANCE_URL, request, new TypeReference<List<ComplianceIssueDTO>>() {}, 200);

            assertThat(response).hasSize(1);
            verify(jobService).updateComplianceIssues(JOB_ID, List.of(), "de");
        }

        @Test
        void shouldReturnServerErrorWhenTheLlmReturnsTheWrongNumberOfSnippets() {
            MapComplianceIssuesRequestDTO request = new MapComplianceIssuesRequestDTO(
                "de",
                JOB_ID,
                "source text",
                "translated text",
                List.of(createComplianceIssue("snippet one", "en"), createComplianceIssue("snippet two", "en"))
            );
            when(
                chatClient
                    .prompt()
                    .user(Mockito.<Consumer<ChatClient.PromptUserSpec>>any())
                    .call()
                    .responseEntity(Mockito.<StructuredOutputConverter<List<String>>>any())
            ).thenReturn(new ResponseEntity<ChatResponse, List<String>>(null, List.of("Nur ein Text")));

            api
                .with(JwtPostProcessors.jwtUser(PROFESSOR_USER_ID, "ROLE_PROFESSOR"))
                .postAndRead(MAP_COMPLIANCE_URL, request, Void.class, 500);

            verify(jobService, never()).updateComplianceIssues(any(UUID.class), any(), anyString());
        }

        @Test
        void shouldDropMappedSnippetsThatAreNotVerbatimInTheTranslatedText() {
            MapComplianceIssuesRequestDTO request = new MapComplianceIssuesRequestDTO(
                "de",
                JOB_ID,
                "source text",
                "Der tatsächliche übersetzte Text.",
                List.of(createComplianceIssue("source text", "en"))
            );
            when(
                chatClient
                    .prompt()
                    .user(Mockito.<Consumer<ChatClient.PromptUserSpec>>any())
                    .call()
                    .responseEntity(Mockito.<StructuredOutputConverter<List<String>>>any())
            ).thenReturn(new ResponseEntity<ChatResponse, List<String>>(null, List.of("Erfundener Text", "")));

            List<ComplianceIssueDTO> response = api
                .with(JwtPostProcessors.jwtUser(PROFESSOR_USER_ID, "ROLE_PROFESSOR"))
                .postAndRead(MAP_COMPLIANCE_URL, request, new TypeReference<List<ComplianceIssueDTO>>() {}, 200);

            assertThat(response).isEmpty();
            verify(jobService).updateComplianceIssues(JOB_ID, List.of(), "de");
        }
    }

    @Nested
    class AnalyzeJobDescriptionTests {

        @Test
        void shouldReturnConflictWhenAnalysisIsCancelled() {
            given(aiService.analyzeCurrentJobDescription(any(AnalyzeJobDescriptionRequestDTO.class), anyString(), anyString())).willThrow(
                new CancellationException("superseded")
            );

            api
                .with(JwtPostProcessors.jwtUser(PROFESSOR_USER_ID, "ROLE_PROFESSOR"))
                .postAndRead(ANALYZE_URL + "?lang=en", createValidJobForm(), Void.class, 409);
        }

        @Test
        void shouldReturnForbiddenWhenUserHasSwitchedAiOff() {
            ReflectionTestUtils.setField(aiResource, "aiService", createRuleBasedAiService(Mockito.mock(JobService.class), false));

            api
                .with(JwtPostProcessors.jwtUser(PROFESSOR_USER_ID, "ROLE_PROFESSOR"))
                .postAndRead(
                    MAP_COMPLIANCE_URL,
                    new MapComplianceIssuesRequestDTO("de", JOB_ID, "text", "Text", List.of()),
                    Void.class,
                    403
                );
            assertThatThrownBy(() ->
                createRuleBasedAiService(Mockito.mock(JobService.class), false).extractAndPersistPdfData(null, null, List.of(), true, false)
            ).isInstanceOf(AccessDeniedException.class);

            api
                .with(JwtPostProcessors.jwtUser(PROFESSOR_USER_ID, "ROLE_PROFESSOR"))
                .postAndRead(ANALYZE_URL + "?lang=en", createValidJobForm(), Void.class, 403);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.tum.cit.aet.ai.web.rest.AiResourceTest#genderBiasAnalysisCases")
        void shouldAnalyzeGenderBiasThroughResourceWhenAiIsUnavailable(
            String label,
            String language,
            String description,
            int expectedGenderScore,
            List<ExpectedBiasedIssue> expectedIssues
        ) {
            assertGenderBiasAnalysisThroughResource(language, description, expectedGenderScore, expectedIssues);
        }

        @Test
        void shouldClearPersistedAnalysisWhenDescriptionIsBlank() {
            JobService jobService = Mockito.mock(JobService.class);
            given(jobService.updateAiAnalysis(JOB_ID, "", null, List.of(), Set.of(), "en")).willReturn(
                new JobAnalysisDTO(null, List.of(), List.of())
            );
            ReflectionTestUtils.setField(aiResource, "aiService", createRuleBasedAiService(jobService));

            api
                .with(JwtPostProcessors.jwtUser(PROFESSOR_USER_ID, "ROLE_PROFESSOR"))
                .postAndRead(ANALYZE_URL + "?lang=en", createJobForm("", "en"), JobAnalysisDTO.class, 200);

            verify(jobService).updateAiAnalysis(JOB_ID, "", null, List.of(), Set.of(), "en");
        }

        @Test
        void shouldKeepScoreFromOtherLanguageWhenCurrentDescriptionIsBlank() {
            JobService jobService = Mockito.mock(JobService.class);
            given(jobService.updateAiAnalysis(JOB_ID, "", 100, List.of(), Set.of(), "en")).willReturn(
                new JobAnalysisDTO(100, List.of(), List.of())
            );
            ReflectionTestUtils.setField(aiResource, "aiService", createRuleBasedAiService(jobService));

            api
                .with(JwtPostProcessors.jwtUser(PROFESSOR_USER_ID, "ROLE_PROFESSOR"))
                .postAndRead(ANALYZE_URL + "?lang=en", createBilingualJobForm("", "kooperative"), JobAnalysisDTO.class, 200);

            verify(jobService).updateAiAnalysis(JOB_ID, "", 100, List.of(), Set.of(), "en");
        }
    }

    @Nested
    class StaleAnalysisTests {

        private static final String STORED_DESCRIPTION = "<p>We need a supportive colleague.</p>";

        @Autowired
        private DatabaseCleaner databaseCleaner;

        @Autowired
        private JobRepository jobRepository;

        @Autowired
        private UserRepository userRepository;

        @Autowired
        private ResearchGroupRepository researchGroupRepository;

        @Autowired
        private JobService jobService;

        private User professor;
        private Job job;

        @BeforeEach
        void setUpJob() {
            databaseCleaner.clean();
            ResearchGroup researchGroup = ResearchGroupTestData.saved(researchGroupRepository);
            professor = UserTestData.savedProfessor(userRepository, researchGroup);
            job = JobTestData.saved(jobRepository, professor, researchGroup, "Research Assistant", JobState.DRAFT, LocalDate.now());
            job.setJobDescriptionEN(STORED_DESCRIPTION);
            job.setAiScore(42);
            job = jobRepository.saveAndFlush(job);
            ReflectionTestUtils.setField(aiResource, "aiService", createRuleBasedAiService(jobService));
        }

        @Test
        void shouldReturnForbiddenWithoutAskingTheModelWhenJobBelongsToAnotherGroup() {
            User outsider = UserTestData.savedProfessor(userRepository, ResearchGroupTestData.saved(researchGroupRepository));
            MapComplianceIssuesRequestDTO mapping = new MapComplianceIssuesRequestDTO(
                "de",
                job.getJobId(),
                "text",
                "Text",
                List.of(createComplianceIssue("text", "en"))
            );

            api
                .with(JwtPostProcessors.jwtUser(outsider.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead(MAP_COMPLIANCE_URL, mapping, Void.class, 403);
            api
                .with(JwtPostProcessors.jwtUser(outsider.getUserId(), "ROLE_PROFESSOR"))
                .putAndRead(
                    TRANSLATE_STREAM_URL + "?toLang=de",
                    new TranslateComplianceDTO(input, job.getJobId()),
                    Void.class,
                    403,
                    MediaType.APPLICATION_JSON,
                    MediaType.TEXT_EVENT_STREAM
                );
        }

        @Test
        void shouldRefuseTheAnalysisWhenTheDescriptionChangedWhileItWasAnalyzed() {
            AnalyzeJobDescriptionRequestDTO request = new AnalyzeJobDescriptionRequestDTO(
                job.getJobId(),
                job.getTitle(),
                "<p>We need a dominant and competitive leader.</p>",
                null
            );

            api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead(ANALYZE_URL + "?lang=en", request, Void.class, 409);

            assertThat(jobRepository.findById(job.getJobId()).orElseThrow().getAiScore()).isEqualTo(42);
        }

        @Test
        void shouldStoreTheAnalysisWhenItMatchesTheCurrentDescription() {
            AnalyzeJobDescriptionRequestDTO request = new AnalyzeJobDescriptionRequestDTO(
                job.getJobId(),
                job.getTitle(),
                STORED_DESCRIPTION,
                null
            );

            JobAnalysisDTO response = api
                .with(JwtPostProcessors.jwtUser(professor.getUserId(), "ROLE_PROFESSOR"))
                .postAndRead(ANALYZE_URL + "?lang=en", request, JobAnalysisDTO.class, 200);

            assertThat(response.aiScore()).isNotEqualTo(42);
            assertThat(jobRepository.findById(job.getJobId()).orElseThrow().getAiScore()).isEqualTo(response.aiScore());
        }
    }

    private void assertGenderBiasAnalysisThroughResource(
        String language,
        String description,
        int expectedGenderScore,
        List<ExpectedBiasedIssue> expectedIssues
    ) {
        JobService jobService = Mockito.mock(JobService.class);
        given(
            jobService.updateAiAnalysis(
                Mockito.eq(JOB_ID),
                Mockito.anyString(),
                Mockito.anyInt(),
                Mockito.anyList(),
                Mockito.anySet(),
                Mockito.eq(language)
            )
        ).willReturn(new JobAnalysisDTO(expectedGenderScore, List.of(), List.of()));
        ReflectionTestUtils.setField(aiResource, "aiService", createRuleBasedAiService(jobService));

        JobAnalysisDTO response = api
            .with(JwtPostProcessors.jwtUser(PROFESSOR_USER_ID, "ROLE_PROFESSOR"))
            .postAndRead(ANALYZE_URL + "?lang=" + language, createJobForm(description, language), JobAnalysisDTO.class, 200);

        assertThat(response.complianceIssues()).isNullOrEmpty();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ComplianceIssue>> complianceIssuesCaptor = ArgumentCaptor.forClass(List.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Set<BiasedIssue>> biasedIssuesCaptor = ArgumentCaptor.forClass(Set.class);

        Mockito.verify(jobService).updateAiAnalysis(
            Mockito.eq(JOB_ID),
            Mockito.anyString(),
            Mockito.eq(expectedGenderScore),
            complianceIssuesCaptor.capture(),
            biasedIssuesCaptor.capture(),
            Mockito.eq(language)
        );

        Set<BiasedIssue> biasedIssues = biasedIssuesCaptor.getValue();
        assertThat(complianceIssuesCaptor.getValue()).isEmpty();
        assertThat(biasedIssues).allSatisfy(issue -> assertThat(issue.getLanguage()).isEqualTo(language));
        assertThat(biasedIssues)
            .extracting(BiasedIssue::getWord, BiasedIssue::getType)
            .containsExactlyInAnyOrderElementsOf(
                expectedIssues
                    .stream()
                    .map(issue -> tuple(issue.word(), issue.type()))
                    .toList()
            );
    }

    private AiService createRuleBasedAiService(JobService jobService) {
        return createRuleBasedAiService(jobService, true);
    }

    private AiService createRuleBasedAiService(JobService jobService, boolean aiConsent) {
        ChatClient.Builder chatClientBuilder = Mockito.mock(ChatClient.Builder.class);
        given(chatClientBuilder.build()).willReturn(Mockito.mock(ChatClient.class));

        AiFeatureToggleService disabledAiFeatureToggleService = Mockito.mock(AiFeatureToggleService.class);
        given(disabledAiFeatureToggleService.isAiAvailable()).willReturn(false);

        return new AiService(
            chatClientBuilder,
            jobService,
            Mockito.mock(ApplicationService.class),
            Mockito.mock(DocumentService.class),
            createCurrentUserService(aiConsent),
            new GenderBiasAnalysisService(new GenderBiasAnalyzer()),
            disabledAiFeatureToggleService,
            Mockito.mock(AiUsageEventService.class),
            Mockito.mock(AiPriorityService.class),
            mock(RequestRateLimiter.class)
        );
    }

    private ComplianceIssueDTO createComplianceIssue(String text, String language) {
        return ComplianceIssueDTO.from(createStoredIssue(text, language));
    }

    private CurrentUserService createCurrentUserService(boolean aiConsent) {
        CurrentUserService currentUserService = Mockito.mock(CurrentUserService.class);
        User user = Mockito.mock(User.class);
        given(user.isAiFeaturesEnabled()).willReturn(aiConsent);
        given(currentUserService.getUser()).willReturn(user);
        return currentUserService;
    }

    private ComplianceIssue createStoredIssue(String text, String language) {
        return new ComplianceIssue(
            "1",
            ComplianceCategory.CRITICAL_AGG,
            text,
            "§ 1 AGG",
            "Discriminatory sentence",
            ComplianceAction.REPLACE,
            null,
            language
        );
    }

    private JobFormDTO createValidJobForm() {
        return new JobFormDTO(
            JOB_ID,
            "Research Assistant",
            "AI",
            SubjectArea.COMPUTER_SCIENCE,
            SUPERVISING_PROFESSOR_ID,
            Campus.MUNICH,
            null,
            null,
            null,
            null,
            null,
            null,
            0,
            null,
            "I don't allow disabled applicants",
            "Ich erlaube keine Bewerber mit Behinderung",
            JobState.DRAFT,
            null,
            true,
            false,
            null,
            null,
            null
        );
    }

    private JobFormDTO createJobForm(String description, String language) {
        return createBilingualJobForm("en".equals(language) ? description : null, "de".equals(language) ? description : null);
    }

    private JobFormDTO createBilingualJobForm(String englishDescription, String germanDescription) {
        return new JobFormDTO(
            JOB_ID,
            "Research Assistant",
            "AI",
            SubjectArea.COMPUTER_SCIENCE,
            SUPERVISING_PROFESSOR_ID,
            Campus.MUNICH,
            null,
            null,
            null,
            null,
            null,
            null,
            0,
            null,
            englishDescription,
            germanDescription,
            JobState.DRAFT,
            null,
            true,
            false,
            null,
            null,
            null
        );
    }

    private record ExpectedBiasedIssue(String word, GenderCategory type) {}

    static Stream<Arguments> genderBiasAnalysisCases() {
        return Stream.of(
            Arguments.of(
                "English gender bias analysis",
                "en",
                "<p>We need a <strong>leader</strong>, another leader, and a supportive person.</p>",
                41,
                List.of(
                    new ExpectedBiasedIssue("leader", GenderCategory.NON_INCLUSIVE),
                    new ExpectedBiasedIssue("supportive", GenderCategory.INCLUSIVE)
                )
            ),
            Arguments.of(
                "German gender bias analysis",
                "de",
                "<p>Wir suchen eine durchsetzungsfähige und kooperative Person.</p>",
                71,
                List.of(
                    new ExpectedBiasedIssue("durchsetzungsfähige", GenderCategory.NON_INCLUSIVE),
                    new ExpectedBiasedIssue("kooperative", GenderCategory.INCLUSIVE)
                )
            )
        );
    }
}
