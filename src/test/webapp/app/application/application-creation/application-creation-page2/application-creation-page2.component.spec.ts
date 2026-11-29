import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, it, expect, beforeEach } from 'vitest';
import { provideTranslateMock } from 'util/translate.mock';
import ApplicationCreationPage2Component, {
  ApplicationCreationPage2Data,
  getPage2FromApplication,
} from '../../../../../../main/webapp/app/application/application-creation/application-creation-page2/application-creation-page2.component';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { DocumentInformationHolderDTO } from 'app/generated/model/document-information-holder-dto';
import { provideHttpClient as provideHttpClientMock } from '@angular/common/http';
import {
  ApplicationForApplicantDTO,
  ApplicationForApplicantDTOApplicationStateEnum,
} from 'app/generated/model/application-for-applicant-dto';
import { JobFormDTOLocationEnum, JobFormDTOSubjectAreaEnum } from 'app/generated/model/job-form-dto';
import { provideToastServiceMock } from 'util/toast-service.mock';
import { provideAccountServiceMock } from 'util/account.service.mock';
import { createDialogServiceMock, DialogServiceMock, provideDialogServiceMock } from '../../../../util/dialog.service.mock';
import { createDialogRefMock } from 'util/dialog-ref.mock';
import { firstValueFrom } from 'rxjs';
import { outputToObservable } from '@angular/core/rxjs-interop';
import { By } from '@angular/platform-browser';
import { DegreeDocumentSectionComponent } from 'app/shared/components/molecules/degree-document-section/degree-document-section.component';

const DEFAULT_PAGE2_FORM_DATA: ApplicationCreationPage2Data = {
  bachelorDegreeName: '',
  bachelorDegreeUniversity: '',
  bachelorGrade: '',
  bachelorGradeLowerLimit: '',
  bachelorGradeUpperLimit: '',
  masterDegreeName: '',
  masterDegreeUniversity: '',
  masterGrade: '',
  masterGradeLowerLimit: '',
  masterGradeUpperLimit: '',
};

const VALID_PAGE2_FORM_DATA: ApplicationCreationPage2Data = {
  bachelorDegreeName: 'BSc',
  bachelorDegreeUniversity: 'Uni',
  bachelorGrade: '2.5',
  bachelorGradeLowerLimit: '1.0',
  bachelorGradeUpperLimit: '4.0',
  masterDegreeName: 'MSc',
  masterDegreeUniversity: 'Uni',
  masterGrade: '2.7',
  masterGradeLowerLimit: '1.0',
  masterGradeUpperLimit: '4.0',
};

function createApplicationPage2Fixture(
  inputs?: Partial<{
    data: Partial<ApplicationCreationPage2Data>;
    applicationIdForDocuments: string;
    documentIdsBachelorTranscript: DocumentInformationHolderDTO[];
    documentIdsMasterTranscript: DocumentInformationHolderDTO[];
  }>,
) {
  const fixture = TestBed.createComponent(ApplicationCreationPage2Component);
  const componentRef = fixture.componentRef;
  if (inputs) {
    if (inputs.applicationIdForDocuments !== undefined) {
      componentRef.setInput('applicationIdForDocuments', inputs.applicationIdForDocuments);
    }
    if (inputs.documentIdsBachelorTranscript !== undefined) {
      componentRef.setInput('documentIdsBachelorTranscript', inputs.documentIdsBachelorTranscript);
    }
    if (inputs.documentIdsMasterTranscript !== undefined) {
      componentRef.setInput('documentIdsMasterTranscript', inputs.documentIdsMasterTranscript);
    }
    componentRef.setInput('data', Object.assign({}, DEFAULT_PAGE2_FORM_DATA, inputs ? (inputs.data ?? {}) : {}));
  }
  fixture.detectChanges();

  return { fixture, componentRef, componentInstance: fixture.componentInstance };
}

