import { ComponentFixture, TestBed } from '@angular/core/testing';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { of, throwError } from 'rxjs';

import { SlotsSectionComponent } from 'app/interview/interview-process-detail/slots-section/slots-section.component';
import { InterviewResourceApi } from 'app/generated/api/interview-resource-api';
import { EmailTemplateResourceApi } from 'app/generated/api/email-template-resource-api';
import { InterviewSlotDTO } from 'app/generated/model/interview-slot-dto';
import { IntervieweeDTOStateEnum } from 'app/generated/model/interviewee-dto';
import { provideTranslateMock } from 'util/translate.mock';
import { provideToastServiceMock, createToastServiceMock, ToastServiceMock } from 'util/toast-service.mock';
import { provideBreakpointObserverMock } from 'util/breakpoint-observer.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';

const futureSlot: InterviewSlotDTO = {
  id: 'slot-1',
  interviewProcessId: 'process-1',
  startDateTime: '2027-06-15T09:00:00',
  endDateTime: '2027-06-15T10:00:00',
  location: 'Room 101',
  isBooked: false,
};

const bookedFutureSlot: InterviewSlotDTO = {
  id: 'slot-2',
  interviewProcessId: 'process-1',
  startDateTime: '2027-06-15T11:00:00',
  endDateTime: '2027-06-15T12:00:00',
  location: 'Room 202',
  isBooked: true,
  interviewee: {
    id: 'iee-1',
    firstName: 'Jane',
    lastName: 'Doe',
    email: 'jane@example.com',
    state: IntervieweeDTOStateEnum.Scheduled,
  },
};

