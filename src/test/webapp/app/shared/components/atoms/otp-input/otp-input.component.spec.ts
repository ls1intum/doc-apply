import { TestBed } from '@angular/core/testing';
import { Breakpoints } from '@angular/cdk/layout';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { provideTranslateMock } from 'util/translate.mock';
import { createBreakpointObserverMock, provideBreakpointObserverMock } from 'util/breakpoint-observer.mock';

import { OtpChangeEvent, OtpInput } from 'app/shared/components/atoms/otp-input/otp-input';
import {
  ApplicationConfigServiceMock,
  createApplicationConfigServiceMock,
  provideApplicationConfigServiceMock,
} from '../../../../../util/application-config.service.mock';
import {
  AuthFacadeServiceMock,
  createAuthFacadeServiceMock,
  provideAuthFacadeServiceMock,
} from '../../../../../util/auth-facade.service.mock';
import { DialogDataMock, createDialogDataMock, provideDialogDataMock } from 'util/dialog-ref.mock';

import {
  AuthOrchestratorServiceMock,
  createAuthOrchestratorServiceMock,
  provideAuthOrchestratorServiceMock,
} from '../../../../../util/auth-orchestrator.service.mock';
import { createToastServiceMock, provideToastServiceMock, ToastServiceMock } from '../../../../../util/toast-service.mock';