describe('ApplicationPage2Component', () => {
  let mockDialogService: DialogServiceMock;
  beforeEach(async () => {
    mockDialogService = createDialogServiceMock();
    await TestBed.configureTestingModule({
      imports: [ApplicationCreationPage2Component],
      providers: [
        provideHttpClientMock(),
        provideRouter([]),
        provideTranslateMock(),
        provideFontAwesomeTesting(),
        provideToastServiceMock(),
        provideAccountServiceMock(),
        provideDialogServiceMock(mockDialogService),
      ],
    }).compileComponents();
  });

  it('should still propagate extracted degree values into data while the section is mid-extraction', async () => {
    const { fixture, componentInstance } = createApplicationPage2Fixture({
      applicationIdForDocuments: '12345',
      data: DEFAULT_PAGE2_FORM_DATA,
    });
    await new Promise(resolve => setTimeout(resolve, 150));
    fixture.detectChanges();

    const section = fixture.debugElement.query(By.directive(DegreeDocumentSectionComponent))
      .componentInstance as DegreeDocumentSectionComponent;
    section.isAiExtracting.set(true);
    fixture.detectChanges();

    componentInstance.onAiDataExtracted({ education: { bachelorDegreeName: 'BSc Repro', masterDegreeName: 'MSc Repro' } });
    await new Promise(resolve => setTimeout(resolve, 150));
    fixture.detectChanges();

    expect(componentInstance.data()?.bachelorDegreeName).toBe('BSc Repro');
    expect(componentInstance.data()?.masterDegreeName).toBe('MSc Repro');
  });

  it('should show warning text when grade is unusual', async () => {
    const { componentInstance, fixture } = createApplicationPage2Fixture();
    await new Promise(resolve => setTimeout(resolve, 150));
    fixture.detectChanges();

    componentInstance.page2Form.controls.bachelorGrade.setValue('#');
    componentInstance.page2Form.controls.masterGrade.setValue('#');
    await new Promise(resolve => setTimeout(resolve, 600));
    fixture.detectChanges();

    expect(componentInstance.warningTextBachelorGrade()).not.toBe('');
    expect(componentInstance.warningTextMasterGrade()).not.toBe('');
  });

  describe('Document Validation', () => {
    it.each([
      { expected: true, bachelorDocs: [{ id: 'b-1', size: 1 }], masterDocs: [{ id: 'm-1', size: 1 }] },
      { expected: false, bachelorDocs: [], masterDocs: [] },
    ])('should emit valid=$expected when transcripts present=$expected', async ({ expected, bachelorDocs, masterDocs }) => {
      const { componentInstance, fixture } = createApplicationPage2Fixture({
        data: VALID_PAGE2_FORM_DATA,
        documentIdsBachelorTranscript: bachelorDocs,
        documentIdsMasterTranscript: masterDocs,
      });

      const validPromise = firstValueFrom(outputToObservable(componentInstance.valid));
      fixture.detectChanges();
      await new Promise(resolve => setTimeout(resolve, 200));

      expect(await validPromise).toBe(expected);
    });
  });

  describe('getPage2FromApplication', () => {
    const application: ApplicationForApplicantDTO = {
      applicant: {
        bachelorDegreeName: 'BSc CS',
        bachelorUniversity: 'Test University',
        bachelorGradeUpperLimit: '4.0',
        bachelorGradeLowerLimit: '1.0',
        bachelorGrade: '3.5',
        masterDegreeName: 'MSc AI',
        masterUniversity: 'Test University',
        masterGradeUpperLimit: '4.0',
        masterGradeLowerLimit: '1.0',
        masterGrade: '3.8',
        user: {},
      },
      job: {
        jobId: 'id-123',
        location: JobFormDTOLocationEnum.Garching,
        professorName: 'Pr. Test',
        title: 'Job title',
        subjectArea: JobFormDTOSubjectAreaEnum.ComputerScience,
      },
      applicationState: ApplicationForApplicantDTOApplicationStateEnum.Saved,
    };

    it('should map all applicant fields when present', () => {
      expect(getPage2FromApplication(application)).toEqual({
        bachelorDegreeName: 'BSc CS',
        bachelorDegreeUniversity: 'Test University',
        bachelorGradeUpperLimit: '4.0',
        bachelorGradeLowerLimit: '1.0',
        bachelorGrade: '3.5',
        masterDegreeName: 'MSc AI',
        masterDegreeUniversity: 'Test University',
        masterGradeUpperLimit: '4.0',
        masterGradeLowerLimit: '1.0',
        masterGrade: '3.8',
      });
    });

    it('should return defaults when applicant is undefined', () => {
      expect(getPage2FromApplication(Object.assign({}, application, { applicant: undefined }))).toEqual(DEFAULT_PAGE2_FORM_DATA);
    });
  });

  describe('onChangeGradingScale', () => {
    it.each(['bachelor', 'master'] as const)('should open dialog with correct data for %s', async gradeType => {
      const { componentInstance, fixture } = createApplicationPage2Fixture({ data: VALID_PAGE2_FORM_DATA });
      await new Promise(resolve => setTimeout(resolve, 150));
      fixture.detectChanges();

      const dialogRef = createDialogRefMock();
      mockDialogService.open.mockReturnValue(dialogRef);

      componentInstance.onChangeGradingScale(gradeType);

      const expectedData =
        gradeType === 'bachelor'
          ? {
              currentGrade: VALID_PAGE2_FORM_DATA.bachelorGrade,
              currentUpperLimit: VALID_PAGE2_FORM_DATA.bachelorGradeUpperLimit,
              currentLowerLimit: VALID_PAGE2_FORM_DATA.bachelorGradeLowerLimit,
            }
          : {
              currentGrade: VALID_PAGE2_FORM_DATA.masterGrade,
              currentUpperLimit: VALID_PAGE2_FORM_DATA.masterGradeUpperLimit,
              currentLowerLimit: VALID_PAGE2_FORM_DATA.masterGradeLowerLimit,
            };

      expect(mockDialogService.open).toHaveBeenCalledOnce();
      expect(mockDialogService.open).toHaveBeenCalledWith(
        expect.anything(),
        expect.objectContaining({ data: expect.objectContaining(expectedData) }),
      );
    });

    it.each(['bachelor', 'master'] as const)('should update %s limits and set manuallySet flag on dialog result', async gradeType => {
      const { componentInstance, fixture } = createApplicationPage2Fixture();
      fixture.detectChanges();

      const dialogRef = createDialogRefMock();
      mockDialogService.open.mockReturnValue(dialogRef);

      const pending = componentInstance.onChangeGradingScale(gradeType);
      dialogRef.closed.next({ upperLimit: '5.0', lowerLimit: '1.0' });
      await pending;
      fixture.detectChanges();

      const upperKey = `${gradeType}GradeUpperLimit`;
      const lowerKey = `${gradeType}GradeLowerLimit`;
      const limitsKey: 'bachelorGradeLimits' | 'masterGradeLimits' = gradeType === 'bachelor' ? 'bachelorGradeLimits' : 'masterGradeLimits';
      const manuallyKey: 'bachelorLimitsManuallySet' | 'masterLimitsManuallySet' =
        gradeType === 'bachelor' ? 'bachelorLimitsManuallySet' : 'masterLimitsManuallySet';
      expect(componentInstance.page2Form.get(upperKey)?.value).toBe('5.0');
      expect(componentInstance.page2Form.get(lowerKey)?.value).toBe('1.0');
      expect(componentInstance[limitsKey]()).toEqual({ upperLimit: '5.0', lowerLimit: '1.0' });
      expect(componentInstance[manuallyKey]()).toBe(true);
    });

    it('should not update limits when dialog closes without result', async () => {
      const { componentInstance, fixture } = createApplicationPage2Fixture({ data: { bachelorGrade: '2.5' } });
      await new Promise(resolve => setTimeout(resolve, 150));
      fixture.detectChanges();

      const dialogRef = createDialogRefMock();
      mockDialogService.open.mockReturnValue(dialogRef);

      componentInstance.onChangeGradingScale('bachelor');
      const limitsBefore = componentInstance.bachelorGradeLimits();

      dialogRef.closed.next(undefined);
      fixture.detectChanges();

      expect(componentInstance.bachelorGradeLimits()).toEqual(limitsBefore);
      expect(componentInstance.bachelorLimitsManuallySet()).toBe(false);
    });
  });

  describe('initializeFormEffect — limit back-fill from AI-extracted grades', () => {
    it('should populate the limits when a grade is set but the limits are empty', () => {
      const { componentInstance } = createApplicationPage2Fixture({
        data: {
          bachelorDegreeName: 'CS',
          bachelorDegreeUniversity: 'TUM',
          bachelorGrade: '1.5',
          bachelorGradeUpperLimit: '',
          bachelorGradeLowerLimit: '',
        },
      });
      expect(componentInstance.page2Form.get('bachelorGradeUpperLimit')?.value).toBe('1.0');
      expect(componentInstance.page2Form.get('bachelorGradeLowerLimit')?.value).toBe('4.0');
    });

    it('should not overwrite existing limits', () => {
      const { componentInstance } = createApplicationPage2Fixture({
        data: {
          bachelorDegreeName: 'CS',
          bachelorDegreeUniversity: 'TUM',
          bachelorGrade: '1.5',
          bachelorGradeUpperLimit: '6.0',
          bachelorGradeLowerLimit: '4.0',
        },
      });
      expect(componentInstance.page2Form.get('bachelorGradeUpperLimit')?.value).toBe('6.0');
      expect(componentInstance.page2Form.get('bachelorGradeLowerLimit')?.value).toBe('4.0');
    });
  });
});
