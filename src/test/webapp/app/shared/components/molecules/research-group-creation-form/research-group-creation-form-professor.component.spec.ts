import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ReactiveFormsModule } from '@angular/forms';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { of, throwError } from 'rxjs';

import { ResearchGroupCreationFormComponent } from 'app/shared/components/molecules/research-group-creation-form/research-group-creation-form.component';
import { ResearchGroupResourceApi } from 'app/generated/api/research-group-resource-api';
import { ProfOnboardingResourceApi } from 'app/generated/api/prof-onboarding-resource-api';
import { SchoolResourceApi } from 'app/generated/api/school-resource-api';
import { DepartmentResourceApi } from 'app/generated/api/department-resource-api';
import { UserResourceApi } from 'app/generated/api/user-resource-api';
import { ResearchGroupDTO } from 'app/generated/model/research-group-dto';
import { SchoolShortDTO } from 'app/generated/model/school-short-dto';
import { DepartmentDTO } from 'app/generated/model/department-dto';
import { UserShortDTO } from 'app/generated/model/user-short-dto';
import { provideTranslateMock } from 'util/translate.mock';
import {
  createOnboardingOrchestratorServiceMock,
  OnboardingOrchestratorServiceMock,
  provideOnboardingOrchestratorServiceMock,
} from 'util/onboarding-orchestrator.service.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { createToastServiceMock, provideToastServiceMock, ToastServiceMock } from 'util/toast-service.mock';
import { createDialogRefMock, DialogRefMock, provideDialogRefMock, DialogDataMock } from 'util/dialog-ref.mock';
import { createDialogDataMock, provideDialogDataMock } from 'util/dialog-ref.mock';
import { HttpErrorResponse } from '@angular/common/http';
import { provideHttpClientMock } from 'util/http-client.mock';

/**
 * Test suite for ResearchGroupCreationFormComponent - Professor Mode
 * Tests professor-specific functionality for creating research group requests
 * Professors create research group requests (DRAFT state) that require admin approval
 */
