import { ComponentFixture, TestBed } from '@angular/core/testing';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';

import { SlotCreationFormComponent } from 'app/interview/interview-process-detail/slots-section/slot-creation-form/slot-creation-form.component';
import { InterviewResourceApi } from 'app/generated/api/interview-resource-api';
import { InterviewSlotDTO } from 'app/generated/model/interview-slot-dto';
import { ConflictDataDTO } from 'app/generated/model/conflict-data-dto';
import { provideTranslateMock } from 'util/translate.mock';
import { provideToastServiceMock, createToastServiceMock, ToastServiceMock } from 'util/toast-service.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';

describe('SlotCreationFormComponent', () => {
  let fixture: ComponentFixture<SlotCreationFormComponent>;
  let component: SlotCreationFormComponent;
  let mockInterviewService: Partial<InterviewResourceApi>;
  let toastMock: ToastServiceMock;

  const conflictData: ConflictDataDTO = {
    currentProcessId: 'proc-1',
    slots: [],
  };

  beforeEach(async () => {
    mockInterviewService = {
      createSlots: vi.fn().mockReturnValue(of([])),
      getConflictDataForDate: vi.fn().mockReturnValue(of(conflictData)),
    };
    toastMock = createToastServiceMock();

    await TestBed.configureTestingModule({
      imports: [SlotCreationFormComponent],
      providers: [
        provideTranslateMock(),
        provideToastServiceMock(toastMock),
        provideFontAwesomeTesting(),
        { provide: InterviewResourceApi, useValue: mockInterviewService },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(SlotCreationFormComponent);
    component = fixture.componentInstance;
    fixture.componentRef.setInput('visible', true);
    fixture.componentRef.setInput('processId', 'proc-1');
    fixture.detectChanges();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('Duration Selection', () => {
    it.each([{ value: 0, expectedError: 'interview.slots.create.validation.durationPositive' }])(
      'should set duration error when custom value is $value',
      ({ value, expectedError }) => {
        component.onCustomDurationInput(value);
        expect(component['durationError']()).toBe(expectedError);
      },
    );
  });

  describe('Date Selection', () => {
    it('should sort picked dates chronologically and load their conflicts', () => {
      const date1 = new Date(2026, 3, 15);
      const date2 = new Date(2026, 3, 10);
      component.onDateSelect([date1, date2]);

      expect(component['sortedDates']()[0].getTime()).toBe(date2.getTime());
      expect(component['sortedDates']()[1].getTime()).toBe(date1.getTime());
      expect(mockInterviewService.getConflictDataForDate).toHaveBeenCalledTimes(2);
    });
  });

  describe('Submit', () => {
    it.each([
      {
        label: 'a location is missing',
        slots: [{ startDateTime: '2026-04-10T09:00:00', endDateTime: '2026-04-10T09:30:00', location: ' ' }],
        expectedReason: 'interview.slots.create.validation.locationRequired',
      },
      {
        label: 'slots overlap',
        slots: [
          { startDateTime: '2026-04-10T09:00:00', endDateTime: '2026-04-10T09:30:00', location: 'Room 1' },
          { startDateTime: '2026-04-10T09:15:00', endDateTime: '2026-04-10T09:45:00', location: 'Room 1' },
        ],
        expectedReason: 'interview.slots.create.validation.hasConflicts',
      },
    ])('should explain the save button state when $label', ({ slots, expectedReason }) => {
      const date = new Date(2026, 3, 10);
      component.onDateSelect([date]);
      component.updateSlotsForDate(date, slots);

      expect(component.saveDisabledReason()).toBe(expectedReason);
    });

    it('should create slots and emit success', async () => {
      const createdSlots: InterviewSlotDTO[] = [
        {
          id: 'slot-1',
          startDateTime: '2026-04-10T09:00:00',
          endDateTime: '2026-04-10T09:30:00',
          location: 'Room 1',
        },
      ];
      (mockInterviewService.createSlots as ReturnType<typeof vi.fn>).mockReturnValue(of(createdSlots));

      const date = new Date(2026, 3, 10);
      const slots: InterviewSlotDTO[] = [
        {
          startDateTime: '2026-04-10T09:00:00',
          endDateTime: '2026-04-10T09:30:00',
          location: 'Room 1',
        },
      ];
      component.updateSlotsForDate(date, slots);

      const successSpy = vi.spyOn(component.success, 'emit');
      await component.submit();

      expect(mockInterviewService.createSlots).toHaveBeenCalledOnce();
      expect(toastMock.showSuccessKey).toHaveBeenCalledWith('interview.slots.create.success');
      expect(successSpy).toHaveBeenCalledWith(createdSlots);
      expect(component['isSubmitting']()).toBe(false);
    });

    it.each([
      {
        label: 'conflict error on 409',
        error: () => new HttpErrorResponse({ status: 409 }),
        expectedKey: 'interview.slots.create.error.conflict',
      },
      { label: 'generic error on other failures', error: () => new Error('fail'), expectedKey: 'interview.slots.create.error.generic' },
    ])('should show $label', async ({ error, expectedKey }) => {
      (mockInterviewService.createSlots as ReturnType<typeof vi.fn>).mockReturnValue(throwError(error));

      const date = new Date(2026, 3, 10);
      const slots: InterviewSlotDTO[] = [
        {
          startDateTime: '2026-04-10T09:00:00',
          endDateTime: '2026-04-10T09:30:00',
          location: 'Room 1',
        },
      ];
      component.updateSlotsForDate(date, slots);

      await component.submit();

      expect(toastMock.showErrorKey).toHaveBeenCalledWith(expectedKey);
      expect(component['isSubmitting']()).toBe(false);
    });
  });

  describe('Conflict Detection', () => {
    it('should flag an overlap with a slot booked in another process as BOOKED_OTHER_PROCESS', () => {
      const conflictDataWithBookedSlot: ConflictDataDTO = {
        currentProcessId: 'proc-1',
        slots: [
          {
            id: 'existing-1',
            startDateTime: '2026-04-10T09:00:00',
            endDateTime: '2026-04-10T09:30:00',
            interviewProcessId: 'proc-2',
            isBooked: true,
          },
        ],
      };

      component['conflictDataByDate'].set(new Map([['2026-04-10', conflictDataWithBookedSlot]]));

      const slots: InterviewSlotDTO[] = [
        {
          startDateTime: '2026-04-10T09:00:00',
          endDateTime: '2026-04-10T09:30:00',
          location: 'Room 1',
        },
      ];
      component['slotsByDate'].set(new Map([['2026-04-10', slots]]));

      const conflicts = component['serverConflicts']();
      expect(conflicts.size).toBe(1);
      expect(conflicts.values().next().value?.type).toBe('BOOKED_OTHER_PROCESS');
      expect(component['hasConflicts']()).toBe(true);
    });
  });
});
