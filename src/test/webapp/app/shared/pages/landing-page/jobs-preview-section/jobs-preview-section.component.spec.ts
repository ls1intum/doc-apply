import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { vi, describe, it, expect, beforeEach, afterEach } from 'vitest';
import { provideRouter } from '@angular/router';
import { JobsPreviewSectionComponent } from 'app/shared/pages/landing-page/jobs-preview-section/jobs-preview-section.component';
import { JobResourceApi } from 'app/generated/api/job-resource-api';
import { JobFormDTOSubjectAreaEnum } from 'app/generated/model/job-form-dto';
import { JobCardDTOLocationEnum } from 'app/generated/model/job-card-dto';
import { createToastServiceMock, provideToastServiceMock } from 'util/toast-service.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { provideTranslateMock } from 'util/translate.mock';

class JobResourceApiMock {
  getAvailableJobs = vi.fn();
}

describe('JobsPreviewSectionComponent', () => {
  let fixture: ComponentFixture<JobsPreviewSectionComponent>;
  let component: JobsPreviewSectionComponent;
  let api: JobResourceApiMock;
  let mockToast: ReturnType<typeof createToastServiceMock>;

  const mockJob = {
    jobId: 'job1',
    title: 'Job 1',
    subjectArea: JobFormDTOSubjectAreaEnum.ComputerScience,
    location: JobCardDTOLocationEnum.Garching,
    professorName: 'Prof. John',
    workload: 20,
    startDate: '2025-09-01',
    applicationId: undefined,
    contractDuration: 6,
    avatar: '/images/profiles/prof-john.jpg',
    imageUrl: undefined,
  };

  const mockResponse = { content: [mockJob, Object.assign({}, mockJob, { jobId: 'job2' })], totalElements: 2 };

  beforeEach(async () => {
    api = new JobResourceApiMock();
    api.getAvailableJobs.mockReturnValue(of(mockResponse));
    mockToast = createToastServiceMock();

    await TestBed.configureTestingModule({
      imports: [JobsPreviewSectionComponent],
      providers: [
        { provide: JobResourceApi, useValue: api },
        provideToastServiceMock(mockToast),
        provideTranslateMock(),
        provideRouter([]),
        provideFontAwesomeTesting(),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(JobsPreviewSectionComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  afterEach(() => {
    vi.restoreAllMocks();
    fixture?.destroy();
  });

  it('should load jobs on init', () => {
    expect(api.getAvailableJobs).toHaveBeenCalledWith(4, 0, undefined, undefined, undefined, 'startDate', 'DESC');
    expect(component.jobs().length).toBe(2);
  });

  it('should handle error on load and show toast', async () => {
    api.getAvailableJobs.mockReturnValueOnce(throwError(() => new Error('fail')));
    await component.loadJobs();
    expect(component.jobs()).toEqual([]);
    expect(mockToast.showErrorKey).toHaveBeenCalledWith('landingPage.jobsPreview.loadFailed');
  });

  it('should handle missing content and set empty jobs', async () => {
    api.getAvailableJobs.mockReturnValueOnce(of({ totalElements: 0 }));
    await component.loadJobs();
    expect(component.jobs()).toEqual([]);
  });
});