describe('OtpInput', () => {
  let applicationConfigMock: ApplicationConfigServiceMock;
  let authFacadeMock: AuthFacadeServiceMock;
  let authOrchestratorServiceMock: AuthOrchestratorServiceMock;
  let toastServiceMock: ToastServiceMock;
  let dialogDataMock: DialogDataMock;
  let breakpointState: Record<string, boolean>;

  const createInputOtpChangeEvent = (value: string | undefined): OtpChangeEvent => ({ value });

  const getIsRegistration = (component: OtpInput): boolean => component.getRegistrationFlag();

  const getFormControl = (component: OtpInput) => component.formControl();

  function createComponent() {
    const fixture = TestBed.createComponent(OtpInput);
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(async () => {
    applicationConfigMock = createApplicationConfigServiceMock({
      otp: {
        length: 6,
        ttlSeconds: 90,
        resendCooldownSeconds: 60,
      },
    });
    authFacadeMock = createAuthFacadeServiceMock();
    authOrchestratorServiceMock = createAuthOrchestratorServiceMock();
    toastServiceMock = createToastServiceMock();
    breakpointState = {
      [Breakpoints.XLarge]: false,
      [Breakpoints.XSmall]: false,
      [Breakpoints.Small]: false,
    };
    dialogDataMock = createDialogDataMock();

    await TestBed.configureTestingModule({
      imports: [OtpInput],
      providers: [
        provideFontAwesomeTesting(),
        provideTranslateMock(),
        provideApplicationConfigServiceMock(applicationConfigMock),
        provideAuthFacadeServiceMock(authFacadeMock),
        provideToastServiceMock(toastServiceMock),
        provideAuthOrchestratorServiceMock(authOrchestratorServiceMock),
        provideDialogDataMock(dialogDataMock),
        provideBreakpointObserverMock(createBreakpointObserverMock({ breakpoints: breakpointState })),
      ],
    }).compileComponents();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it.each<[unknown, boolean, boolean]>([
    [{ registration: true }, false, true],
    [undefined, false, false],
  ])('should resolve registration flag from dialog data %o vs input %s', (dialogData, inputFlag, expected) => {
    dialogDataMock.data = dialogData;
    const fixture = createComponent();
    fixture.componentRef.setInput('registration', inputFlag);
    fixture.detectChanges();

    expect(getIsRegistration(fixture.componentInstance)).toBe(expected);
  });

  it('should normalize OTP input, mark control dirty for non-empty values, and reset to pristine on undefined', () => {
    const fixture = createComponent();
    const component = fixture.componentInstance;

    component.onChange(createInputOtpChangeEvent('12$3'));
    fixture.detectChanges();

    const ctrl = getFormControl(component);
    expect(component.otpValue()).toBe('123');
    expect(ctrl.value).toBe('123');
    expect(ctrl.dirty).toBe(true);

    component.onChange(createInputOtpChangeEvent(undefined));
    fixture.detectChanges();

    expect(component.otpValue()).toBe('');
    expect(ctrl.value).toBe('');
    expect(ctrl.pristine).toBe(true);
  });

  it('should clear error on submit and only call verifyOtp when form is valid', () => {
    const fixture = createComponent();
    const component = fixture.componentInstance;
    const clearSpy = vi.spyOn(authOrchestratorServiceMock, 'clearError');

    component.onSubmit();
    expect(clearSpy).toHaveBeenCalledOnce();
    expect(authFacadeMock.verifyOtp).not.toHaveBeenCalled();

    component.onChange(createInputOtpChangeEvent('123456'));
    fixture.detectChanges();
    component.onSubmit();
    expect(authFacadeMock.verifyOtp).toHaveBeenCalledWith('123456', getIsRegistration(component));
  });

  it('should not resend OTP when disableResend is true (busy or cooldown)', () => {
    authOrchestratorServiceMock.isBusy.set(true);
    authOrchestratorServiceMock.cooldownSeconds.set(10);

    const fixture = createComponent();
    const component = fixture.componentInstance;

    component.onResend();

    expect(authFacadeMock.requestOtp).not.toHaveBeenCalled();
  });

  it('should resend OTP, clear errors and reset value when allowed', () => {
    const fixture = createComponent();
    const component = fixture.componentInstance;

    component.onChange(createInputOtpChangeEvent('ABCD'));
    fixture.detectChanges();

    const registrationFlagBefore = getIsRegistration(component);

    const clearSpy = vi.spyOn(authOrchestratorServiceMock, 'clearError');

    component.onResend();

    const ctrl = getFormControl(component);
    expect(component.otpValue()).toBe('');
    expect(ctrl.value).toBe('');
    expect(ctrl.pristine).toBe(true);
    expect(clearSpy).toHaveBeenCalledOnce();
    expect(authFacadeMock.requestOtp).toHaveBeenCalledWith(registrationFlagBefore, true);
  });

  it('should allow submit when OTP length is correct even if an error is present', () => {
    authOrchestratorServiceMock.isBusy.set(false);
    authOrchestratorServiceMock.error.set({ message: 'error' } as unknown as string);

    const fixture = createComponent();
    const component = fixture.componentInstance;

    component.onChange(createInputOtpChangeEvent('123456'));
    fixture.detectChanges();

    expect(component.disabledSubmit()).toBe(false);
  });

  describe('slots', () => {
    const getSlots = (fixture: ReturnType<typeof createComponent>): HTMLInputElement[] =>
      Array.from(fixture.nativeElement.querySelectorAll('input[tumAetUiInput]'));

    const pressKey = (slot: HTMLInputElement, key: string): KeyboardEvent => {
      const event = new KeyboardEvent('keydown', { key, cancelable: true });
      slot.dispatchEvent(event);
      return event;
    };

    it('should fill all slots from a pasted code', () => {
      const fixture = createComponent();
      const slots = getSlots(fixture);
      const paste = new Event('paste', { cancelable: true });
      Object.defineProperty(paste, 'clipboardData', { value: { getData: () => 'ab-12 cd' } });

      slots[0].dispatchEvent(paste);
      fixture.detectChanges();

      expect(paste.defaultPrevented).toBe(true);
      expect(fixture.componentInstance.otpValue()).toBe('AB12CD');
      expect(slots.map(slot => slot.value)).toEqual(['A', 'B', '1', '2', 'C', 'D']);
      expect(document.activeElement).toBe(slots[5]);
    });

    it('should delete the previous character and move back on Backspace in an empty slot', () => {
      const fixture = createComponent();
      fixture.componentInstance.onChange(createInputOtpChangeEvent('AB'));
      fixture.detectChanges();
      const slots = getSlots(fixture);

      const event = pressKey(slots[2], 'Backspace');
      fixture.detectChanges();

      expect(event.defaultPrevented).toBe(true);
      expect(fixture.componentInstance.otpValue()).toBe('A');
      expect(document.activeElement).toBe(slots[1]);
    });

    it('should submit when Enter is pressed in a slot', () => {
      const fixture = createComponent();
      fixture.componentInstance.onChange(createInputOtpChangeEvent('123456'));
      fixture.detectChanges();

      pressKey(getSlots(fixture)[5], 'Enter');

      expect(authFacadeMock.verifyOtp).toHaveBeenCalledWith('123456', getIsRegistration(fixture.componentInstance));
    });
  });
});
