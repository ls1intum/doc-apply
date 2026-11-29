import { ComponentFixture, TestBed } from '@angular/core/testing';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';

import { InterviewProcessCardComponent } from 'app/interview/interview-processes-overview/interview-process-card/interview-process-card.component';
import { InterviewOverviewDTO } from 'app/generated/model/interview-overview-dto';
import { JobDetailDTOStateEnum } from 'app/generated/model/job-detail-dto';
import { provideTranslateMock } from 'util/translate.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';

const activeProcess: InterviewOverviewDTO = {
  jobId: 'job-1',
  processId: 'process-1',
  jobTitle: 'Software Engineer',
  jobState: JobDetailDTOStateEnum.Published,
  isClosed: false,
  totalSlots: 10,
  totalInterviews: 5,
  scheduledCount: 3,
  completedCount: 1,
  invitedCount: 4,
  uncontactedCount: 2,
};

describe('InterviewProcessCardComponent', () => {
  let fixture: ComponentFixture<InterviewProcessCardComponent>;
  let component: InterviewProcessCardComponent;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [InterviewProcessCardComponent],
      providers: [provideTranslateMock(), provideFontAwesomeTesting()],
    }).compileComponents();

    fixture = TestBed.createComponent(InterviewProcessCardComponent);
    component = fixture.componentInstance;
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('Warning Message', () => {
    it.each([{ description: 'invited count <= total slots', process: activeProcess, expected: undefined }])(
      'should return undefined when $description',
      ({ process, expected }) => {
        fixture.componentRef.setInput('process', process);
        fixture.detectChanges();
        expect(component.warningMessage()).toBe(expected);
      },
    );

    it.each([
      { invitedCount: 1, totalSlots: 0, expectedKey: 'interview.warning.zeroSlotsSingular' },
      { invitedCount: 3, totalSlots: 0, expectedKey: 'interview.warning.zeroSlots' },
      { invitedCount: 5, totalSlots: 2, expectedKey: 'interview.warning.notEnoughSlots' },
    ])(
      'should return $expectedKey when invitedCount=$invitedCount and totalSlots=$totalSlots',
      ({ invitedCount, totalSlots, expectedKey }) => {
        const process: InterviewOverviewDTO = {
          jobId: 'job-warn',
          processId: 'process-warn',
          jobTitle: 'Designer',
          jobState: JobDetailDTOStateEnum.Published,
          isClosed: false,
          totalSlots,
          totalInterviews: 0,
          scheduledCount: 0,
          completedCount: 0,
          invitedCount,
          uncontactedCount: 0,
        };
        fixture.componentRef.setInput('process', process);
        fixture.detectChanges();

        expect(component.warningMessage()).toBe(expectedKey);
      },
    );
  });
});
