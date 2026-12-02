import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { OnboardingDialog } from 'app/shared/components/molecules/onboarding-dialog/onboarding-dialog';
import { ProfOnboardingResourceApi } from 'app/generated/api/prof-onboarding-resource-api';
import { ResearchGroupCreationFormComponent } from 'app/shared/components/molecules/research-group-creation-form/research-group-creation-form.component';
import { onboardingDialogOptions } from 'app/shared/constants/onboarding-dialog.constants';
import { provideTranslateMock } from 'util/translate.mock';
import { EmployeeRequestAccessFormComponent } from 'app/shared/components/molecules/onboarding-dialog/employee-request-access-form/employee-request-access-form.component';
import { of } from 'rxjs/internal/observable/of';
import { createDialogServiceMock, DialogServiceMock, provideDialogServiceMock } from 'util/dialog.service.mock';
import { createDialogRefMock, DialogRefMock, provideDialogRefMock } from 'util/dialog-ref.mock';

describe('OnboardingDialog', () => {
  let fixture: ComponentFixture<OnboardingDialog>;

  let mockDialogService: DialogServiceMock;
  let mockDialogRef: DialogRefMock;
  let mockProfOnboardingService: Partial<ProfOnboardingResourceApi>;

  beforeEach(async () => {
    mockDialogService = createDialogServiceMock();

    mockDialogRef = createDialogRefMock();

    mockProfOnboardingService = {
      confirmOnboarding: vi.fn().mockReturnValue(of(undefined)),
    };

    await TestBed.configureTestingModule({
      imports: [OnboardingDialog],
      providers: [
        provideTranslateMock(),
        provideDialogServiceMock(mockDialogService),
        provideDialogRefMock(mockDialogRef),
        { provide: ProfOnboardingResourceApi, useValue: mockProfOnboardingService },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(OnboardingDialog);
    fixture.detectChanges();
  });

  afterEach(() => {
    vi.clearAllMocks();
  });

  it.each([
    [2, ResearchGroupCreationFormComponent, 'onboarding.professorRequest.dialogTitle'],
    [1, EmployeeRequestAccessFormComponent, 'onboarding.employeeRequest.dialogTitle'],
  ])('should close and open the matching form when choice card %i is clicked', (index, form, titleKey) => {
    const cards: HTMLButtonElement[] = Array.from(fixture.nativeElement.querySelectorAll('ul button'));
    cards[index].click();

    expect(mockDialogRef.close).toHaveBeenCalledOnce();
    expect(mockDialogService.open).toHaveBeenCalledExactlyOnceWith(form, onboardingDialogOptions(titleKey));
    expect(mockProfOnboardingService.confirmOnboarding).not.toHaveBeenCalled();
  });

  it('should close and confirm onboarding without opening a form when the applicant card is clicked', () => {
    const cards: HTMLButtonElement[] = Array.from(fixture.nativeElement.querySelectorAll('ul button'));
    cards[0].click();

    expect(mockDialogRef.close).toHaveBeenCalledOnce();
    expect(mockProfOnboardingService.confirmOnboarding).toHaveBeenCalledOnce();
    expect(mockDialogService.open).not.toHaveBeenCalled();
  });
});
