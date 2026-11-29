import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { provideTranslateMock } from 'util/translate.mock';
import { ButtonComponent } from 'app/shared/components/atoms/button/button.component';

type ButtonForTest = {
  label: string;
  icon: string;
  disabled: boolean;
  isExternalLink: boolean;
  numberOfFavorites: number;
  severity: 'primary' | 'secondary' | 'contrast' | 'success' | 'warn' | 'danger' | 'info';
  variant: 'outlined' | 'text';
  fullWidth: boolean;
  shouldTranslate: boolean;
  size: 'sm' | 'md' | 'lg';
  loading: boolean;
  type: 'button' | 'submit' | 'reset';
  tooltip: string;
  disabledReason: string;
  disabledReasonParams: Record<string, unknown>;
  translationParams: Record<string, unknown>;
};

describe('ButtonComponent', () => {
  function createButtonFixture(overrideInputs: Partial<ButtonForTest>) {
    const fixture = TestBed.createComponent(ButtonComponent);

    const defaults: Partial<ButtonForTest> = {
      disabled: false,
      isExternalLink: false,
      severity: 'primary',
      variant: 'text',
      shouldTranslate: false,
      size: 'lg',
      loading: false,
      type: 'button',
    };

    const inputs = Object.assign({}, defaults, overrideInputs);

    Object.entries(inputs).forEach(([key, value]) => {
      fixture.componentRef.setInput(key as keyof ButtonForTest, value);
    });

    fixture.detectChanges();
    return fixture;
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ButtonComponent],
      providers: [provideFontAwesomeTesting(), provideTranslateMock()],
    }).compileComponents();
  });

  it.each([
    { disabled: true, loading: false, expectedClicks: 0 },
    { disabled: false, loading: true, expectedClicks: 0 },
    { disabled: false, loading: false, expectedClicks: 1 },
  ])(
    'should pass a click on the button wrapper on $expectedClicks time(s) when disabled is $disabled and loading is $loading',
    ({ disabled, loading, expectedClicks }) => {
      const fixture = createButtonFixture({ disabled, loading, label: 'Next' });
      const hostClick = vi.fn();
      fixture.nativeElement.addEventListener('click', hostClick);

      const wrapper: HTMLElement = fixture.nativeElement.querySelector('div.relative');
      wrapper.click();

      expect(hostClick).toHaveBeenCalledTimes(expectedClicks);
    },
  );

  it.each([
    { disabled: true, loading: false, explained: true },
    { disabled: true, loading: true, explained: false },
  ])(
    'should explain the disabled state with the reason ($explained) when disabled is $disabled and loading is $loading',
    ({ disabled, loading, explained }) => {
      const fixture = createButtonFixture({ disabled, loading, label: 'Next', disabledReason: 'Fill in the required fields' });

      const buttonElement: HTMLButtonElement = fixture.nativeElement.querySelector('button');
      const reason: HTMLElement | undefined = fixture.nativeElement.querySelector('.disabled-reason') ?? undefined;
      expect(buttonElement.getAttribute('aria-disabled')).toBe(explained ? 'true' : null);
      expect(buttonElement.disabled).toBe(disabled && !explained);
      expect(reason?.textContent).toBe(explained ? 'Fill in the required fields' : undefined);
      expect(buttonElement.getAttribute('aria-describedby') ?? undefined).toBe(reason?.id);
    },
  );

  it('should block the click and the form submit of a button that explains its disabled state', () => {
    const fixture = createButtonFixture({ disabled: true, label: 'Save', type: 'submit', disabledReason: 'Nothing changed yet' });
    const hostClick = vi.fn();
    fixture.nativeElement.addEventListener('click', hostClick);
    const clickEvent = new MouseEvent('click', { bubbles: true, cancelable: true });

    fixture.nativeElement.querySelector('button').dispatchEvent(clickEvent);

    expect(hostClick).not.toHaveBeenCalled();
    expect(clickEvent.defaultPrevented).toBe(true);
  });
});
