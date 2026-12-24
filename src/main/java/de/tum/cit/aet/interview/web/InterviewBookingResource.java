package de.tum.cit.aet.interview.web;

import de.tum.cit.aet.core.dto.PageDTO;
import de.tum.cit.aet.core.security.annotations.Applicant;
import de.tum.cit.aet.interview.dto.BookSlotRequestDTO;
import de.tum.cit.aet.interview.dto.BookingDTO;
import de.tum.cit.aet.interview.dto.InterviewSlotDTO;
import de.tum.cit.aet.interview.service.InterviewBookingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.YearMonth;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for applicant facing interview booking operations.
 */
@Slf4j
@RestController
@RequestMapping("/api/interviews/booking")
@RequiredArgsConstructor
@Validated
public class InterviewBookingResource {

    private final InterviewBookingService bookingService;

    /**
     * {@code GET /api/interviews/booking/{processId}} :
     * Get booking page data for applicant self-service slot booking.
     *
     * @param processId the ID of the interview process
     * @param year      optional year for month-based slot filtering (requires
     *                  month)
     * @param month     optional month (1-12) for filtering slots (requires year)
     * @param page      pagination page number (default 0)
     * @param size      pagination page size (default 20)
     * @return booking page data with job info, user's booking status, and available
     *         slots
     */
    @Applicant
    @GetMapping("/{processId}")
    public ResponseEntity<BookingDTO> getBookingData(
        @PathVariable UUID processId,
        @RequestParam(required = false) @Min(1970) @Max(9999) Integer year,
        @RequestParam(required = false) @Min(1) @Max(12) Integer month,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        YearMonth yearMonth = (year != null && month != null) ? YearMonth.of(year, month) : null;
        PageDTO pageDTO = new PageDTO(size, page);

        BookingDTO data = bookingService.getBookingData(processId, yearMonth, pageDTO);
        return ResponseEntity.ok(data);
    }

    /**
     * {@code POST /api/interviews/booking/{processId}/book} :
     * Book an interview slot for the current applicant.
     *
     * @param processId the ID of the interview process
     * @param request   the booking request containing the slot ID
     * @return the booked slot details
     */
    @Applicant
    @PostMapping("/{processId}/book")
    public ResponseEntity<InterviewSlotDTO> bookSlot(@PathVariable UUID processId, @RequestBody @Valid BookSlotRequestDTO request) {
        InterviewSlotDTO bookedSlot = bookingService.bookSlot(processId, request.slotId());
        return ResponseEntity.ok(bookedSlot);
    }
}
