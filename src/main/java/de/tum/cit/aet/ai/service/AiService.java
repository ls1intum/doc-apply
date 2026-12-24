package de.tum.cit.aet.ai.service;

import de.tum.cit.aet.ai.constants.AiUsageFeature;
import de.tum.cit.aet.ai.domain.ComplianceIssue;
import de.tum.cit.aet.ai.dto.ComplianceIssueDTO;
import de.tum.cit.aet.ai.dto.ExtractedApplicationDataDTO;
import de.tum.cit.aet.ai.dto.ExtractedCertificateDataDTO;
import de.tum.cit.aet.ai.dto.JobAnalysisDTO;
import de.tum.cit.aet.ai.dto.MapComplianceIssuesRequestDTO;
import de.tum.cit.aet.ai.util.SnippetMatcher;
import de.tum.cit.aet.ai.util.TolerantStringListOutputConverter;
import de.tum.cit.aet.application.service.ApplicationService;
import de.tum.cit.aet.core.constants.GenderBiasWordLists;
import de.tum.cit.aet.core.constants.GenderCategory;
import de.tum.cit.aet.core.constants.RateLimit;
import de.tum.cit.aet.core.documents.service.DocumentService;
import de.tum.cit.aet.core.domain.BiasedIssue;
import de.tum.cit.aet.core.dto.AnalyzeJobDescriptionRequestDTO;
import de.tum.cit.aet.core.exception.AccessDeniedException;
import de.tum.cit.aet.core.exception.BadRequestException;
import de.tum.cit.aet.core.exception.InternalServerException;
import de.tum.cit.aet.core.exception.InvalidParameterException;
import de.tum.cit.aet.core.exception.PDFExtractionException;
import de.tum.cit.aet.core.exception.TooManyRequestsException;
import de.tum.cit.aet.core.service.CurrentUserService;
import de.tum.cit.aet.core.service.GenderBiasAnalysisService;
import de.tum.cit.aet.core.service.GenderBiasAnalysisService.JobGenderBiasAnalysis;
import de.tum.cit.aet.core.service.RequestRateLimiter;
import de.tum.cit.aet.core.util.CountryCodeNormalizer;
import de.tum.cit.aet.core.util.DateNormalizer;
import de.tum.cit.aet.core.util.HtmlSanitizer;
import de.tum.cit.aet.core.util.TemplateUtil;
import de.tum.cit.aet.job.dto.JobFormDTO;
import de.tum.cit.aet.job.service.JobService;
import de.tum.cit.aet.notification.dto.EmailTemplateTranslationDTO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.jsoup.Jsoup;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@Service
@Slf4j
public class AiService {

    /** Maximum number of documents sent to the AI extraction. */
    private static final int MAX_DOCS = 5;

    /** Maximum number of pages per document sent to the AI extraction. */
    private static final int MAX_PAGES_PER_DOC = 5;

    private static final float RENDER_SCALE = 150 / 72f;

    /** Longest edge in pixels of a rendered page, about A3 at 150 DPI. Larger pages are scaled down to it. */
    private static final float MAX_PAGE_EDGE = 2500;

    /** Upper bound for a single blocking extraction call to the AI provider. */
    private static final Duration EXTRACTION_AI_CALL_TIMEOUT = Duration.ofSeconds(60);
    private static final Pattern FREEMARKER_PLACEHOLDER = Pattern.compile("\\$\\{\\w+!?}");

    @Value("classpath:prompts/JobDescriptionGeneration.st")
    private Resource jobGenerationResource;

    @Value("classpath:prompts/TranslateText.st")
    private Resource translationResource;

    @Value("classpath:prompts/ExtractCvData.st")
    private Resource cVExtractionResource;

    @Value("classpath:prompts/ExtractCertificateData.st")
    private Resource certificateExtractionResource;

    @Value("classpath:prompts/AnalyzeComplianceText.st")
    private Resource complianceResource;

    @Value("classpath:prompts/AnalyzeGenderBias.st")
    private Resource genderBiasResource;

    @Value("classpath:prompts/SnippetMapping.st")
    private Resource snippetMappingResource;

    @Value("classpath:prompts/TranslateEmailTemplate.st")
    private Resource emailTemplateTranslationResource;

    private final ChatClient chatClient;

    private final BeanOutputConverter<List<ComplianceIssue>> complianceOutputConverter = new BeanOutputConverter<>(
        new ParameterizedTypeReference<>() {}
    );

