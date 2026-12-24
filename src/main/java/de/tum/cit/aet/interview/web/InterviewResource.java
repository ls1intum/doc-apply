package de.tum.cit.aet.interview.web;

import de.tum.cit.aet.core.dto.PageDTO;
import de.tum.cit.aet.core.dto.PageResponseDTO;
import de.tum.cit.aet.core.exception.AccessDeniedException;
import de.tum.cit.aet.core.exception.BadRequestException;
import de.tum.cit.aet.core.exception.EntityNotFoundException;
import de.tum.cit.aet.core.security.annotations.ProfessorOrEmployee;
import de.tum.cit.aet.interview.dto.AddIntervieweesDTO;
import de.tum.cit.aet.interview.dto.AssignSlotRequestDTO;
import de.tum.cit.aet.interview.dto.CancelInterviewDTO;
import de.tum.cit.aet.interview.dto.ConflictDataDTO;
import de.tum.cit.aet.interview.dto.CreateSlotsDTO;
import de.tum.cit.aet.interview.dto.InterviewOverviewDTO;
import de.tum.cit.aet.interview.dto.InterviewRatingDTO;
import de.tum.cit.aet.interview.dto.InterviewSlotDTO;
import de.tum.cit.aet.interview.dto.IntervieweeDTO;
import de.tum.cit.aet.interview.dto.IntervieweeDetailDTO;
import de.tum.cit.aet.interview.dto.SendInvitationsRequestDTO;
import de.tum.cit.aet.interview.dto.SendInvitationsResultDTO;
import de.tum.cit.aet.interview.dto.UpcomingInterviewDTO;
import de.tum.cit.aet.interview.dto.UpdateAssessmentDTO;
import de.tum.cit.aet.interview.dto.UpdateSlotLocationDTO;
import de.tum.cit.aet.interview.service.InterviewService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * REST controller for managing interview processes.
 * Provides endpoints for interview overview and management.
 */
@Slf4j
@Validated
@RestController
@RequestMapping("/api/interviews")
public class InterviewResource {

    private final InterviewService interviewService;

    public InterviewResource(InterviewService interviewService) {
        this.interviewService = interviewService;
    }

    /**
     * {@code GET /api/interviews/overview} : Get interview overview for all jobs
     * with interview process.
     *
     * Returns statistics about applications in different interview states
     * (completed, scheduled, invited, uncontacted) for each job that has
     * an active interview process.
     *
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and list of
     *         {@link InterviewOverviewDTO}
     */
    @ProfessorOrEmployee
    @GetMapping("/overview")
    public ResponseEntity<List<InterviewOverviewDTO>> getInterviewOverview() {
        log.info("GET /api/interviews/overview - Fetching all interview processes");
        List<InterviewOverviewDTO> overview = interviewService.getInterviewOverview();
        log.info("GET /api/interviews/overview - Returning {} interview processes", overview.size());
        return ResponseEntity.ok(overview);
    }

    /**
     * {@code GET /api/interviews/upcoming} : Get upcoming interviews for the
     * dashboard.
     *
     * Returns a list of strictly upcoming booked interviews for the logged-in
     * professor.
     *
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and list of
     *         {@link UpcomingInterviewDTO}
     */
    @ProfessorOrEmployee
    @GetMapping("/upcoming")
    public ResponseEntity<List<UpcomingInterviewDTO>> getUpcomingInterviews() {
        log.info("GET /api/interviews/upcoming - Fetching upcoming interviews");
        List<UpcomingInterviewDTO> upcomingCalls = interviewService.getUpcomingInterviews();
        log.info("GET /api/interviews/upcoming - Returning {} upcoming interviews", upcomingCalls.size());
        return ResponseEntity.ok(upcomingCalls);
    }

