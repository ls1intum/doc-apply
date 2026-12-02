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
  noBachelorDegree: false,
  noMasterDegree: false,
  degreeStatusExplanation: '',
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
  noBachelorDegree: false,
  noMasterDegree: false,
  degreeStatusExplanation: '',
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

  describe('Degree status', () => {
    const waitForFormUpdate = async (fixture: { detectChanges: () => void }): Promise<void> => {
      fixture.detectChanges();
      await new Promise(resolve => setTimeout(resolve, 150));
      fixture.detectChanges();
    };

    it('should disable a ticked degree, keep its values and ask for the explanation instead', async () => {
      const { componentInstance, fixture } = createApplicationPage2Fixture({
        data: VALID_PAGE2_FORM_DATA,
        documentIdsBachelorTranscript: [{ id: 'b-1', size: 1 }],
      });
      const missingFields: string[][] = [];
      componentInstance.missingFields.subscribe(fields => missingFields.push(fields));

      componentInstance.page2Form.controls.noMasterDegree.setValue(true);
      await waitForFormUpdate(fixture);

      const controls = componentInstance.page2Form.controls;
      expect(controls.masterDegreeName.disabled).toBe(true);
      expect(controls.masterDegreeUniversity.disabled).toBe(true);
      expect(controls.masterGrade.disabled).toBe(true);
      expect(controls.bachelorDegreeName.enabled).toBe(true);
      expect(componentInstance.page2Form.getRawValue().masterDegreeName).toBe('MSc');
      expect(componentInstance.masterDocsValid()).toBe(true);
      expect(missingFields.at(-1)).toEqual(['entity.detail_card.degreeStatusExplanation']);
      expect(fixture.nativeElement.querySelector('jhi-text-area')).not.toBeNull();
    });

    it.each([
      { label: 'no', explanation: '', expected: false },
      { label: 'a too long', explanation: 'a'.repeat(1001), expected: false },
      { label: 'an', explanation: 'Writing my Master thesis', expected: true },
    ])('should emit valid=$expected for a ticked degree with $label explanation', async ({ explanation, expected }) => {
      const { componentInstance, fixture } = createApplicationPage2Fixture({
        data: VALID_PAGE2_FORM_DATA,
        documentIdsBachelorTranscript: [{ id: 'b-1', size: 1 }],
      });
      const validValues: boolean[] = [];
      componentInstance.valid.subscribe(valid => validValues.push(valid));

      componentInstance.page2Form.controls.noMasterDegree.setValue(true);
      await waitForFormUpdate(fixture);
      componentInstance.page2Form.controls.degreeStatusExplanation.setValue(explanation);
      await waitForFormUpdate(fixture);

      expect(validValues.at(-1)).toBe(expected);
      expect(componentInstance.data()?.degreeStatusExplanation).toBe(explanation);
    });

    it('should make the degree required again and drop the explanation from the check when the box is unticked', async () => {
      const { componentInstance, fixture } = createApplicationPage2Fixture({
        data: Object.assign({}, VALID_PAGE2_FORM_DATA, { noBachelorDegree: true }),
        documentIdsMasterTranscript: [{ id: 'm-1', size: 1 }],
      });
      await waitForFormUpdate(fixture);
      expect(componentInstance.page2Form.controls.bachelorDegreeName.disabled).toBe(true);

      const missingFields: string[][] = [];
      componentInstance.missingFields.subscribe(fields => missingFields.push(fields));
      componentInstance.page2Form.controls.noBachelorDegree.setValue(false);
      await waitForFormUpdate(fixture);

      expect(componentInstance.page2Form.controls.bachelorDegreeName.enabled).toBe(true);
      expect(componentInstance.page2Form.controls.degreeStatusExplanation.disabled).toBe(true);
      expect(missingFields.at(-1)).toEqual(['entity.applicationPage2.label.bachelorCertificate']);
    });

    it('should not fill a ticked degree from the certificate extraction', async () => {
      const { componentInstance, fixture } = createApplicationPage2Fixture({ data: DEFAULT_PAGE2_FORM_DATA });
      componentInstance.page2Form.controls.noBachelorDegree.setValue(true);
      await waitForFormUpdate(fixture);

      componentInstance.onAiDataExtracted({ education: { bachelorDegreeName: 'BSc Physics', masterDegreeName: 'MSc Physics' } });

      expect(componentInstance.page2Form.getRawValue().bachelorDegreeName).toBe('');
      expect(componentInstance.page2Form.getRawValue().masterDegreeName).toBe('MSc Physics');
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
        noMasterDegree: true,
        degreeStatusExplanation: 'Writing my Master thesis',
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
        noBachelorDegree: false,
        noMasterDegree: true,
        degreeStatusExplanation: 'Writing my Master thesis',
      });
    });
  });

  describe('onChangeGradingScale', () => {
    it('should open the dialog with the current master grade and apply the chosen limits', async () => {
      const { componentInstance, fixture } = createApplicationPage2Fixture({ data: VALID_PAGE2_FORM_DATA });
      await new Promise(resolve => setTimeout(resolve, 150));
      fixture.detectChanges();

      const dialogRef = createDialogRefMock();
      mockDialogService.open.mockReturnValue(dialogRef);

      const pending = componentInstance.onChangeGradingScale('master');
      expect(mockDialogService.open).toHaveBeenCalledOnce();
      expect(mockDialogService.open).toHaveBeenCalledWith(
        expect.anything(),
        expect.objectContaining({
          data: expect.objectContaining({
            currentGrade: VALID_PAGE2_FORM_DATA.masterGrade,
            currentUpperLimit: VALID_PAGE2_FORM_DATA.masterGradeUpperLimit,
            currentLowerLimit: VALID_PAGE2_FORM_DATA.masterGradeLowerLimit,
          }),
        }),
      );

      dialogRef.closed.next({ upperLimit: '5.0', lowerLimit: '1.0' });
      await pending;
      fixture.detectChanges();

      expect(componentInstance.page2Form.controls.masterGradeUpperLimit.value).toBe('5.0');
      expect(componentInstance.page2Form.controls.masterGradeLowerLimit.value).toBe('1.0');
      expect(componentInstance.masterGradeLimits()).toEqual({ upperLimit: '5.0', lowerLimit: '1.0' });
      expect(componentInstance.masterLimitsManuallySet()).toBe(true);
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
