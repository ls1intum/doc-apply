import { TestBed } from '@angular/core/testing';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { ToastComponent } from 'app/shared/components/atoms/toast/toast.component';
import { provideTranslateMock } from 'util/translate.mock';
import { ToastService } from 'app/service/toast-service';
import { TranslateService } from '@ngx-translate/core';

describe('ToastService', () => {
  let service: ToastService;
  let showSpy: ReturnType<typeof vi.spyOn>;
  let translateMock: TranslateService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [ToastService, provideTranslateMock()],
    });

    showSpy = vi.spyOn(ToastComponent.prototype, 'show');
    service = TestBed.inject(ToastService);
    translateMock = TestBed.inject(TranslateService);

    vi.spyOn(translateMock, 'instant');

    document.body.querySelectorAll('jhi-toast').forEach(el => el.remove());
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it.each([
    ['showSuccess', 'success'],
    ['showWarn', 'warn'],
  ] as const)('should show a toast with %s severity passing summary/detail/life', (method, severity) => {
    service[method]({ summary: 'S', detail: 'D', life: 5000 });
    expect(showSpy).toHaveBeenCalledWith({ severity, summary: 'S', detail: 'D', life: 5000 });
  });

  it.each([
    ['showSuccessKey', 'success', 3000],
    ['showErrorKey', 'error', 6000],
  ] as const)('should translate base key and show %s toast', (method, severity, life) => {
    const params = { name: 'John' };
    service[method]('app.message.x', params);
    expect(showSpy).toHaveBeenCalledWith({
      severity,
      life,
      summary: 'app.message.x.summary',
      detail: 'app.message.x.detail',
    });
    expect(translateMock.instant).toHaveBeenCalledWith('app.message.x.summary', params);
    expect(translateMock.instant).toHaveBeenCalledWith('app.message.x.detail', params);
  });

  it('should respect an explicit life override on the message', () => {
    service.showError({ summary: 'Boom', life: 1000 });
    expect(showSpy).toHaveBeenCalledWith({ severity: 'error', life: 1000, summary: 'Boom' });
  });
});
