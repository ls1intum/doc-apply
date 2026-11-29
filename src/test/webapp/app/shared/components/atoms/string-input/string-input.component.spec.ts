import { TestBed } from '@angular/core/testing';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { StringInputComponent } from 'app/shared/components/atoms/string-input/string-input.component';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { provideTranslateMock } from 'util/translate.mock';
import { FormControl, ReactiveFormsModule } from '@angular/forms';

describe('StringInputComponent', () => {
  function createFixture() {
    const fixture = TestBed.createComponent(StringInputComponent);
    fixture.componentRef.setInput('label', 'Test Label');
    fixture.componentRef.setInput('placeholder', 'Enter value');
    fixture.componentRef.setInput('required', true);
    fixture.componentRef.setInput('id', 'testInput');
    return fixture;
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [StringInputComponent, ReactiveFormsModule],
      providers: [provideFontAwesomeTesting(), provideTranslateMock()],
    }).compileComponents();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('should call onInputChange and emit modelChange with new value', () => {
    const fixture = createFixture();
    const comp = fixture.componentInstance;
    const emitSpy = vi.spyOn(comp.modelChange, 'emit');
    const mockCtrl = new FormControl('');
    vi.spyOn(comp, 'formControl').mockReturnValue(mockCtrl);

    comp.onInputChange('Hello');
    expect(emitSpy).toHaveBeenCalledWith('Hello');
    expect(mockCtrl.value).toBe('Hello');
    expect(mockCtrl.dirty).toBe(true);
  });

  it('should show the field as invalid once a required control was blurred empty', () => {
    const fixture = createFixture();
    const ctrl = new FormControl('', { validators: c => (c.value === '' ? { required: true } : null) });
    fixture.componentRef.setInput('control', ctrl);
    fixture.detectChanges();

    const input: HTMLInputElement = fixture.nativeElement.querySelector('input');
    expect(input.getAttribute('aria-invalid')).toBeNull();

    input.dispatchEvent(new Event('blur'));
    fixture.detectChanges();

    expect(input.getAttribute('aria-invalid')).toBe('true');
    expect(fixture.nativeElement.querySelector('.error-text').textContent.trim()).toBe('global.input.error.required');
  });

  it('should pick up a control that is already touched when it is bound', () => {
    const fixture = createFixture();
    const comp = fixture.componentInstance;
    const ctrl = new FormControl('', []);
    ctrl.setErrors({ required: true });
    ctrl.markAsTouched();

    fixture.componentRef.setInput('control', ctrl);
    fixture.detectChanges();

    expect(comp.isTouched()).toBe(true);
  });

  it('should return minlength/maxlength/required/unknown error messages from control errors', () => {
    const fixture = createFixture();
    const comp = fixture.componentInstance;

    const minCtrl = new FormControl('ab', {
      validators: c => (c.value.length < 5 ? { minlength: { requiredLength: 5, actualLength: 2 } } : null),
    });
    fixture.componentRef.setInput('control', minCtrl);
    expect(comp.errorMessage()).toBe('global.input.error.minLength');

    const maxCtrl = new FormControl('toolongvalue', {
      validators: c => (c.value.length > 5 ? { maxlength: { requiredLength: 5, actualLength: 12 } } : null),
    });
    fixture.componentRef.setInput('control', maxCtrl);
    expect(comp.errorMessage()).toBe('global.input.error.maxLength');

    const requiredCtrl = new FormControl('');
    requiredCtrl.setErrors({ required: true });
    fixture.componentRef.setInput('control', requiredCtrl);
    fixture.componentRef.setInput('required', true);
    expect(comp.errorMessage()).toBe('global.input.error.required');

    const customCtrl = new FormControl('test', { validators: () => ({ customUnknownError: true }) });
    fixture.componentRef.setInput('control', customCtrl);
    fixture.detectChanges();
    expect(comp.errorMessage()).toBe('Invalid: customUnknownError');
  });
});