    private final TolerantStringListOutputConverter snippetOutputConverter = new TolerantStringListOutputConverter();
    private final BeanOutputConverter<List<BiasedIssue>> genderBiasOutputConverter = new BeanOutputConverter<>(
        new ParameterizedTypeReference<>() {}
    );

    private final JobService jobService;

    private final ApplicationService applicationService;

    private final DocumentService documentService;

    private final CurrentUserService currentUserService;

    private final GenderBiasAnalysisService genderBiasAnalysisService;

    private final AiFeatureToggleService aiFeatureToggleService;

    private final AiUsageEventService aiUsageEventService;

    private final AiPriorityService aiPriorityService;

    private final RequestRateLimiter rateLimiter;

    public AiService(
        ChatClient.Builder chatClientBuilder,
        JobService jobService,
        ApplicationService applicationService,
        DocumentService documentService,
        CurrentUserService currentUserService,
        GenderBiasAnalysisService genderBiasAnalysisService,
        AiFeatureToggleService aiFeatureToggleService,
        AiUsageEventService aiUsageEventService,
        AiPriorityService aiPriorityService,
        RequestRateLimiter rateLimiter
    ) {
        this.chatClient = chatClientBuilder.build();
        this.jobService = jobService;
        this.applicationService = applicationService;
        this.documentService = documentService;
        this.currentUserService = currentUserService;
        this.genderBiasAnalysisService = genderBiasAnalysisService;
        this.aiFeatureToggleService = aiFeatureToggleService;
        this.aiUsageEventService = aiUsageEventService;
        this.aiPriorityService = aiPriorityService;
        this.rateLimiter = rateLimiter;
    }

    /**
     * Token usage captured from a chat response, used for cost analytics. Fields may be {@code null}
     * when the provider does not report usage (e.g. some streaming models).
     */
    private record AiUsageMetrics(Integer inputTokens, Integer outputTokens) {
        private static final AiUsageMetrics EMPTY = new AiUsageMetrics(null, null);

        /**
         * Extracts token usage from a chat response.
         *
         * @param response the chat response, possibly {@code null}
         * @return the captured metrics, or {@link #EMPTY} when no usage is available
         */
        static AiUsageMetrics from(ChatResponse response) {
            Usage usage = response != null ? response.getMetadata().getUsage() : null;
            if (usage == null) {
                return EMPTY;
            }
            return new AiUsageMetrics(usage.getPromptTokens(), usage.getCompletionTokens());
        }
    }

    /**
     * Records a usage event for the analytics dashboard without ever disrupting the AI feature
     * itself: any persistence failure is swallowed and logged.
     *
     * @param feature the AI feature that was triggered
     * @param success whether the underlying AI call completed successfully
     * @param userId  the triggering user, or {@code null} if it could not be resolved
     * @param metrics token usage captured from the AI response
     */
    private void recordAiUsageSafely(AiUsageFeature feature, boolean success, UUID userId, AiUsageMetrics metrics) {
        try {
            aiUsageEventService.record(feature, success, userId, metrics.inputTokens(), metrics.outputTokens());
        } catch (Exception e) {
            log.warn("Failed to record AI usage event for feature {}", feature, e);
        }
    }

    /**
     * Wires token-usage capture and analytics recording onto a streaming chat response, exposing only
     * the generated text chunks to the caller. Usage typically arrives in the final streamed chunk, so
     * the last response carrying token counts is retained and recorded on completion (or on error).
     *
     * @param responses the streamed chat responses
     * @param feature   the AI feature being recorded
     * @param userId    the triggering user, captured on the request thread; may be {@code null}
     * @return a Flux of generated text chunks
     */
    private Flux<String> recordAndStream(Flux<ChatResponse> responses, AiUsageFeature feature, UUID userId) {
        AtomicReference<ChatResponse> usageResponse = new AtomicReference<>();
        return responses
            .doOnNext(response -> {
                Usage usage = response.getMetadata().getUsage();
                if (usage.getTotalTokens() > 0) {
                    usageResponse.set(response);
                }
            })
            .mapNotNull(response -> response.getResult() != null ? response.getResult().getOutput().getText() : null)
            .doOnComplete(() -> {
                aiFeatureToggleService.recordSuccess();
                recordAiUsageSafely(feature, true, userId, AiUsageMetrics.from(usageResponse.get()));
            })
            .doOnError(error -> {
                if (error instanceof CancellationException) {
                    return;
                }
                aiFeatureToggleService.recordFailure(error);
                recordAiUsageSafely(feature, false, userId, AiUsageMetrics.from(usageResponse.get()));
            });
    }

