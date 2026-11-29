import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, RouterLink } from '@angular/router';
import { By } from '@angular/platform-browser';
import { TranslateService } from '@ngx-translate/core';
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

  it('should point the card link to the job detail page', () => {
    fixture.componentRef.setInput('jobId', 'abc-123');
    fixture.detectChanges();

    const link = fixture.debugElement.query(By.directive(RouterLink));
    const routerLinkInstance = link.injector.get(RouterLink);

    expect(routerLinkInstance.href).toBe('/job/detail/abc-123');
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

  it('should not format a workload when none is set', () => {
    fixture.detectChanges();

    expect(component.formattedWorkload()).toBeUndefined();
  });
});
