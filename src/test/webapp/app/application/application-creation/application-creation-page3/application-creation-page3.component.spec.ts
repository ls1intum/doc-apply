import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, it, expect, beforeEach } from 'vitest';
import { provideTranslateMock } from 'util/translate.mock';
import ApplicationCreationPage3Component, {
  getPage3FromApplication,
} from '../../../../../../main/webapp/app/application/application-creation/application-creation-page3/application-creation-page3.component';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import {
  ApplicationForApplicantDTO,
  ApplicationForApplicantDTOApplicationStateEnum,
} from 'app/generated/model/application-for-applicant-dto';
import { JobFormDTOLocationEnum, JobFormDTOSubjectAreaEnum } from 'app/generated/model/job-form-dto';
import { provideHttpClientMock } from 'util/http-client.mock';

describe('ApplicationPage3Component', () => {
  let fixture: ComponentFixture<ApplicationCreationPage3Component>;
  let comp: ApplicationCreationPage3Component;
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ApplicationCreationPage3Component],
      providers: [provideRouter([]), provideTranslateMock(), provideFontAwesomeTesting(), provideHttpClientMock()],
    }).compileComponents();
    fixture = TestBed.createComponent(ApplicationCreationPage3Component);
    comp = fixture.componentInstance;
    comp.hasInitialized.set(false);
    comp.data.set({
      desiredStartDate: '',
      motivation: '',
      skills: '',
      experiences: '',
    });
    fixture.detectChanges();
  });
  it.each([
    [{ experiences: '', motivation: '', skills: '', desiredStartDate: '' }, 'INVALID'],
    [{ experiences: '<p>Experience</p>', motivation: '<p>Motivation</p>', skills: '<p>Skills</p>', desiredStartDate: '' }, 'VALID'],
  ])('should report form status for the required fields', (data, expected) => {
    comp.data.set(data);
    comp.hasInitialized.set(false);
    fixture.detectChanges();
    expect(comp.formStatus()).toBe(expected);
  });

  describe('Data Normalization', () => {
    it('should normalize undefined values to empty strings in data signal', async () => {
      comp.data.set({
        experiences: 'Old',
        motivation: 'Old',
        skills: 'Old',
        desiredStartDate: 'Old',
      });

      comp.hasInitialized.set(true);

      comp.page3Form.patchValue({
        experiences: undefined,
        motivation: undefined,
        skills: undefined,
        desiredStartDate: undefined,
      });

      await new Promise(resolve => setTimeout(resolve, 150));
      fixture.detectChanges();

      expect(comp.data()).toEqual({
        experiences: '',
        motivation: '',
        skills: '',
        desiredStartDate: '',
      });
    });
  });

  describe('getPage3FromApplication', () => {
    const application: ApplicationForApplicantDTO = {
      desiredDate: '2025-12-25',
      motivation: 'Because I love coding',
      specialSkills: 'Angular, TypeScript',
      projects: 'Built multiple apps',
      applicationState: ApplicationForApplicantDTOApplicationStateEnum.Saved,
      job: {
        jobId: 'id-123',
        location: JobFormDTOLocationEnum.Garching,
        professorName: 'profName',
        title: 'title',
        subjectArea: JobFormDTOSubjectAreaEnum.ComputerScience,
      },
    };

    it('should extract all fields when all values are present', () => {
      const result = getPage3FromApplication(application);

      expect(result).toEqual({
        desiredStartDate: '2025-12-25',
        motivation: 'Because I love coding',
        skills: 'Angular, TypeScript',
        experiences: 'Built multiple apps',
      });
    });
  });
});