    /**
     * Checks that the current user has AI features switched on, counts their request and checks that they may edit the
     * job it is made for. Runs before the model is called and before running AI work of the job is cancelled.
     *
     * @param jobId the job the request belongs to, or null when there is none yet
     * @throws TooManyRequestsException if the user has used up their requests
     * @throws AccessDeniedException    if the user has switched AI features off or has no access to the job
     */
    private void assertMayUseAiFor(UUID jobId) {
        assertAiConsent();
        rateLimiter.acquire(RateLimit.AI_REQUEST_PER_USER, currentUserService.getUserId());
        if (jobId != null) {
            jobService.assertCanManageJob(jobId);
        }
    }

    private void assertAiConsent() {
        if (!currentUserService.getUser().isAiFeaturesEnabled()) {
            throw new AccessDeniedException("AI features are switched off for this user");
        }
    }

    /**
     * Generates a job application draft using streaming for faster perceived response time.
     * Returns a Flux that emits content chunks as they are generated.
     * After streaming completes, automatically translates the content to the other language.
     * The triggering user is resolved on the request thread, because the stream hooks run on reactor
     * threads where the request-scoped security context is no longer available.
     *
     * @param jobFormDTO          the job form data containing description, requirements, and tasks
     * @param descriptionLanguage the language for the generated job description ("de" or "en")
     * @return Flux of content chunks as they are generated
     */
    public Flux<String> generateJobApplicationDraftStream(JobFormDTO jobFormDTO, String descriptionLanguage) {
        assertMayUseAiFor(jobFormDTO.jobId());
        UUID triggeredBy = currentUserService.getUserIdIfAvailable().orElse(null);

        String input = "de".equals(descriptionLanguage) ? jobFormDTO.jobDescriptionDE() : jobFormDTO.jobDescriptionEN();

        Set<String> inclusive = GenderBiasWordLists.getWords(descriptionLanguage, GenderCategory.INCLUSIVE);
        Set<String> nonInclusive = GenderBiasWordLists.getWords(descriptionLanguage, GenderCategory.NON_INCLUSIVE);
        final String locationText = jobFormDTO.location() != null ? jobFormDTO.location().correctLanguageValue(descriptionLanguage) : "";

        Flux<ChatResponse> responses = chatClient
            .prompt()
            .user(u ->
                u
                    .text(jobGenerationResource)
                    .param("descriptionLanguage", descriptionLanguage)
                    .param("jobDescription", input)
                    .param("title", jobFormDTO.title() != null ? jobFormDTO.title() : "")
                    .param("researchArea", jobFormDTO.researchArea() != null ? jobFormDTO.researchArea() : "")
                    .param(
                        "subjectArea",
                        jobFormDTO.subjectArea() != null ? jobFormDTO.subjectArea().correctLanguageValue(descriptionLanguage) : ""
                    )
                    .param("location", locationText)
                    .param("inclusiveWords", String.join(", ", inclusive))
                    .param("nonInclusiveWords", String.join(", ", nonInclusive))
            )
            .stream()
            .chatResponse();

        return aiPriorityService.foreground(
            jobFormDTO.jobId(),
            recordAndStream(responses, AiUsageFeature.JOB_DESCRIPTION_GENERATION, triggeredBy)
        );
    }

    /**
     * Streams the translation of a job description text using SSE.
     * Returns a Flux that emits content chunks as they are generated.
     * The triggering user is resolved on the request thread, because the stream hooks run on reactor threads.
     *
     * @param text   the text to translate
     * @param toLang the target language ("de" or "en")
     * @param jobId  the job owning the AI workflow
     * @return Flux of content chunks as they are generated
     */
    public Flux<String> translateTextStream(String text, String toLang, UUID jobId) {
        assertMayUseAiFor(jobId);
        UUID triggeredBy = currentUserService.getUserIdIfAvailable().orElse(null);

        Set<String> inclusive = GenderBiasWordLists.getWords(toLang, GenderCategory.INCLUSIVE);
        Set<String> nonInclusive = GenderBiasWordLists.getWords(toLang, GenderCategory.NON_INCLUSIVE);

        Flux<ChatResponse> responses = chatClient
            .prompt()
            .user(u ->
                u
                    .text(translationResource)
                    .param("text", text)
                    .param("targetLanguage", toLang)
                    .param("inclusiveWords", String.join(", ", inclusive))
                    .param("nonInclusiveWords", String.join(", ", nonInclusive))
            )
            .stream()
            .chatResponse();

        return aiPriorityService.background(jobId, recordAndStream(responses, AiUsageFeature.TRANSLATION, triggeredBy));
    }