describe('SlotsSectionComponent', () => {
  let fixture: ComponentFixture<SlotsSectionComponent>;
  let component: SlotsSectionComponent;
  let mockInterviewService: Partial<InterviewResourceApi>;
  let mockEmailTemplateService: Partial<EmailTemplateResourceApi>;
  let toastMock: ToastServiceMock;

  beforeEach(async () => {
    mockInterviewService = {
      getSlotsByProcessId: vi.fn().mockReturnValue(of({ content: [], totalElements: 0 })),
      deleteSlot: vi.fn().mockReturnValue(of(undefined)),
      updateSlotLocation: vi.fn().mockReturnValue(of(undefined)),
      cancelInterview: vi.fn().mockReturnValue(of(undefined)),
    };
    mockEmailTemplateService = {
      getTemplates: vi.fn().mockReturnValue(of({ content: [] })),
    };
    toastMock = createToastServiceMock();

    await TestBed.configureTestingModule({
      imports: [SlotsSectionComponent],
      providers: [
        provideTranslateMock(),
        provideToastServiceMock(toastMock),
        provideBreakpointObserverMock(),
        provideFontAwesomeTesting(),
        { provide: InterviewResourceApi, useValue: mockInterviewService },
        { provide: EmailTemplateResourceApi, useValue: mockEmailTemplateService },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(SlotsSectionComponent);
    component = fixture.componentInstance;
    fixture.componentRef.setInput('processId', 'proc-1');
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('Save Slot Location', () => {
    it('should save location and show success toast', async () => {
      fixture.detectChanges();
      component.selectedSlotForEdit.set(futureSlot);
      component.editLocation.set('New Room');

      await component.saveSlotLocation();

      expect(mockInterviewService.updateSlotLocation).toHaveBeenCalledOnce();
      expect(mockInterviewService.updateSlotLocation).toHaveBeenCalledWith('slot-1', { location: 'New Room' });
      expect(toastMock.showSuccessKey).toHaveBeenCalledWith('interview.slots.edit.success');
    });

    it('should not save when location is empty', async () => {
      fixture.detectChanges();
      component.selectedSlotForEdit.set(futureSlot);
      component.editLocation.set('   ');

      await component.saveSlotLocation();

      expect(mockInterviewService.updateSlotLocation).not.toHaveBeenCalled();
    });
  });

  describe('Delete Slot', () => {
    it('should delete slot and show success toast', async () => {
      fixture.detectChanges();

      await component.onDeleteSlot(futureSlot);

      expect(mockInterviewService.deleteSlot).toHaveBeenCalledOnce();
      expect(mockInterviewService.deleteSlot).toHaveBeenCalledWith('slot-1');
      expect(toastMock.showSuccessKey).toHaveBeenCalledWith('interview.slots.delete.success');
    });

    it.each([
      { status: 400, expectedKey: 'interview.slots.delete.errorBooked' },
      { status: 500, expectedKey: 'interview.slots.delete.error' },
    ])('should show $expectedKey on $status error', async ({ status, expectedKey }) => {
      (mockInterviewService.deleteSlot as ReturnType<typeof vi.fn>).mockReturnValue(throwError(() => ({ status })));

      fixture.detectChanges();

      await component.onDeleteSlot(futureSlot);

      expect(toastMock.showErrorKey).toHaveBeenCalledWith(expectedKey);
    });
  });

  describe('Cancel Interview', () => {
    it('should cancel interview and emit slotAssigned', async () => {
      fixture.detectChanges();
      component.selectedSlotForCancel.set(bookedFutureSlot);
      const slotAssignedSpy = vi.spyOn(component.slotAssigned, 'emit');

      await component.onCancelInterviewConfirm({ deleteSlot: false, sendReinvite: true });

      expect(mockInterviewService.cancelInterview).toHaveBeenCalledOnce();
      expect(mockInterviewService.cancelInterview).toHaveBeenCalledWith('proc-1', 'slot-2', {
        deleteSlot: false,
        sendReinvite: true,
      });
      expect(toastMock.showSuccessKey).toHaveBeenCalledWith('interview.slots.cancelInterview.success');
      expect(slotAssignedSpy).toHaveBeenCalledOnce();
      expect(component.showCancelModal()).toBe(false);
    });
  });

  describe('Applicant Assigned', () => {
    it('should update slot in futureSlots and emit slotAssigned', () => {
      fixture.detectChanges();
      component.futureSlots.set([futureSlot]);

      const updatedSlot: InterviewSlotDTO = {
        id: 'slot-1',
        interviewProcessId: 'process-1',
        startDateTime: '2027-06-15T09:00:00',
        endDateTime: '2027-06-15T10:00:00',
        location: 'Room 101',
        isBooked: true,
        interviewee: {
          id: 'iee-new',
          firstName: 'New',
          lastName: 'Person',
          email: 'new@example.com',
          state: IntervieweeDTOStateEnum.Scheduled,
        },
      };

      const slotAssignedSpy = vi.spyOn(component.slotAssigned, 'emit');
      component.onApplicantAssigned(updatedSlot);

      expect(component.futureSlots()[0].isBooked).toBe(true);
      expect(slotAssignedSpy).toHaveBeenCalledOnce();
    });
  });

  it.each([
    {
      description: 'no slots created',
      initialized: true,
      hasAnySlots: false,
      futureSlots: [] as InterviewSlotDTO[],
      expected: 'interview.slots.emptyState.noSlotsCreated',
    },
    {
      description: 'no slots in current month',
      initialized: true,
      hasAnySlots: true,
      futureSlots: [] as InterviewSlotDTO[],
      expected: 'interview.slots.emptyState.noSlotsInMonth',
    },
    {
      description: 'slots exist in current month',
      initialized: true,
      hasAnySlots: true,
      futureSlots: [futureSlot],
      expected: undefined,
    },
  ])('should compute emptyStateMessage when $description', ({ initialized, hasAnySlots, futureSlots: fs, expected }) => {
    fixture.detectChanges();
    component.initialized.set(initialized);
    component.hasAnySlots.set(hasAnySlots);
    component.futureSlots.set(fs);
    component.pastSlots.set([]);

    expect(component.emptyStateMessage()).toBe(expected);
  });

  it.each([
    { description: 'invited exceeds unbooked', initialized: true, invitedCount: 5, unbookedCount: 2, expected: true },
    { description: 'enough slots available', initialized: true, invitedCount: 2, unbookedCount: 5, expected: false },
  ])('should compute notEnoughSlots=$expected when $description', ({ initialized, invitedCount, unbookedCount, expected }) => {
    fixture.detectChanges();
    component.initialized.set(initialized);
    fixture.componentRef.setInput('invitedCount', invitedCount);
    component.globalFutureUnbookedCount.set(unbookedCount);

    expect(component.notEnoughSlots()).toBe(expected);
  });
});