    /**
     * {@code GET /api/interviews/applications/{applicationId}/rating} : Get the
     * interview rating recorded for the given application.
     *
     * Returns {@code rating: null} when no interviewee has been rated yet, so the
     * client can hide the section. If the application is linked to multiple
     * interview processes, the most recently updated interviewee wins.
     *
     * @param applicationId the ID of the application
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and the
     *         {@link InterviewRatingDTO}
     */
    @ProfessorOrEmployee
    @GetMapping("/applications/{applicationId}/rating")
    public ResponseEntity<InterviewRatingDTO> getInterviewRatingForApplication(@PathVariable UUID applicationId) {
        log.info("GET /api/interviews/applications/{}/rating - Fetching interview rating", applicationId);
        return ResponseEntity.ok(interviewService.getInterviewRatingForApplication(applicationId));
    }

    /**
     * {@code GET /api/interviews/processes/{processId}} : Get details for a
     * specific interview process.
     *
     * @param processId the ID of the interview process
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and the
     *         {@link InterviewOverviewDTO}
     */
    @ProfessorOrEmployee
    @GetMapping("/processes/{processId}")
    public ResponseEntity<InterviewOverviewDTO> getInterviewProcessDetails(@PathVariable UUID processId) {
        log.info("GET /api/interviews/processes/{} - Fetching process details", processId);
        InterviewOverviewDTO details = interviewService.getInterviewProcessDetails(processId);
        log.info("GET /api/interviews/processes/{} - Returning process details", processId);
        return ResponseEntity.ok(details);
    }

    /**
     * {@code POST /api/interviews/processes/{processId}/slots/create} :
     * Creates one or more interview slots for a given interview process.
     *
     * Accessible only to users with the {@code PROFESSOR} role.
     *
     * @param processId the ID of the interview process to which the slots belong
     * @param dto       the slot definitions sent from client
     * @return a {@link ResponseEntity} with status {@code 201 (Created)} containing
     *         the created {@link InterviewSlotDTO}s
     */
    @ProfessorOrEmployee
    @PostMapping("/processes/{processId}/slots/create")
    public ResponseEntity<List<InterviewSlotDTO>> createSlots(@PathVariable UUID processId, @Valid @RequestBody CreateSlotsDTO dto) {
        log.info("POST /api/interviews/processes/{}/slots/create - Creating {} slots", processId, dto.slots().size());
        List<InterviewSlotDTO> slots = interviewService.createSlots(processId, dto);
        log.info("POST /api/interviews/processes/{}/slots/create - Created {} slots", processId, slots.size());
        return ResponseEntity.status(HttpStatus.CREATED).body(slots);
    }

    /**
     * {@code GET /api/interviews/processes/{processId}/slots} : Get all slots for
     * an interview process.
     *
     * Retrieves all interview slots for the specified interview process,
     * ordered by start time (ascending). Supports optional filtering by year and
     * month.
     *
     * @param processId      the ID of the interview process
     * @param year           optional year filter
     * @param month          optional month filter
     * @param afterDateTime  optional date filter to only return slots after this
     *                       date
     * @param beforeDateTime optional date filter to only return slots before this
     *                       date
     * @param page           zero-based page index (default: 0)
     * @param size           the size of the page (default: 20)
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and page of
     *         {@link InterviewSlotDTO}
     * @throws EntityNotFoundException if the interview process is not found
     * @throws AccessDeniedException   if the user is not authorized
     */
    @ProfessorOrEmployee
    @GetMapping("/processes/{processId}/slots")
    public ResponseEntity<PageResponseDTO<InterviewSlotDTO>> getSlotsByProcessId(
        @PathVariable UUID processId,
        @RequestParam(required = false) @Min(1970) @Max(9999) Integer year,
        @RequestParam(required = false) @Min(1) @Max(12) Integer month,
        @RequestParam(required = false) Instant afterDateTime,
        @RequestParam(required = false) Instant beforeDateTime,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(1000) int size
    ) {
        log.info("GET /api/interviews/processes/{}/slots - Fetching slots (year={}, month={}, page={})", processId, year, month, page);
        PageDTO pageDTO = new PageDTO(size, page);
        PageResponseDTO<InterviewSlotDTO> slots = interviewService.getSlotsByProcessId(
            processId,
            year,
            month,
            afterDateTime,
            beforeDateTime,
            pageDTO
        );
        log.info("GET /api/interviews/processes/{}/slots - Returning {} slots", processId, slots.getTotalElements());
        return ResponseEntity.ok(slots);
    }

