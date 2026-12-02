import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ToastComponent } from 'app/shared/components/atoms/toast/toast.component';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { provideTranslateMock } from 'util/translate.mock';

describe('ToastComponent', () => {
  let fixture: ComponentFixture<ToastComponent>;

  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      imports: [ToastComponent],
      providers: [provideTranslateMock(), provideFontAwesomeTesting()],
    });
    fixture = TestBed.createComponent(ToastComponent);
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  function toastElements(): HTMLElement[] {
    fixture.detectChanges();
    const host: HTMLElement = fixture.nativeElement;
    return Array.from(host.querySelectorAll<HTMLElement>('.pointer-events-auto'));
  }

  it('should remove a toast once its life has passed', () => {
    fixture.componentInstance.show({ severity: 'info', summary: 'Short', life: 1000 });
    fixture.componentInstance.show({ severity: 'warn', summary: 'Long', life: 5000 });

    vi.advanceTimersByTime(1000);
    const toasts = toastElements();

    expect(toasts).toHaveLength(1);
    expect(toasts[0].textContent).toContain('Long');
  });

  it('should remove a toast when its close button is clicked', () => {
    fixture.componentInstance.show({ severity: 'success', summary: 'Saved', life: 3000 });

    toastElements()[0].querySelector<HTMLButtonElement>('button[aria-label="button.close"]')?.click();

    expect(toastElements()).toHaveLength(0);
  });
});