    /**
     * Translates the subject and body of an email template into the other language. The variables in the body travel to
     * the model as FreeMarker placeholders, and an answer that loses, adds or changes one is rejected, because the email
     * would then miss or break a value.
     * 1) Check that the user may use the AI
     * 2) Validate the target language and that there is text to translate
     * 3) Ask the model for the translation and record the usage
     * 4) Check the placeholders and turn the body back into editor HTML
     *
     * @param source the subject and the editor HTML of the body in the source language
     * @param toLang the target language ("de" or "en")
     * @return the translated subject and editor HTML of the body
     * @throws InvalidParameterException if the target language is unknown or there is nothing to translate
     * @throws InternalServerException   if the model fails or changes the placeholders
     */
    public EmailTemplateTranslationDTO translateEmailTemplate(EmailTemplateTranslationDTO source, String toLang) {
        // 1) Check that the user may use the AI
        assertMayUseAiFor(null);

        // 2) Validate the target language and that there is text to translate
        if (!"de".equals(toLang) && !"en".equals(toLang)) {
            throw new InvalidParameterException("Unsupported target language: " + toLang);
        }
        String subject = source.subject() == null ? "" : source.subject().trim();
        String body = TemplateUtil.convertQuillMentionsToFreemarker(HtmlSanitizer.sanitizeQuillMentions(source.body()));
        if (subject.isEmpty() && Jsoup.parse(body).text().isBlank()) {
            throw new InvalidParameterException("The email template has no text to translate");
        }

        // 3) Ask the model for the translation and record the usage
        UUID triggeredBy = currentUserService.getUserIdIfAvailable().orElse(null);
        EmailTemplateTranslationDTO translated;
        try {
            ResponseEntity<ChatResponse, EmailTemplateTranslationDTO> response = chatClient
                .prompt()
                .user(u ->
                    u
                        .text(emailTemplateTranslationResource)
                        .param("targetLanguage", "de".equals(toLang) ? "German" : "English")
                        .param("subject", subject)
                        .param("body", body)
                )
                .call()
                .responseEntity(EmailTemplateTranslationDTO.class);
            translated = response.entity();
            aiFeatureToggleService.recordSuccess();
            recordAiUsageSafely(AiUsageFeature.EMAIL_TEMPLATE_TRANSLATION, true, triggeredBy, AiUsageMetrics.from(response.response()));
        } catch (Exception e) {
            aiFeatureToggleService.recordFailure(e);
            recordAiUsageSafely(AiUsageFeature.EMAIL_TEMPLATE_TRANSLATION, false, triggeredBy, AiUsageMetrics.EMPTY);
            throw new InternalServerException("The email template translation failed", e);
        }

        // 4) Check the placeholders and turn the body back into editor HTML
        String translatedBody = HtmlSanitizer.sanitizeQuillMentions(translated == null ? "" : translated.body());
        if (!placeholdersOf(body).equals(placeholdersOf(translatedBody))) {
            throw new InternalServerException("The email template translation changed the template variables");
        }
        String translatedSubject = translated == null || translated.subject() == null ? "" : translated.subject().trim();
        return new EmailTemplateTranslationDTO(translatedSubject, TemplateUtil.convertFreemarkerToQuillMentions(translatedBody));
    }

    /**
     * Lists the FreeMarker placeholders of a template body in order, so two bodies can be compared for the same variables.
     *
     * @param html the body with FreeMarker placeholders
     * @return the sorted placeholders, one entry per occurrence
     */
    private static List<String> placeholdersOf(String html) {
        List<String> placeholders = new ArrayList<>();
        Matcher matcher = FREEMARKER_PLACEHOLDER.matcher(html);
        while (matcher.find()) {
            placeholders.add(matcher.group());
        }
        placeholders.sort(null);
        return placeholders;
    }