    /**
     * {@code GET /api/interviews/processes/{processId}/slots/conflict-data} : Get
     * conflict data for slot creation.
     *
     * Returns all slots relevant for conflict detection on a specific date:
     * - All slots from the current process (for SAME_PROCESS conflict detection)
     * - All booked slots from other processes (for BOOKED_OTHER_PROCESS conflict
     * detection)
     *
     * @param processId the ID of the interview process
     * @param date      the date to check for conflicts (ISO format: YYYY-MM-DD)
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and
     *         {@link ConflictDataDTO}
     * @throws EntityNotFoundException if the interview process is not found
     * @throws AccessDeniedException   if the user is not authorized
     */
    @ProfessorOrEmployee
    @GetMapping("/processes/{processId}/slots/conflict-data")
    public ResponseEntity<ConflictDataDTO> getConflictDataForDate(
        @PathVariable UUID processId,
        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        log.info("GET /api/interviews/processes/{}/slots/conflict-data - Fetching conflict data (date={})", processId, date);
        ConflictDataDTO conflictData = interviewService.getConflictDataForDate(processId, date);
        log.info("GET /api/interviews/processes/{}/slots/conflict-data - Returning {} slots", processId, conflictData.slots().size());
        return ResponseEntity.ok(conflictData);
    }

