import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';
import { UserShortDTORolesEnum } from 'app/generated/model/user-short-dto';
import { AiConsentModalComponent } from 'app/shared/settings/ai-consent-settings/ai-consent-modal/ai-consent-modal.component';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { provideTranslateMock } from 'util/translate.mock';

describe('AiConsentModalComponent', () => {
  it('should explain the applicant scope and the settings consent to an applicant', () => {
    TestBed.configureTestingModule({
      imports: [AiConsentModalComponent],
      providers: [provideTranslateMock(), provideFontAwesomeTesting()],
    });
    const fixture = TestBed.createComponent(AiConsentModalComponent);
    fixture.componentRef.setInput('visible', false);
    fixture.componentRef.setInput('currentRole', UserShortDTORolesEnum.Applicant);
    fixture.componentRef.setInput('settings', true);

    expect(fixture.componentInstance.points().map(point => point.descriptionKey)).toEqual([
      'settings.aiFeatures.modal.processing.description',
      'settings.aiFeatures.modal.scope.applicant',
      'settings.aiFeatures.modal.consent.descriptionSettings',
    ]);
  });
});