    /**
     * Extracts applicant data from the provided PDF files by converting them to images
     * first, since the Azure OpenAI endpoint only accepts image inputs.
     * 1) Load the PDFs and render each page as a PNG image
     * 2) Send the images to the LLM with the extraction prompt
     *
     * @param pdfFiles the PDF file resources to be analyzed
     * @return the extracted data as a structured DTO
     */
    private ExtractedApplicationDataDTO extractPdfData(List<Resource> pdfFiles, boolean isCv) {
        UUID triggeredBy = currentUserService.getUserIdIfAvailable().orElse(null);
        List<ByteArrayResource> pageImages = new ArrayList<>();

        Resource prompt = isCv ? cVExtractionResource : certificateExtractionResource;
        Class<?> targetClass = isCv ? ExtractedApplicationDataDTO.class : ExtractedCertificateDataDTO.class;

        try {
            int docsToProcess = Math.min(pdfFiles.size(), MAX_DOCS);
            for (int i = 0; i < docsToProcess; i++) {
                Resource pdfFile = pdfFiles.get(i);
                try (PDDocument document = Loader.loadPDF(pdfFile.getContentAsByteArray())) {
                    // 1) Render each PDF page as a PNG image
                    PDFRenderer pdfRenderer = new PDFRenderer(document);
                    int pagesToProcess = Math.min(document.getNumberOfPages(), MAX_PAGES_PER_DOC);

                    for (int j = 0; j < pagesToProcess; j++) {
                        PDRectangle page = document.getPage(j).getCropBox();
                        float scale = Math.min(RENDER_SCALE, MAX_PAGE_EDGE / Math.max(page.getWidth(), page.getHeight()));
                        BufferedImage image = pdfRenderer.renderImage(j, scale, ImageType.RGB);
                        ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
                        ImageIO.write(image, "png", byteArrayOutputStream);
                        pageImages.add(new ByteArrayResource(byteArrayOutputStream.toByteArray()));
                    }
                }
            }

            // 2) Send the images to the LLM with the extraction prompt, capturing token usage alongside the result
            Object result;
            try {
                ResponseEntity<ChatResponse, ?> responseEntity = Mono.fromCallable(() ->
                    chatClient
                        .prompt()
                        .user(u -> {
                            u.text(prompt);
                            for (ByteArrayResource pageImage : pageImages) {
                                u.media(MediaType.IMAGE_PNG, pageImage);
                            }
                        })
                        .call()
                        .responseEntity(targetClass)
                )
                    .subscribeOn(Schedulers.boundedElastic())
                    .timeout(EXTRACTION_AI_CALL_TIMEOUT)
                    .block();
                result = responseEntity.entity();
                aiFeatureToggleService.recordSuccess();
                recordAiUsageSafely(AiUsageFeature.DOCUMENT_EXTRACTION, true, triggeredBy, AiUsageMetrics.from(responseEntity.response()));
            } catch (Exception e) {
                aiFeatureToggleService.recordFailure(e);
                recordAiUsageSafely(AiUsageFeature.DOCUMENT_EXTRACTION, false, triggeredBy, AiUsageMetrics.EMPTY);
                throw e;
            }

            if (isCv) {
                return normalizeStructuredFields((ExtractedApplicationDataDTO) result);
            } else {
                return ExtractedApplicationDataDTO.onlyEducationDTO((ExtractedCertificateDataDTO) result);
            }
        } catch (IOException e) {
            throw new PDFExtractionException("PDF conversion failed", e);
        }
    }

    /**
     * Returns a copy of the given DTO with country, nationality, and dateOfBirth
     * normalized to canonical formats (ISO alpha-2 lowercase / ISO YYYY-MM-DD).
     * Unrecognized values become {@code null} so the frontend dropdown / date
     * picker stays empty rather than displaying garbage.
     */
    private ExtractedApplicationDataDTO normalizeStructuredFields(ExtractedApplicationDataDTO extracted) {
        if (extracted == null) {
            return null;
        }
        return new ExtractedApplicationDataDTO(
            extracted.firstName(),
            extracted.lastName(),
            extracted.phoneNumber(),
            extracted.website(),
            extracted.linkedinUrl(),
            extracted.gender(),
            CountryCodeNormalizer.normalize(extracted.nationality()),
            CountryCodeNormalizer.normalize(extracted.country()),
            DateNormalizer.normalize(extracted.dateOfBirth()),
            extracted.street(),
            extracted.city(),
            extracted.postalCode(),
            extracted.education()
        );
    }

