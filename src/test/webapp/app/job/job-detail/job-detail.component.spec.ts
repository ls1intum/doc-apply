import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { of, throwError } from 'rxjs';
import { TranslateService } from '@ngx-translate/core';

import { JobDetailComponent, JobDetails } from 'app/job/job-detail/job-detail.component';
import { JobDetailDTO, JobDetailDTOStateEnum } from 'app/generated/model/job-detail-dto';
import { JobFormDTO } from 'app/generated/model/job-form-dto';
import { signal } from '@angular/core';
import { ApplicationForApplicantDTOApplicationStateEnum } from 'app/generated/model/application-for-applicant-dto';
import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { provideTranslateMock } from 'util/translate.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { AccountServiceMock, createAccountServiceMock, provideAccountServiceMock } from 'util/account.service.mock';
import { createRouterMock, provideRouterMock, RouterMock } from 'util/router.mock';
import { createToastServiceMock, provideToastServiceMock, ToastServiceMock } from 'util/toast-service.mock';
import { createLocationMock, LocationMock, provideLocationMock } from 'util/location.mock';
import { createJobResourceApiMock, JobResourceApiMock, provideJobResourceApiMock } from 'util/job-resource-api.service.mock';
import {
  createResearchGroupResourceApiMock,
  provideResearchGroupResourceApiMock,
  ResearchGroupResourceApiMock,
} from 'util/research-group-resource-api.service.mock';
import { createActivatedRouteMock, provideActivatedRouteMock } from 'util/activated-route.mock';
import { PdfExportResourceApi } from 'app/generated/api/pdf-export-resource-api';

type JobDetailComponentInternals = {
  loadJobDetailsFromForm(form: JobFormDTO): Promise<void>;
};

