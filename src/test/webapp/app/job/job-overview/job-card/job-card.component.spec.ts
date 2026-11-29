import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { JobCardComponent } from 'app/job/job-overview/job-card/job-card.component';
import { createTranslateServiceMock, provideTranslateMock, TranslateServiceMock } from 'util/translate.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';

describe('JobCardComponent', () => {
  let fixture: ComponentFixture<JobCardComponent>;
  let component: JobCardComponent;
  let translate: TranslateServiceMock;

  beforeEach(async () => {
    translate = createTranslateServiceMock();
    await TestBed.configureTestingModule({
      imports: [JobCardComponent],
      providers: [provideRouter([]), provideTranslateMock(translate), provideFontAwesomeTesting()],
    }).compileComponents();

    fixture = TestBed.createComponent(JobCardComponent);
    component = fixture.componentInstance;
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it.each([
    { workload: 40, expected: 'jobDetailPage.workload.fullTime', params: undefined },
    { workload: 20, expected: 'jobDetailPage.workload.partTime', params: { percentage: 50 } },
  ])('should format a workload of $workload hours as $expected', ({ workload, expected, params }) => {
    fixture.componentRef.setInput('workload', workload);
    fixture.detectChanges();

    expect(component.formattedWorkload()).toBe(expected);
    if (params) {
      expect(translate.instant).toHaveBeenCalledWith(expected, params);
    }
  });
});
