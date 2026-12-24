package de.tum.cit.aet.interview.web.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import de.tum.cit.aet.AbstractResourceTest;
import de.tum.cit.aet.application.constants.ApplicationState;
import de.tum.cit.aet.application.domain.Application;
import de.tum.cit.aet.application.repository.ApplicationRepository;
import de.tum.cit.aet.interview.domain.InterviewProcess;
import de.tum.cit.aet.interview.domain.InterviewSlot;
import de.tum.cit.aet.interview.domain.Interviewee;
import de.tum.cit.aet.interview.dto.BookSlotRequestDTO;
import de.tum.cit.aet.interview.dto.BookingDTO;
import de.tum.cit.aet.interview.dto.InterviewSlotDTO;
import de.tum.cit.aet.interview.repository.InterviewProcessRepository;
import de.tum.cit.aet.interview.repository.InterviewSlotRepository;
import de.tum.cit.aet.interview.repository.IntervieweeRepository;
import de.tum.cit.aet.job.constants.JobState;
import de.tum.cit.aet.job.domain.Job;
import de.tum.cit.aet.job.repository.JobRepository;
import de.tum.cit.aet.usermanagement.domain.Applicant;
import de.tum.cit.aet.usermanagement.domain.ResearchGroup;
import de.tum.cit.aet.usermanagement.domain.User;
import de.tum.cit.aet.usermanagement.repository.ApplicantRepository;
import de.tum.cit.aet.usermanagement.repository.ResearchGroupRepository;
import de.tum.cit.aet.usermanagement.repository.UserRepository;
import de.tum.cit.aet.utility.DatabaseCleaner;
import de.tum.cit.aet.utility.MvcTestClient;
import de.tum.cit.aet.utility.security.JwtPostProcessors;
import de.tum.cit.aet.utility.testdata.ApplicantTestData;
import de.tum.cit.aet.utility.testdata.ApplicationTestData;
import de.tum.cit.aet.utility.testdata.JobTestData;
import de.tum.cit.aet.utility.testdata.ResearchGroupTestData;
import de.tum.cit.aet.utility.testdata.UserTestData;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

class InterviewBookingResourceTest extends AbstractResourceTest {

    private static final String API_BASE_PATH = "/api/interviews/booking/";

    @Autowired
    private InterviewProcessRepository interviewProcessRepository;

    @Autowired
    private InterviewSlotRepository interviewSlotRepository;

    @Autowired
    private IntervieweeRepository intervieweeRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ResearchGroupRepository researchGroupRepository;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private ApplicantRepository applicantRepository;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private MvcTestClient api;

    @Autowired
    private MockMvc mockMvc;

    private InterviewProcess interviewProcess;
    private User applicantUser;
    private Application application;

    @BeforeEach
    void setup() {
        databaseCleaner.clean();

        ResearchGroup researchGroup = ResearchGroupTestData.savedAll(
            researchGroupRepository,
            "Prof. Doe",
            "Algorithms Group",
            "ALG",
            "Munich",
            "We do cool stuff",
            "alg@example.com",
            "80333",
            "CIT",
            "Arcisstr. 21",
            "https://alg.tum.de",
            "ACTIVE"
        );

        User professor = UserTestData.savedProfessorAll(
            userRepository,
            researchGroup,
            null,
            "prof.doe@tum.de",
            "John",
            "Doe",
            "en",
            "+49 89 1234",
            "https://doe.tum.de",
            "https://linkedin.com/in/doe",
            "DE",
            null,
            "männlich",
            UUID.randomUUID().toString().replace("-", "").substring(0, 7)
        );

        Job job = JobTestData.saved(jobRepository, professor, researchGroup, "Software Engineer", JobState.PUBLISHED, LocalDate.now());

        interviewProcess = new InterviewProcess();
        interviewProcess.setJob(job);
        interviewProcess = interviewProcessRepository.save(interviewProcess);

        Applicant applicant = ApplicantTestData.savedWithNewUser(applicantRepository, userRepository);
        applicantUser = applicant.getUser();
        application = ApplicationTestData.savedSent(applicationRepository, job, applicant);
    }

    @Nested
    class GetBookingData {

        @Test
        void getBookingDataReturns403WhenNotInProcess() {
            Void result = api
                .with(JwtPostProcessors.jwtUser(applicantUser.getUserId(), "ROLE_APPLICANT"))
                .getAndRead(API_BASE_PATH + interviewProcess.getId() + "?page=0&size=20", null, Void.class, 403);

            assertThat(result).isNull();
        }