describe('JobDetailComponent', () => {
  let fixture: ComponentFixture<JobDetailComponent>;
  let component: JobDetailComponent;
  let translate: TranslateService;

  let mockRouter: RouterMock;
  let mockToastService: ToastServiceMock;
  let location: LocationMock;
  let jobApi: JobResourceApiMock;
  let mockAccountService: AccountServiceMock;
  let researchGroupApi: ResearchGroupResourceApiMock;
  let pdfExportApi: {
    exportJobToPDF: ReturnType<typeof vi.fn>;
    exportJobPreviewToPDF: ReturnType<typeof vi.fn>;
  };

  beforeEach(async () => {
    mockRouter = createRouterMock();
    mockToastService = createToastServiceMock();
    location = createLocationMock();
    jobApi = createJobResourceApiMock();
    mockAccountService = createAccountServiceMock();
    researchGroupApi = createResearchGroupResourceApiMock();
    researchGroupApi.getResourceGroupDetails.mockReturnValue(of({ description: 'RG Desc' }));
    pdfExportApi = {
      exportJobToPDF: vi.fn(),
      exportJobPreviewToPDF: vi.fn(),
    };

    await TestBed.configureTestingModule({
      imports: [JobDetailComponent],
      providers: [
        provideLocationMock(location),
        provideJobResourceApiMock(jobApi),
        provideResearchGroupResourceApiMock(researchGroupApi),
        provideActivatedRouteMock(createActivatedRouteMock({ job_id: 'job123' })),
        { provide: PdfExportResourceApi, useValue: pdfExportApi },
        provideToastServiceMock(mockToastService),
        provideRouterMock(mockRouter),
        provideAccountServiceMock(mockAccountService),
        provideTranslateMock(),
        provideFontAwesomeTesting(),
        provideHttpClient(),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(JobDetailComponent);
    translate = TestBed.inject(TranslateService);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
    vi.clearAllMocks();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('init', () => {
    it('should load the job of the route and mark it as part of the active research group', async () => {
      mockAccountService.user.set({
        id: 'u1',
        name: 'Researcher',
        email: 'r@test.com',
        memberships: [{ researchGroupId: 'rg1', name: 'RG' }],
      });
      mockAccountService.activeResearchGroupId.set('rg1');
      jobApi.getJobDetails.mockReturnValue(
        of({
          title: 'JobTitle',
          state: JobDetailDTOStateEnum.Published,
          supervisingProfessorName: 'ProfX',
          researchGroup: { name: 'RG', researchGroupId: 'rg1' },
          workload: 20,
          createdAt: '2025-01-01',
          lastModifiedAt: '2025-01-02',
        } as JobDetailDTO),
      );

      await component.init();

      expect(jobApi.getJobDetails).toHaveBeenCalledWith('job123');
      expect(component.jobDetails()).toMatchObject({
        title: 'JobTitle',
        supervisingProfessor: 'ProfX',
        researchGroup: 'RG',
        workload: '20',
        jobState: JobDetailDTOStateEnum.Published,
        belongsToResearchGroup: true,
      });
      expect(component.dataLoaded()).toBe(true);
    });

    it('should show the status in an error toast and navigate back when loading fails', async () => {
      jobApi.getJobDetails.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 500, statusText: 'Server Error' })));
      await component.init();
      expect(mockToastService.showError).toHaveBeenCalledWith({ detail: 'Error loading job details: 500' });
      expect(location.back).toHaveBeenCalledOnce();
    });
  });

  describe('Preview', () => {
    it('should load the details from the form instead of the route when preview data is provided', async () => {
      const previewJob: JobFormDTO = { title: 'PreviewJob' } as JobFormDTO;
      const fixture2 = TestBed.createComponent(JobDetailComponent);
      const comp2 = fixture2.componentInstance;
      const loadSpy = vi.spyOn(comp2 as unknown as JobDetailComponentInternals, 'loadJobDetailsFromForm').mockResolvedValue();
      fixture2.componentRef.setInput('previewData', signal(previewJob));
      fixture2.detectChanges();
      await Promise.resolve();
      expect(loadSpy).toHaveBeenCalledWith(previewJob);
      expect(jobApi.getJobDetails).not.toHaveBeenCalled();
    });

    it('should map the form as a draft with the research group details', async () => {
      researchGroupApi.getResourceGroupDetails.mockReturnValue(of({ description: 'RG Desc', email: 'x@test.de', city: 'X' }));
      const form: JobFormDTO = { title: 'FormJob', jobDescriptionEN: 'Desc', jobDescriptionDE: 'Desc' } as JobFormDTO;

      await (component as unknown as JobDetailComponentInternals).loadJobDetailsFromForm(form);

      expect(component.jobDetails()).toMatchObject({
        title: 'FormJob',
        jobState: JobDetailDTOStateEnum.Draft,
        researchGroupDescription: 'RG Desc',
        researchGroupEmail: 'x@test.de',
        researchGroupCity: 'X',
      });
      expect(component.dataLoaded()).toBe(true);
    });

    it('should show an error toast when the research group details cannot be loaded', async () => {
      researchGroupApi.getResourceGroupDetails.mockReturnValue(throwError(() => new Error('RG error')));
      await (component as unknown as JobDetailComponentInternals).loadJobDetailsFromForm({ title: 'FormJob' } as JobFormDTO);
      expect(mockToastService.showError).toHaveBeenCalledOnce();
      expect(component.dataLoaded()).toBe(true);
    });
  });

  describe('Job state operations', () => {
    it('should close the job and navigate back', async () => {
      jobApi.changeJobState.mockReturnValue(of({}));
      await component.onCloseJob();
      expect(jobApi.changeJobState).toHaveBeenCalledWith('job123', JobDetailDTOStateEnum.Closed);
      expect(mockToastService.showSuccess).toHaveBeenCalledOnce();
      expect(location.back).toHaveBeenCalledOnce();
    });

    it('should delete the job and navigate back', async () => {
      jobApi.deleteJob.mockReturnValue(of({}));
      await component.onDeleteJob();
      expect(jobApi.deleteJob).toHaveBeenCalledWith('job123');
      expect(mockToastService.showSuccess).toHaveBeenCalledOnce();
      expect(location.back).toHaveBeenCalledOnce();
    });

    it('should show an error toast and stay on the page when closing fails', async () => {
      jobApi.changeJobState.mockReturnValue(throwError(() => new Error('fail')));
      await component.onCloseJob();
      expect(mockToastService.showError).toHaveBeenCalledWith({ detail: 'Error closing job: fail' });
      expect(location.back).not.toHaveBeenCalled();
    });
  });

  describe('primaryActionButton', () => {
    it.each<{ name: string; details: JobDetails; route: unknown[] }>([
      {
        name: 'apply when there is no application',
        details: { belongsToResearchGroup: false, applicationState: undefined } as JobDetails,
        route: [['/application/form'], { queryParams: { job: 'job123' } }],
      },
      {
        name: 'edit the application when it is SAVED',
        details: {
          belongsToResearchGroup: false,
          applicationState: ApplicationForApplicantDTOApplicationStateEnum.Saved,
          applicationId: 'app42',
        } as JobDetails,
        route: [['/application/form'], { queryParams: { job: 'job123', application: 'app42' } }],
      },
      {
        name: 'view the application when it is SENT',
        details: {
          belongsToResearchGroup: false,
          applicationState: ApplicationForApplicantDTOApplicationStateEnum.Sent,
          applicationId: 'app88',
        } as JobDetails,
        route: [['/application/detail/app88']],
      },
      {
        name: 'edit a DRAFT job of the research group',
        details: { belongsToResearchGroup: true, jobState: JobDetailDTOStateEnum.Draft } as JobDetails,
        route: [['/job/edit/job123']],
      },
    ])('should $name', ({ details, route }) => {
      component.jobId.set('job123');
      component.jobDetails.set(details);

      component.primaryActionButton()?.onClick();

      expect(mockRouter.navigate).toHaveBeenCalledExactlyOnceWith(...route);
    });

    it('should open the close dialog for a PUBLISHED job the professor owns', () => {
      vi.spyOn(component, 'isProfessorOrEmployee').mockReturnValue(true);
      component.jobDetails.set({ belongsToResearchGroup: true, jobState: JobDetailDTOStateEnum.Published } as JobDetails);
      component.primaryActionButton()?.onClick();
      expect(component.showCloseDialog()).toBe(true);
    });

    it.each([
      ['a PUBLISHED job of another group', { belongsToResearchGroup: false, jobState: JobDetailDTOStateEnum.Published } as JobDetails],
      ['a CLOSED owned job', { belongsToResearchGroup: true, jobState: JobDetailDTOStateEnum.Closed } as JobDetails],
    ])('should show no primary action to a professor for %s', (_name, details) => {
      vi.spyOn(component, 'isProfessorOrEmployee').mockReturnValue(true);
      component.jobDetails.set(details);
      expect(component.primaryActionButton()).toBeNull();
    });

    it('should show no primary action in the preview', () => {
      fixture.componentRef.setInput('previewData', signal({ title: 'Preview job' } as JobFormDTO));
      component.jobDetails.set({ belongsToResearchGroup: false, applicationState: undefined } as JobDetails);
      expect(component.primaryActionButton()).toBeNull();
    });
  });

  it('should open the delete dialog from the menu of a DRAFT job of the research group', () => {
    component.jobDetails.set({ belongsToResearchGroup: true, jobState: JobDetailDTOStateEnum.Draft } as JobDetails);
    const deleteItem = component.menuItems().find(item => item.label === component.deleteButtonLabel);
    deleteItem?.command?.();
    expect(component.showDeleteDialog()).toBe(true);
  });

  it.each([
    [JobDetailDTOStateEnum.Draft, 'jobState.draft', 'neutral'],
    ['UNKNOWN_STATE', 'jobState.unknown', 'info'],
  ])('should show state %s as %s with colour %s', (jobState, text, color) => {
    component.jobDetails.set({ jobState } as unknown as JobDetails);
    expect(component.jobStateText()).toBe(text);
    expect(component.jobStateColor()).toBe(color);
  });

  it.each([
    [undefined, false],
    ['<p><br></p>', false],
    ['<p>Hello</p>', true],
  ])('should treat research group description %j as present: %s', (desc, expected) => {
    component.jobDetails.set({ researchGroupDescription: desc } as JobDetails);
    expect(component.hasResearchGroupDescription()).toBe(expected);
  });

  it.each([
    ['en', { jobDescriptionEN: '<p>English</p>', jobDescriptionDE: '<p>Deutsch</p>' }, '<p>English</p>'],
    ['de', { jobDescriptionEN: '<p>English</p>', jobDescriptionDE: '<p>Deutsch</p>' }, '<p>Deutsch</p>'],
    ['en', { jobDescriptionEN: '   ', jobDescriptionDE: '<p>Deutsch Fallback</p>' }, '<p>Deutsch Fallback</p>'],
  ])('should show the description for language %s as %j', (lang, job, expected) => {
    translate.use(lang);
    component.jobDetails.set(job as JobDetails);
    expect(component.jobDescriptionForCurrentLang()).toBe(expected);
  });

  describe('PDF Download', () => {
    /**
     * Builds a PDF export response with the given Content-Disposition header.
     *
     * @param disposition the Content-Disposition header value
     * @returns the fake HTTP response
     */
    function makePdfResponse(disposition: string) {
      return {
        headers: { get: vi.fn().mockReturnValue(disposition) },
        body: new Blob(['pdf content'], { type: 'application/pdf' }),
      };
    }

    it('should export the saved job', async () => {
      pdfExportApi.exportJobToPDF.mockReturnValue(of(makePdfResponse('attachment; filename="test.pdf"')));
      component.jobId.set('job123');
      await component.onDownloadPDF();
      expect(pdfExportApi.exportJobToPDF).toHaveBeenCalledWith('job123', expect.any(Object));
    });

    it('should export the previewed form instead of the saved job', async () => {
      const preview = { title: 'Preview', supervisingProfessor: 'u1' } as JobFormDTO;
      pdfExportApi.exportJobPreviewToPDF.mockReturnValue(of(makePdfResponse('attachment; filename="preview.pdf"')));
      fixture.componentRef.setInput('previewData', signal(preview));
      await component.onDownloadPDF();
      expect(pdfExportApi.exportJobPreviewToPDF).toHaveBeenCalledWith(expect.objectContaining({ job: preview }));
      expect(pdfExportApi.exportJobToPDF).not.toHaveBeenCalled();
    });

    it.each([
      ['the preview form data is missing', () => fixture.componentRef.setInput('previewData', signal(undefined))],
      [
        'the export fails',
        () => {
          pdfExportApi.exportJobToPDF.mockReturnValue(throwError(() => new Error('PDF error')));
          component.jobId.set('job123');
        },
      ],
    ])('should show an error toast when %s', async (_label, setup) => {
      setup();
      await component.onDownloadPDF();
      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('pdf.couldNotGeneratePdf');
    });
  });
});