describe('ResearchGroupCreationFormComponent - Professor Mode', () => {
  let component: ResearchGroupCreationFormComponent;
  let fixture: ComponentFixture<ResearchGroupCreationFormComponent>;

  let mockDialogRef: DialogRefMock;
  let mockDialogConfig: DialogDataMock;
  let mockResearchGroupService: Partial<ResearchGroupResourceApi>;
  let mockProfOnboardingService: Partial<ProfOnboardingResourceApi>;
  let mockSchoolService: Partial<SchoolResourceApi>;
  let mockDepartmentService: Partial<DepartmentResourceApi>;
  let mockUserService: Partial<UserResourceApi>;
  let mockGetCurrentUser: ReturnType<typeof vi.fn>;
  let mockToastService: ToastServiceMock;
  let onboardingOrchestrator: OnboardingOrchestratorServiceMock;

  beforeEach(async () => {
    onboardingOrchestrator = createOnboardingOrchestratorServiceMock();
    mockDialogRef = createDialogRefMock();
    mockDialogConfig = createDialogDataMock({ mode: 'professor' });

    mockToastService = createToastServiceMock();

    mockResearchGroupService = {
      createProfessorResearchGroupRequest: vi.fn(() => of({ researchGroupId: 'test-id' } as Partial<ResearchGroupDTO> as ResearchGroupDTO)),
      createResearchGroupAsAdmin: vi.fn(() => of({ researchGroupId: 'admin-test-id' } as Partial<ResearchGroupDTO> as ResearchGroupDTO)),
    } as unknown as ResearchGroupResourceApi;

    mockProfOnboardingService = {
      confirmOnboarding: vi.fn(() => of(undefined)),
    } as unknown as ProfOnboardingResourceApi;

    mockSchoolService = {
      getAllSchools: vi.fn(() =>
        of([
          { schoolId: 'school-1', name: 'Test School 1' } as Partial<SchoolShortDTO> as SchoolShortDTO,
          { schoolId: 'school-2', name: 'Test School 2' } as Partial<SchoolShortDTO> as SchoolShortDTO,
        ]),
      ),
    } as unknown as SchoolResourceApi;

    mockDepartmentService = {
      getDepartments: vi.fn(() =>
        of([
          {
            departmentId: 'dept-1',
            name: 'Test Department 1',
            school: { schoolId: 'school-1' },
          } as Partial<DepartmentDTO> as DepartmentDTO,
          {
            departmentId: 'dept-2',
            name: 'Test Department 2',
            school: { schoolId: 'school-2' },
          } as Partial<DepartmentDTO> as DepartmentDTO,
        ]),
      ),
    } as unknown as DepartmentResourceApi;

    mockGetCurrentUser = vi.fn(() => of({} as UserShortDTO));
    mockUserService = {
      getCurrentUser: mockGetCurrentUser as unknown as UserResourceApi['getCurrentUser'],
    } as unknown as UserResourceApi;

    await TestBed.configureTestingModule({
      imports: [ResearchGroupCreationFormComponent, ReactiveFormsModule],
      providers: [
        provideTranslateMock(),
        provideFontAwesomeTesting(),
        provideHttpClientMock(),
        provideOnboardingOrchestratorServiceMock(onboardingOrchestrator),
        provideToastServiceMock(mockToastService),
        provideDialogRefMock(mockDialogRef),
        provideDialogDataMock(mockDialogConfig),
        { provide: ResearchGroupResourceApi, useValue: mockResearchGroupService },
        { provide: ProfOnboardingResourceApi, useValue: mockProfOnboardingService },
        { provide: SchoolResourceApi, useValue: mockSchoolService },
        { provide: DepartmentResourceApi, useValue: mockDepartmentService },
        { provide: UserResourceApi, useValue: mockUserService },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(ResearchGroupCreationFormComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  afterEach(() => {
    vi.clearAllMocks();
  });

  /**
   * Helper function to fill the form with valid data
   * @param overrides - Optional field overrides for specific test scenarios
   */
  function fillValidForm(overrides: Record<string, unknown> = {}): void {
    component.form.patchValue(
      Object.assign(
        {
          title: 'Prof.',
          firstName: 'Max',
          lastName: 'Mustermann',
          tumID: 'ab12cde',
          researchGroupHead: 'Prof. Dr. Max Mustermann',
          researchGroupName: 'AI Research Group',
          departmentId: 'dept-1',
        },
        overrides,
      ),
    );
  }

  it('should prefill professor fields from current user data, but not overwrite already-entered values', async () => {
    mockGetCurrentUser.mockReturnValue(
      of({
        firstName: 'Anna',
        lastName: 'Muster',
        email: 'anna.muster@tum.de',
        universityId: 'ab12cde',
      } as UserShortDTO),
    );

    await component['prefillProfessorData']();

    expect(component.form.get('firstName')?.value).toBe('Anna');
    expect(component.form.get('researchGroupHead')?.value).toBe('Anna Muster');
    expect(component.form.get('researchGroupContactEmail')?.value).toBe('anna.muster@tum.de');

    component.form.patchValue({ firstName: 'ManualFirst', researchGroupContactEmail: 'manual@tum.de' });
    mockGetCurrentUser.mockReturnValue(of({ firstName: 'OtherFirst', email: 'other@tum.de', universityId: 'ab12cde' } as UserShortDTO));

    await component['prefillProfessorData']();

    expect(component.form.get('firstName')?.value).toBe('ManualFirst');
    expect(component.form.get('researchGroupContactEmail')?.value).toBe('manual@tum.de');
  });

  it.each([
    ['researchGroupContactEmail', 'invalid-email'],
    ['tumID', 'invalid'],
  ])('should reject %s with value %s', (field, value) => {
    const control = component.form.get(field);
    control?.setValue(value);
    expect(control?.valid).toBe(false);
  });

  describe('onSubmit', () => {
    beforeEach(() => {
      fillValidForm();
    });

    it('should not submit an invalid form', () => {
      component.form.patchValue({ title: '' });

      component.onSubmit();

      expect(mockResearchGroupService.createProfessorResearchGroupRequest).not.toHaveBeenCalled();
    });

    it('should call research group service with trimmed and abbreviated data', async () => {
      fillValidForm({
        title: '  Prof.  ',
        firstName: '  Max  ',
        lastName: '  Mustermann  ',
        tumID: '  ab12cde  ',
        researchGroupHead: '  Prof. Dr. Max Mustermann  ',
        researchGroupName: '  AI Research Group  ',
        researchGroupAbbreviation: 'AIRG',
      });

      component.onSubmit();

      await new Promise(resolve => setTimeout(resolve, 10));

      expect(mockResearchGroupService.createProfessorResearchGroupRequest).toHaveBeenCalledWith(
        expect.objectContaining({
          title: 'Prof.',
          firstName: 'Max',
          lastName: 'Mustermann',
          universityId: 'ab12cde',
          researchGroupHead: 'Prof. Dr. Max Mustermann',
          researchGroupName: 'AI Research Group',
          abbreviation: 'AIRG',
        }),
      );
    });

    it('should send empty optional fields as empty strings', async () => {
      fillValidForm({
        researchGroupAbbreviation: { some: 'object' },
        researchGroupWebsite: undefined,
        researchGroupContactEmail: undefined,
        researchGroupCity: '    ',
        researchGroupDescription: '\t\n',
      });

      component.onSubmit();

      await new Promise(resolve => setTimeout(resolve, 0));

      expect(mockResearchGroupService.createProfessorResearchGroupRequest).toHaveBeenCalledWith(
        expect.objectContaining({ abbreviation: '', website: '', contactEmail: '', city: '', description: '' }),
      );
    });

    it('should create a request through the professor endpoint, confirm onboarding, show success toast and close dialog', async () => {
      component.onSubmit();

      await new Promise(resolve => setTimeout(resolve, 0));

      expect(mockResearchGroupService.createProfessorResearchGroupRequest).toHaveBeenCalledOnce();
      expect(mockResearchGroupService.createResearchGroupAsAdmin).not.toHaveBeenCalled();
      expect(mockProfOnboardingService.confirmOnboarding).toHaveBeenCalledOnce();
      expect(onboardingOrchestrator.markAccessRequestPending).toHaveBeenCalledOnce();
      expect(mockToastService.showSuccessKey).toHaveBeenCalledWith('onboarding.professorRequest.success');
      expect(mockDialogRef.close).toHaveBeenCalledWith({ researchGroupId: 'test-id' });
      expect(component.isSubmitting()).toBe(false);
    });

    it.each([
      [409, 'RESOURCE_ALREADY_EXISTS', 'onboarding.professorRequest.errorDuplicateName'],
      [404, 'ENTITY_NOT_FOUND', 'onboarding.professorRequest.errorUserNotFound'],
      [400, 'OPERATION_NOT_ALLOWED', 'onboarding.pendingRequest'],
      [400, 'ALREADY_MEMBER_OF_RESEARCH_GROUP', 'onboarding.professorRequest.error'],
    ])('should show the toast for status %i with error code %s and keep the dialog open', async (status, errorCode, expectedKey) => {
      const error = new HttpErrorResponse({ status, error: { errorCode } });
      mockResearchGroupService.createProfessorResearchGroupRequest = vi.fn(() => throwError(() => error));

      component.onSubmit();

      await new Promise(resolve => setTimeout(resolve, 0));

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith(expectedKey);
      expect(mockDialogRef.close).not.toHaveBeenCalled();
      expect(mockProfOnboardingService.confirmOnboarding).not.toHaveBeenCalled();
      expect(component.isSubmitting()).toBe(false);
    });
  });
});
