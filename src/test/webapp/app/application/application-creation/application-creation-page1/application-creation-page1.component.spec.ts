import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { provideTranslateMock } from 'util/translate.mock';
import ApplicationCreationPage1Component, {
  getPage1FromApplication,
} from 'app/application/application-creation/application-creation-page1/application-creation-page1.component';
import { selectGender } from 'app/shared/constants/genders';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { AccountService } from 'app/core/auth/account.service';
import {
  ApplicationForApplicantDTO,
  ApplicationForApplicantDTOApplicationStateEnum,
} from 'app/generated/model/application-for-applicant-dto';
import { JobFormDTOLocationEnum, JobFormDTOSubjectAreaEnum } from 'app/generated/model/job-form-dto';
import { provideHttpClientMock } from 'util/http-client.mock';
import { provideToastServiceMock } from 'util/toast-service.mock';
import { ExtractedApplicationDataDTO } from 'app/generated/model/extracted-application-data-dto';
import { AddressSuggestionDTO } from 'app/generated/model/address-suggestion-dto';
import { By } from '@angular/platform-browser';
import { AddressAutocompleteComponent } from 'app/shared/components/atoms/address-autocomplete/address-autocomplete.component';

describe('ApplicationPage1Component', () => {
  let accountService: Pick<AccountService, 'signedIn'>;
  let fixture: ComponentFixture<ApplicationCreationPage1Component>;
  let comp: ApplicationCreationPage1Component;
  beforeEach(async () => {
    accountService = {
      signedIn: signal<boolean>(true),
    };
    await TestBed.configureTestingModule({
      imports: [ApplicationCreationPage1Component],
      providers: [
        { provide: AccountService, useValue: accountService },
        provideRouter([]),
        provideTranslateMock(),
        provideFontAwesomeTesting(),
        provideToastServiceMock(),
        provideHttpClientMock(),
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(ApplicationCreationPage1Component);
    comp = fixture.componentInstance;
    comp.data.set({
      firstName: '',
      lastName: '',
      email: '',
      phoneNumber: '',
      gender: undefined,
      nationality: undefined,
      dateOfBirth: '',
      website: '',
      linkedIn: '',
      street: '',
      city: '',
      country: undefined,
      postcode: '',
    });
    fixture.detectChanges();
  });

  it.each([
    { postcode: '80331', valid: true },
    { postcode: '987877', valid: false },
  ])('should treat postcode $postcode as valid=$valid for Germany', ({ postcode, valid }) => {
    const countryOption = { value: 'DE', name: 'Germany' };
    comp.data.set(Object.assign({}, comp.data(), { country: countryOption }));
    const form = comp.page1Form();
    form.controls.firstName.setValue('Alice');
    form.controls.lastName.setValue('Smith');
    form.controls.email.setValue('alice@example.com');
    form.controls.phoneNumber.setValue('123456');
    form.controls.street.setValue('Main St');
    form.controls.city.setValue('Munich');
    form.controls.postcode.setValue(postcode);
    form.updateValueAndValidity();

    expect(form.valid).toBe(valid);
    if (!valid) expect(form.controls.postcode.errors).toHaveProperty('invalidPostalCode');
  });

  it('should map the applicant of an application to page 1 data', () => {
    const fakeApp: ApplicationForApplicantDTO = {
      applicant: {
        user: {
          firstName: 'John',
          lastName: 'Doe',
          email: 'john@example.com',
          phoneNumber: '9999',
          gender: 'male',
          nationality: 'us',
          birthday: '1990-01-01',
          website: 'https://site.com',
          linkedinUrl: 'https://li.com',
        },
        street: 'Street 1',
        city: 'CityX',
        country: 'us',
        postalCode: '12345',
      },
      applicationState: ApplicationForApplicantDTOApplicationStateEnum.Saved,
      job: {
        jobId: '2345',
        professorName: 'Professor Name',
        location: JobFormDTOLocationEnum.Garching,
        title: 'Example Job',
        subjectArea: JobFormDTOSubjectAreaEnum.ComputerScience,
      },
    };

    const page1 = getPage1FromApplication(fakeApp);
    expect(page1.firstName).toBe('John');
    expect(page1.gender).toEqual(selectGender.find(g => g.value === 'male'));
    expect(page1.country?.value).toBe('us');
  });

  it('should emit changed and valid when form changes', () => {
    const form = comp.page1Form();
    const changedSpy = vi.fn();
    const validSpy = vi.fn();
    comp.changed.subscribe(changedSpy);
    comp.valid.subscribe(validSpy);
    form.controls.firstName.setValue('Bob');
    expect(changedSpy).toHaveBeenCalledOnce();
    expect(validSpy).toHaveBeenCalledTimes(2);
  });

  it('should surface a prefilled postcode-country mismatch without user interaction', () => {
    comp.data.set({
      firstName: 'Alice',
      lastName: 'Smith',
      email: 'alice@example.com',
      phoneNumber: '123456',
      gender: undefined,
      nationality: undefined,
      dateOfBirth: '',
      website: '',
      linkedIn: '',
      street: 'Main St',
      city: 'Munich',
      country: { value: 'NL', name: 'Netherlands' },
      postcode: '80331',
    });
    fixture.detectChanges();

    expect(comp.page1Form().controls.postcode.touched).toBe(true);
    expect(comp.page1Form().controls.postcode.errors).toHaveProperty('invalidPostalCode');
  });

  it('should show the postcode mismatch error when country changes after a prefilled postcode', () => {
    const updatedData = structuredClone(comp.data());
    updatedData.country = { value: 'DE', name: 'Germany' };
    updatedData.postcode = '80331';
    comp.data.set(updatedData);
    fixture.detectChanges();

    comp.updateSelect('country', { value: 'NL', name: 'Netherlands' });
    fixture.detectChanges();

    expect(comp.page1Form().controls.postcode.touched).toBe(true);
    expect(comp.page1Form().controls.postcode.errors).toHaveProperty('invalidPostalCode');
    expect(fixture.nativeElement.textContent).toContain('entity.applicationPage1.validation.postalCode');
  });

  it.each([
    [[], false],
    [[{ id: '1', size: 1 }], true],
  ])('should set cvValid for CV documents %j to %s', (docs, expected) => {
    comp.cvDocsSetValidity(docs);
    expect(comp.cvValid()).toBe(expected);
  });

  describe('onAiDataExtracted', () => {
    it('should populate the country when the extracted country code matches an option', () => {
      const extracted: ExtractedApplicationDataDTO = { country: 'de' };

      comp.onAiDataExtracted(extracted);

      expect(comp.data().country?.value).toBe('de');
    });

    it('should not overwrite an existing country selection', () => {
      const preset = { value: 'fr', name: 'countries.fr' };
      comp.data.set(Object.assign({}, comp.data(), { country: preset }));

      const extracted: ExtractedApplicationDataDTO = { country: 'de' };
      comp.onAiDataExtracted(extracted);

      expect(comp.data().country).toBe(preset);
    });
  });

  it('should disable the inputs while AI extraction runs and re-enable them afterwards', () => {
    comp.isAiExtracting.set(true);
    fixture.detectChanges();
    expect(comp.page1Form().controls.firstName.disabled).toBe(true);
    expect(comp.page1Form().controls.postcode.disabled).toBe(true);

    comp.isAiExtracting.set(false);
    fixture.detectChanges();
    expect(comp.page1Form().controls.firstName.disabled).toBe(false);
    expect(comp.page1Form().controls.postcode.disabled).toBe(false);
  });

  describe('address suggestions', () => {
    function pickAddress(suggestion: AddressSuggestionDTO): void {
      const autocomplete: AddressAutocompleteComponent = fixture.debugElement.query(
        By.directive(AddressAutocompleteComponent),
      ).componentInstance;
      autocomplete.addressSelected.emit(suggestion);
    }

    it('should fill street, postcode, city and country from the picked address', () => {
      const changedSpy = vi.fn();
      comp.changed.subscribe(changedSpy);

      pickAddress({
        street: 'Boltzmannstraße',
        houseNumber: '3',
        postalCode: '85748',
        city: 'Garching bei München',
        countryCode: 'DE',
        label: 'Boltzmannstraße 3, 85748 Garching bei München, Deutschland',
      });

      expect(comp.data()).toMatchObject({ street: 'Boltzmannstraße 3', postcode: '85748', city: 'Garching bei München' });
      expect(comp.data().country?.value).toBe('de');
      expect(changedSpy).toHaveBeenCalled();
    });

    it('should keep the fields the picked address has no value for', () => {
      comp.page1Form().controls.street.setValue('Arcisstraße 21');
      fixture.detectChanges();

      pickAddress({ postalCode: '80333', city: 'München', countryCode: 'DE', label: '80333 München, Deutschland' });

      expect(comp.data()).toMatchObject({ street: 'Arcisstraße 21', postcode: '80333', city: 'München' });
    });
  });

  it.each([
    ['+49 17612345678', true],
    ['089/123-456', false],
  ])('should treat the phone number %s as valid=%s', (phoneNumber, valid) => {
    const control = comp.page1Form().controls.phoneNumber;
    control.setValue(phoneNumber);

    expect(control.valid).toBe(valid);
  });
});