    /**
     * Extracts applicant data from a combination of persisted document UUIDs and uploaded multipart files.
     * Both inputs are optional but at least one must contain documents.
     *
     * @param applicationId the ID of the application to update (only used if saveData is true)
     * @param docIds        list of document UUID strings referencing persisted documents
     * @param files         uploaded multipart PDF files
     * @param isCv          whether the documents are CVs or certificates
     * @param saveData      whether to persist extracted data into the application
     * @return the extracted data as a structured DTO
     */
    public ExtractedApplicationDataDTO extractAndPersistPdfData(
        String applicationId,
        List<String> docIds,
        List<MultipartFile> files,
        boolean isCv,
        boolean saveData
    ) {
        // 1) Check the consent and the request limit of the user
        assertAiConsent();
        rateLimiter.acquire(RateLimit.AI_EXTRACTION_PER_USER, currentUserService.getUserId());

        // 2) Download documents from UUIDs if provided
        List<Resource> docs = new ArrayList<>();
        if (docIds != null) {
            for (String docId : docIds.stream().limit(MAX_DOCS).toList()) {
                docs.add(documentService.downloadDocument(UUID.fromString(docId)));
            }
        }

        // 3) Convert multipart files to Resource objects and add to the list if provided
        if (files != null) {
            for (MultipartFile file : files) {
                try {
                    docs.add(new ByteArrayResource(file.getBytes()));
                } catch (IOException e) {
                    throw new PDFExtractionException("Failed to read uploaded file", e);
                }
            }
        }

        if (docs.isEmpty()) {
            throw new BadRequestException("No documents provided for extraction");
        }

        // 4) Extract data from the PDFs via AI
        ExtractedApplicationDataDTO extracted = extractPdfData(docs, isCv);

        // 5) Persist the extracted data into the application if requested
        if (extracted != null && saveData && applicationId != null && !applicationId.isBlank()) {
            applicationService.applyExtractedPdfData(applicationId, extracted);
        }

        return extracted;
    }

    /**
     * Runs the consent-protected analysis for the selected job-description language.
     * The rule-based gender analysis always runs. When AI is available, its result is
     * combined with an LLM compliance audit; otherwise only the gender result is persisted.
     *
     * @param jobFormDTO The data transfer object containing the current state of the job posting.
     * @param lang The language identifier (de/en) currently active in the editor.
     * @param userLang controls the language of explanation texts in the returned issues.
     * @return the persisted combined analysis, or the rule-based result when AI is unavailable
     */
    public JobAnalysisDTO analyzeCurrentJobDescription(AnalyzeJobDescriptionRequestDTO jobFormDTO, String lang, String userLang) {
        assertMayUseAiFor(jobFormDTO.jobId());
        String rawText = "de".equals(lang) ? jobFormDTO.jobDescriptionDE() : jobFormDTO.jobDescriptionEN();
        String text = rawText == null ? "" : Jsoup.parse(rawText).text();
        if (text.isBlank() || !aiFeatureToggleService.isAiAvailable()) {
            JobGenderBiasAnalysis curated = genderBiasAnalysisService.analyzeJobDescription(jobFormDTO, lang);
            return jobService.updateAiAnalysis(jobFormDTO.jobId(), text, curated.score(), List.of(), curated.issues(), lang);
        }
        JobGenderBiasAnalysis gender = enhanceGenderAnalysis(jobFormDTO, text, lang);
        return analyzeJobDescription(jobFormDTO.jobId(), text, lang, userLang, gender.issues(), gender.score());
    }

    /**
     * Combines verified AI findings with the curated gender-bias analysis.
     *
     * @param jobForm the job descriptions used by the curated analysis
     * @param text the plain description text analyzed by the AI
     * @param lang the language of the analyzed description ("de" or "en")
     * @return the combined gender-bias score and findings
     */
    private JobGenderBiasAnalysis enhanceGenderAnalysis(AnalyzeJobDescriptionRequestDTO jobForm, String text, String lang) {
        Set<BiasedIssue> verified = requestGenderFindings(text, lang);
        return genderBiasAnalysisService.analyzeJobDescription(jobForm, lang, verified);
    }