        @Test
        void getBookingDataOnlyReturnsFutureUnbookedSlots() {
            createInvitedInterviewee();

            createPastSlot();

            InterviewSlot bookedSlot = createFutureUnbookedSlot();
            bookedSlot.setIsBooked(true);
            interviewSlotRepository.save(bookedSlot);

            createFutureUnbookedSlot();
            createFutureUnbookedSlot();

            BookingDTO result = api
                .with(JwtPostProcessors.jwtUser(applicantUser.getUserId(), "ROLE_APPLICANT"))
                .getAndRead(API_BASE_PATH + interviewProcess.getId() + "?page=0&size=20", null, BookingDTO.class, 200);

            assertThat(result.availableSlots()).hasSize(2);
            assertThat(result.userBookingInfo().hasBookedSlot()).isFalse();
        }
    }

    @Nested
    class BookSlot {

        @Test
        void shouldRejectBookingWhenApplicationIsRejected() {
            createInvitedInterviewee();
            application.setState(ApplicationState.REJECTED);
            applicationRepository.save(application);
            InterviewSlot slot = createFutureUnbookedSlot();

            api
                .with(JwtPostProcessors.jwtUser(applicantUser.getUserId(), "ROLE_APPLICANT"))
                .postAndRead(API_BASE_PATH + interviewProcess.getId() + "/book", new BookSlotRequestDTO(slot.getId()), Void.class, 403);
        }

        @Test
        void shouldBookOnlyOneSlotWhenTwoRequestsRunAtTheSameTime() throws Exception {
            createInvitedInterviewee();
            List<InterviewSlot> slots = List.of(createFutureUnbookedSlot(), createFutureUnbookedSlot());
            CountDownLatch start = new CountDownLatch(1);

            List<Integer> statuses = new ArrayList<>();
            try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
                List<Future<Integer>> results = slots
                    .stream()
                    .map(slot ->
                        executor.submit(() -> {
                            start.await();
                            return mockMvc
                                .perform(
                                    post(API_BASE_PATH + interviewProcess.getId() + "/book")
                                        .with(JwtPostProcessors.jwtUser(applicantUser.getUserId(), "ROLE_APPLICANT"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"slotId\":\"" + slot.getId() + "\"}")
                                )
                                .andReturn()
                                .getResponse()
                                .getStatus();
                        })
                    )
                    .toList();
                start.countDown();
                for (Future<Integer> result : results) {
                    statuses.add(result.get());
                }
            }

            assertThat(statuses).containsExactlyInAnyOrder(200, 400);
            assertThat(interviewSlotRepository.findAll()).filteredOn(InterviewSlot::getIsBooked).hasSize(1);
        }

        @Test
        void shouldFreeBookedSlotWhenApplicationIsDeleted() {
            Interviewee interviewee = createInvitedInterviewee();
            InterviewSlot slot = createFutureUnbookedSlot();
            slot.setInterviewee(interviewee);
            slot.setIsBooked(true);
            interviewSlotRepository.save(slot);

            api
                .with(JwtPostProcessors.jwtUser(applicantUser.getUserId(), "ROLE_APPLICANT"))
                .deleteAndRead("/api/applications/" + application.getApplicationId(), null, Void.class, 204);

            assertThat(interviewSlotRepository.findById(slot.getId()).orElseThrow().getIsBooked()).isFalse();
        }

        @Test
        void bookSlotSuccessfullyReturnsBookedSlot() {
            createInvitedInterviewee();
            InterviewSlot slot = createFutureUnbookedSlot();
            BookSlotRequestDTO request = new BookSlotRequestDTO(slot.getId());

            InterviewSlotDTO result = api
                .with(JwtPostProcessors.jwtUser(applicantUser.getUserId(), "ROLE_APPLICANT"))
                .postAndRead(API_BASE_PATH + interviewProcess.getId() + "/book", request, InterviewSlotDTO.class, 200);

            assertThat(result).isNotNull();
            assertThat(result.id()).isEqualTo(slot.getId());
            assertThat(result.location()).isEqualTo("Room 101");

            InterviewSlot updatedSlot = interviewSlotRepository.findById(slot.getId()).orElseThrow();
            assertThat(updatedSlot.getIsBooked()).isTrue();
            assertThat(updatedSlot.getInterviewee()).isNotNull();
        }

        @Test
        void bookSlotReturns403WhenUncontacted() {
            Interviewee interviewee = new Interviewee();
            interviewee.setInterviewProcess(interviewProcess);
            interviewee.setApplication(application);
            interviewee.setLastInvited(null);
            intervieweeRepository.save(interviewee);

            InterviewSlot slot = createFutureUnbookedSlot();
            BookSlotRequestDTO request = new BookSlotRequestDTO(slot.getId());

            Void result = api
                .with(JwtPostProcessors.jwtUser(applicantUser.getUserId(), "ROLE_APPLICANT"))
                .postAndRead(API_BASE_PATH + interviewProcess.getId() + "/book", request, Void.class, 403);

            assertThat(result).isNull();
        }