    /**
     * {@code POST /api/interviews/processes/{processId}/interviewees} : Add
     * applicants to interview process.
     *
     * Creates Interviewee entities for the given application IDs.
     * Duplicates are silently skipped (idempotent operation).
     *
     * @param processId the ID of the interview process
     * @param dto       containing the list of application IDs to add
     * @return the {@link ResponseEntity} with status {@code 201 (Created)} and list
     *         of created {@link IntervieweeDTO}s
     * @throws EntityNotFoundException if the process or any application is not
     *                                 found
     * @throws AccessDeniedException   if the user is not authorized
     */
    @ProfessorOrEmployee
    @PostMapping("/processes/{processId}/interviewees")
    public ResponseEntity<List<IntervieweeDTO>> addApplicantsToInterview(
        @PathVariable UUID processId,
        @Valid @RequestBody AddIntervieweesDTO dto
    ) {
        log.info("POST /api/interviews/processes/{}/interviewees - Adding {} applicants", processId, dto.applicationIds().size());

        List<IntervieweeDTO> result = interviewService.addApplicantsToInterview(processId, dto);

        log.info("POST /api/interviews/processes/{}/interviewees - Added {} interviewees", processId, result.size());

        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    /**
     * {@code GET /api/interviews/processes/{processId}/interviewees} : Get all
     * interviewees for an interview process.
     *
     * Retrieves all interviewees for the specified interview process with their
     * details.
     *
     * @param processId the ID of the interview process
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and list of
     *         {@link IntervieweeDTO}
     * @throws EntityNotFoundException if the interview process is not found
     * @throws AccessDeniedException   if the user is not authorized
     */
    @ProfessorOrEmployee
    @GetMapping("/processes/{processId}/interviewees")
    public ResponseEntity<List<IntervieweeDTO>> getIntervieweesByProcessId(@PathVariable UUID processId) {
        log.info("GET /api/interviews/processes/{}/interviewees - Fetching interviewees", processId);

        List<IntervieweeDTO> interviewees = interviewService.getIntervieweesByProcessId(processId);

        log.info("GET /api/interviews/processes/{}/interviewees - Returning {} interviewees", processId, interviewees.size());

        return ResponseEntity.ok(interviewees);
    }

    /**
     * {@code DELETE /api/interviews/slots/{slotId}} : Delete a single interview
     * slot.
     * Deletes an unbooked interview slot. If the slot is booked, a
     * BadRequestException is thrown.
     *
     * @param slotId the ID of the slot to delete
     * @return the {@link ResponseEntity} with status {@code 204 (No Content)}
     * @throws EntityNotFoundException if the slot is not found
     * @throws AccessDeniedException   if the user is not authorized to delete this slot
     * @throws BadRequestException     if the slot is booked
     */
    @ProfessorOrEmployee
    @DeleteMapping("/slots/{slotId}")
    public ResponseEntity<Void> deleteSlot(@PathVariable UUID slotId) {
        log.info("DELETE /api/interviews/slots/{} - Deleting slot", slotId);
        interviewService.deleteSlot(slotId);
        log.info("DELETE /api/interviews/slots/{} - Deleted slot", slotId);
        return ResponseEntity.noContent().build();
    }

    /**
     * {@code PUT /api/interviews/slots/{slotId}/location} : Update the location
     * of an interview slot.
     * Works for both booked and unbooked slots. If the slot is booked,
     * the assigned applicant is notified via email.
     *
     * @param slotId the ID of the slot to update
     * @param dto    the new location data
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and the
     *         updated {@link InterviewSlotDTO}
     *
     * @throws EntityNotFoundException if the slot is not found
     * @throws AccessDeniedException   if the user is not authorized
     */
    @ProfessorOrEmployee
    @PutMapping("/slots/{slotId}/location")
    public ResponseEntity<InterviewSlotDTO> updateSlotLocation(@PathVariable UUID slotId, @Valid @RequestBody UpdateSlotLocationDTO dto) {
        log.info("REST request to update location of slot: {}", slotId);
        InterviewSlotDTO result = interviewService.updateSlotLocation(slotId, dto);
        return ResponseEntity.ok(result);
    }

    /**
     * {@code GET
     * /api/interviews/processes/{processId}/interviewees/{intervieweeId}} :
     * Get detailed information for a single interviewee.
     *
     * @param processId     the ID of the interview process
     * @param intervieweeId the ID of the interviewee
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and the
     *         {@link IntervieweeDetailDTO}
     *
     * @throws EntityNotFoundException if the interviewee or process is not found
     * @throws AccessDeniedException   if the user is not authorized
     */
    @ProfessorOrEmployee
    @GetMapping("/processes/{processId}/interviewees/{intervieweeId}")
    public ResponseEntity<IntervieweeDetailDTO> getIntervieweeDetails(@PathVariable UUID processId, @PathVariable UUID intervieweeId) {
        log.info("GET /api/interviews/processes/{}/interviewees/{} - Fetching interviewee details", processId, intervieweeId);
        IntervieweeDetailDTO details = interviewService.getIntervieweeDetails(processId, intervieweeId);
        log.info("GET /api/interviews/processes/{}/interviewees/{} - Returning details", processId, intervieweeId);
        return ResponseEntity.ok(details);
    }

    /**
     * {@code PUT
     * /api/interviews/processes/{processId}/interviewees/{intervieweeId}/assessment}
     * Update the assessment (rating and/or notes) for an interviewee.
     *
     * @param processId     the ID of the interview process
     * @param intervieweeId the ID of the interviewee
     * @param dto           the update data containing rating and/or notes
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and the
     *         updated {@link IntervieweeDetailDTO}
     *
     * @throws EntityNotFoundException if the interviewee or process is not found
     * @throws AccessDeniedException   if the user is not authorized
     * @throws BadRequestException     if neither rating nor notes is provided
     */
    @ProfessorOrEmployee
    @PutMapping("/processes/{processId}/interviewees/{intervieweeId}/assessment")
    public ResponseEntity<IntervieweeDetailDTO> updateAssessment(
        @PathVariable UUID processId,
        @PathVariable UUID intervieweeId,
        @Valid @RequestBody UpdateAssessmentDTO dto
    ) {
        log.info("PUT /api/interviews/processes/{}/interviewees/{}/assessment - Updating assessment", processId, intervieweeId);
        IntervieweeDetailDTO updated = interviewService.updateAssessment(processId, intervieweeId, dto);
        log.info("PUT /api/interviews/processes/{}/interviewees/{}/assessment - Updated assessment", processId, intervieweeId);
        return ResponseEntity.ok(updated);
    }

    /**
     * {@code POST /api/interviews/slots/{slotId}/assign} : Assign an interviewee to
     * a slot.
     *
     * Assigns the applicant to the specified slot.
     * The applicant must have been previously added to the interview process.
     *
     * @param slotId the ID of the slot to assign
     * @param dto    containing the application ID
     * @return the {@link ResponseEntity} with status {@code 200 (OK)} and the
     *         updated {@link InterviewSlotDTO}
     * @throws EntityNotFoundException if the slot or interviewee is not found
     * @throws AccessDeniedException   if the user is not authorized
     */
    @ProfessorOrEmployee
    @PostMapping("/slots/{slotId}/assign")
    public ResponseEntity<InterviewSlotDTO> assignSlotToInterviewee(
        @PathVariable UUID slotId,
        @Valid @RequestBody AssignSlotRequestDTO dto
    ) {
        log.info("POST /api/interviews/slots/{}/assign - Assigning slot to application {}", slotId, dto.applicationId());
        InterviewSlotDTO result = interviewService.assignSlotToInterviewee(slotId, dto.applicationId());
        log.info("POST /api/interviews/slots/{}/assign - Assigned slot", slotId);
        return ResponseEntity.ok(result);
    }

    /**
     * {@code POST /api/interviews/processes/{processId}/send-invitations} : Send
     * self-scheduling invitations.
     *
     * Triggers email sending for applicants in the interview process.
     * Can filter to send only to those not yet invited.
     *
     * @param processId the ID of the interview process
     * @param dto       options for sending invitations
     * @return summary of sent emails and failures
     * @throws EntityNotFoundException if the process is not found
     * @throws AccessDeniedException   if user has no job access
     */
    @ProfessorOrEmployee
    @PostMapping("/processes/{processId}/send-invitations")
    public ResponseEntity<SendInvitationsResultDTO> sendInvitations(
        @PathVariable UUID processId,
        @Valid @RequestBody SendInvitationsRequestDTO dto
    ) {
        log.info("POST /api/interviews/processes/{}/send-invitations - Sending invitations", processId);
        SendInvitationsResultDTO result = interviewService.sendSelfSchedulingInvitations(processId, dto);
        log.info("POST /api/interviews/processes/{}/send-invitations - Sent {} invitations", processId, result.sentCount());
        return ResponseEntity.ok(result);
    }

    /**
     * {@code POST  /api/interviews/processes/:processId/slots/:slotId/cancel} :
     * Cancel a scheduled interview.
     * Unlinks the interviewee from the slot and optionally sends a re-invite or
     * deletes the slot.
     *
     * @param processId    the ID of the interview process
     * @param slotId       the ID of the slot to cancel
     * @param cancelParams DTO containing options for sending a re-invite and
     *                     deleting the slot
     * @return {@link ResponseEntity} with status {@code 200 (OK)} upon success
     */
    @ProfessorOrEmployee
    @PostMapping("/processes/{processId}/slots/{slotId}/cancel")
    public ResponseEntity<Void> cancelInterview(
        @PathVariable UUID processId,
        @PathVariable UUID slotId,
        @Valid @RequestBody CancelInterviewDTO cancelParams
    ) {
        log.info("REST request to cancel interview slot {} for process {}", slotId, processId);
        interviewService.cancelInterview(processId, slotId, cancelParams);
        return ResponseEntity.ok().build();
    }
}