    /**
     * Requests contextual gender-bias findings and keeps only verbatim snippets with a valid category.
     *
     * @param text the plain job-description text to analyze
     * @param lang the language of the analyzed description ("de" or "en")
     * @return the verified AI findings, or an empty set when the request fails
     */
    private Set<BiasedIssue> requestGenderFindings(String text, String lang) {
        UUID triggeredBy = currentUserService.getUserIdIfAvailable().orElse(null);
        List<BiasedIssue> findings;
        try {
            ResponseEntity<ChatResponse, List<BiasedIssue>> answer = chatClient
                .prompt()
                .user(u ->
                    u
                        .text(genderBiasResource)
                        .param("nonInclusive", String.join(", ", GenderBiasWordLists.getWords(lang, GenderCategory.NON_INCLUSIVE)))
                        .param("inclusive", String.join(", ", GenderBiasWordLists.getWords(lang, GenderCategory.INCLUSIVE)))
                        .param("descriptionLanguage", lang)
                        .param("jobDescription", text)
                )
                .call()
                .responseEntity(genderBiasOutputConverter);
            findings = answer.entity();
            aiFeatureToggleService.recordSuccess();
            recordAiUsageSafely(AiUsageFeature.JOB_DESCRIPTION_ANALYSIS, true, triggeredBy, AiUsageMetrics.from(answer.response()));
        } catch (Exception e) {
            aiFeatureToggleService.recordFailure(e);
            recordAiUsageSafely(AiUsageFeature.JOB_DESCRIPTION_ANALYSIS, false, triggeredBy, AiUsageMetrics.EMPTY);
            log.warn("AI gender-bias analysis failed; using curated findings only", e);
            return Set.of();
        }

        Set<BiasedIssue> verified = new HashSet<>();
        if (findings != null) {
            findings
                .stream()
                .filter(issue -> issue.getType() != null && SnippetMatcher.isVerbatim(text, issue.getWord()))
                .forEach(issue -> {
                    issue.setLanguage(lang);
                    verified.add(issue);
                });
        }
        return verified;
    }

    /**
     * Runs the compliance audit for a job description and combines it with the
     * gender findings and score calculated beforehand by {@link #enhanceGenderAnalysis}.
     * The combined score ensures that a severe legal or gender-language risk
     * significantly affects the persisted result.
     *
     * @param jobId Unique identifier for the job.
     * @param text Extracted raw text of the job description.
     * @param lang the analysis language, expected to be `de` or `en`
     * @param userLang controls the language of explanation texts in the returned issues.
     * @param analysis Result of the primary linguistic gender analysis.
     * @param genderScore the calculated gender inclusivity score
     * @return the persisted analysis result
     */

    private JobAnalysisDTO analyzeJobDescription(
        UUID jobId,
        String text,
        String lang,
        String userLang,
        Set<BiasedIssue> analysis,
        Integer genderScore
    ) {
        UUID triggeredBy = currentUserService.getUserIdIfAvailable().orElse(null);
        List<ComplianceIssue> complianceIssues;
        try {
            Flux<ChatResponse> responses = chatClient
                .prompt()
                .user(u ->
                    u
                        .text(complianceResource)
                        .param("descriptionLanguage", lang)
                        .param("userLang", userLang)
                        .param("jobDescription", text)
                        .param("format", complianceOutputConverter.getFormat())
                )
                .stream()
                .chatResponse();
            String response = aiPriorityService
                .background(jobId, recordAndStream(responses, AiUsageFeature.JOB_DESCRIPTION_ANALYSIS, triggeredBy))
                .collect(StringBuilder::new, StringBuilder::append)
                .map(StringBuilder::toString)
                .block();
            if (response == null || response.isBlank()) {
                throw new IllegalStateException("Compliance analysis returned an empty response");
            }
            complianceIssues = ComplianceSuggestionNormalizer.normalize(text, complianceOutputConverter.convert(response));
            complianceIssues.forEach(issue -> issue.setLanguage(lang));
        } catch (CancellationException e) {
            throw e;
        } catch (Exception e) {
            throw new InternalServerException("Compliance analysis parsing failed", e);
        }

        return jobService.updateAiAnalysis(jobId, text, genderScore, complianceIssues, analysis, lang);
    }