        @Test
        void bookSlotReturns400WhenAlreadyHasBookedSlot() {
            Interviewee interviewee = createInvitedInterviewee();

            InterviewSlot existingSlot = createFutureUnbookedSlot();
            existingSlot.setIsBooked(true);
            existingSlot.setInterviewee(interviewee);
            interviewSlotRepository.save(existingSlot);

            InterviewSlot newSlot = createFutureUnbookedSlot();
            BookSlotRequestDTO request = new BookSlotRequestDTO(newSlot.getId());

            Void result = api
                .with(JwtPostProcessors.jwtUser(applicantUser.getUserId(), "ROLE_APPLICANT"))
                .postAndRead(API_BASE_PATH + interviewProcess.getId() + "/book", request, Void.class, 400);

            assertThat(result).isNull();

            InterviewSlot unchangedSlot = interviewSlotRepository.findById(newSlot.getId()).orElseThrow();
            assertThat(unchangedSlot.getIsBooked()).isFalse();
        }

        @Test
        void bookSlotReturns404WhenSlotBelongsToDifferentProcess() {
            createInvitedInterviewee();

            Job job2 = JobTestData.saved(
                jobRepository,
                interviewProcess.getJob().getSupervisingProfessor(),
                interviewProcess.getJob().getResearchGroup(),
                "Another Job",
                JobState.PUBLISHED,
                LocalDate.now()
            );
            InterviewProcess otherProcess = new InterviewProcess();
            otherProcess.setJob(job2);
            otherProcess = interviewProcessRepository.save(otherProcess);

            InterviewSlot slotInOtherProcess = new InterviewSlot();
            slotInOtherProcess.setInterviewProcess(otherProcess);
            slotInOtherProcess.setStartDateTime(Instant.now().plusSeconds(86400));
            slotInOtherProcess.setEndDateTime(Instant.now().plusSeconds(90000));
            slotInOtherProcess.setLocation("Room 999");
            slotInOtherProcess.setIsBooked(false);
            slotInOtherProcess = interviewSlotRepository.save(slotInOtherProcess);

            BookSlotRequestDTO request = new BookSlotRequestDTO(slotInOtherProcess.getId());

            Void result = api
                .with(JwtPostProcessors.jwtUser(applicantUser.getUserId(), "ROLE_APPLICANT"))
                .postAndRead(API_BASE_PATH + interviewProcess.getId() + "/book", request, Void.class, 404);

            assertThat(result).isNull();
        }

        @Test
        void bookSlotReturns409WhenSlotAlreadyBooked() {
            createInvitedInterviewee();

            InterviewSlot bookedSlot = createFutureUnbookedSlot();
            bookedSlot.setIsBooked(true);
            interviewSlotRepository.save(bookedSlot);

            BookSlotRequestDTO request = new BookSlotRequestDTO(bookedSlot.getId());

            Void result = api
                .with(JwtPostProcessors.jwtUser(applicantUser.getUserId(), "ROLE_APPLICANT"))
                .postAndRead(API_BASE_PATH + interviewProcess.getId() + "/book", request, Void.class, 409);

            assertThat(result).isNull();
        }

        @Test
        void bookSlotReturns400WhenSlotIsInPast() {
            createInvitedInterviewee();
            InterviewSlot pastSlot = createPastSlot();
            BookSlotRequestDTO request = new BookSlotRequestDTO(pastSlot.getId());

            Void result = api
                .with(JwtPostProcessors.jwtUser(applicantUser.getUserId(), "ROLE_APPLICANT"))
                .postAndRead(API_BASE_PATH + interviewProcess.getId() + "/book", request, Void.class, 400);

            assertThat(result).isNull();
        }
    }

    private Interviewee createInvitedInterviewee() {
        Interviewee interviewee = new Interviewee();
        interviewee.setInterviewProcess(interviewProcess);
        interviewee.setApplication(application);
        interviewee.setLastInvited(Instant.now());
        return intervieweeRepository.save(interviewee);
    }

    private InterviewSlot createFutureUnbookedSlot() {
        InterviewSlot slot = new InterviewSlot();
        slot.setInterviewProcess(interviewProcess);
        slot.setStartDateTime(Instant.now().plusSeconds(86400));
        slot.setEndDateTime(Instant.now().plusSeconds(90000));
        slot.setLocation("Room 101");
        slot.setIsBooked(false);
        return interviewSlotRepository.save(slot);
    }

    private InterviewSlot createPastSlot() {
        InterviewSlot slot = new InterviewSlot();
        slot.setInterviewProcess(interviewProcess);
        slot.setStartDateTime(Instant.now().minusSeconds(86400));
        slot.setEndDateTime(Instant.now().minusSeconds(82800));
        slot.setLocation("Room 102");
        slot.setIsBooked(false);
        return interviewSlotRepository.save(slot);
    }
}