    /**
     * Maps the snippets of an existing source-language compliance analysis onto the
     * translated job description, avoiding a second full LLM compliance analysis.
     * Each compliance issue produces two consecutive entries in mappedTexts: the mapped snippet
     * and its translated replacement. Therefore, issue index {@code i} uses {@code i * 2}
     * for the snippet and {@code i * 2 + 1} for the replacement.
     * If the mapped snippet is not contained verbatim in the target text, the original
     * source snippet is used as a deterministic fallback when it occurs verbatim in both
     * languages. This preserves language-independent findings such as URLs, abbreviations,
     * and proper names. An issue is discarded only when neither snippet occurs verbatim in
     * the target text, because it could not be highlighted or replaced reliably.
     * Empty source issues mean no issues were found, so stale target-language issues are cleared.
     * Only issues that are stored for the source language are stored for the target language, with their stored details.
     * An issue the user accepted in the meantime is no longer stored, so it is mapped for the answer only.
     *
     * @param request DTO containing the source compliance issues, translated text, target language, and job ID
     * @return the mapped issues, in the same order as in the request
     */
    public List<ComplianceIssueDTO> mapComplianceIssues(MapComplianceIssuesRequestDTO request) {
        assertMayUseAiFor(request.jobId());
        if (request.complianceIssues().isEmpty()) {
            jobService.updateComplianceIssues(request.jobId(), List.of(), request.toLang());
            return List.of();
        }

        String issues = request
            .complianceIssues()
            .stream()
            .map(issue -> "Text: " + issue.text().trim() + "\nSuggestion: " + (issue.suggestion() == null ? "" : issue.suggestion()))
            .collect(Collectors.joining("\n---\n"));

        UUID triggeredBy = currentUserService.getUserIdIfAvailable().orElse(null);
        List<String> mappedTexts;
        try {
            ResponseEntity<ChatResponse, List<String>> answer = chatClient
                .prompt()
                .user(u ->
                    u
                        .text(snippetMappingResource)
                        .param("issues", issues)
                        .param("jobDescription", request.text())
                        .param("translatedText", request.translatedText())
                        .param("targetLanguage", request.toLang())
                )
                .call()
                .responseEntity(snippetOutputConverter);
            mappedTexts = answer.entity();
            aiFeatureToggleService.recordSuccess();
            recordAiUsageSafely(AiUsageFeature.JOB_DESCRIPTION_ANALYSIS, true, triggeredBy, AiUsageMetrics.from(answer.response()));
        } catch (Exception e) {
            aiFeatureToggleService.recordFailure(e);
            recordAiUsageSafely(AiUsageFeature.JOB_DESCRIPTION_ANALYSIS, false, triggeredBy, AiUsageMetrics.EMPTY);
            throw new InternalServerException("Compliance issue mapping failed", e);
        }

        if (mappedTexts == null || mappedTexts.size() != request.complianceIssues().size() * 2) {
            throw new InternalServerException("Mapping returned an invalid number of snippets");
        }

        List<ComplianceIssue> storedSourceIssues = jobService.getComplianceIssuesInOtherLanguage(request.jobId(), request.toLang());
        Set<ComplianceIssue> issuesToStore = new HashSet<>();
        List<ComplianceIssue> mappedIssues = new ArrayList<>();
        for (int i = 0; i < request.complianceIssues().size(); i++) {
            ComplianceIssueDTO sourceIssue = request.complianceIssues().get(i);
            String mappedText = mappedTexts.get(i * 2);
            String mapped = mappedText == null ? null : mappedText.trim();
            if (!SnippetMatcher.isVerbatim(request.translatedText(), mapped)) {
                String sourceText = sourceIssue.text().trim();
                if (SnippetMatcher.isVerbatim(request.translatedText(), sourceText)) {
                    mapped = sourceText;
                } else {
                    log.warn("Snippet {} not found in translated text, dropping", i);
                    continue;
                }
            }
            Optional<ComplianceIssueDTO> storedIssue = storedSourceIssues
                .stream()
                .filter(issue -> Objects.equals(issue.getId(), sourceIssue.id()) && Objects.equals(issue.getText(), sourceIssue.text()))
                .findFirst()
                .map(ComplianceIssueDTO::from);
            ComplianceIssueDTO details = storedIssue.orElse(sourceIssue);
            ComplianceIssue mappedIssue = new ComplianceIssue(
                details.id(),
                details.category(),
                mapped,
                details.article(),
                details.explanation(),
                details.action(),
                mappedTexts.get(i * 2 + 1).trim(),
                request.toLang()
            );
            mappedIssues.add(mappedIssue);
            if (storedIssue.isPresent()) {
                issuesToStore.add(mappedIssue);
            }
        }

        List<ComplianceIssue> cleanedIssues = ComplianceSuggestionNormalizer.normalize(
            Jsoup.parse(request.translatedText()).text(),
            mappedIssues
        );
        jobService.updateComplianceIssues(
            request.jobId(),
            cleanedIssues.stream().filter(issuesToStore::contains).toList(),
            request.toLang()
        );
        return cleanedIssues.stream().map(ComplianceIssueDTO::from).toList();
    }
}
