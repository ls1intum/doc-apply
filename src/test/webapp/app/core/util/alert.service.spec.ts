import { TestBed, inject } from '@angular/core/testing';
import { vi } from 'vitest';
import { translationNotFoundMessage } from 'app/config/translation.config';
import { Alert, AlertService } from 'app/core/util/alert.service';
import { createTranslateServiceMock, provideTranslateMock } from 'util/translate.mock';

const TRANSLATIONS: Record<string, string> = { 'hello.jhipster': 'Translated message' };

describe('AlertService', () => {
  let extAlerts: Alert[];

  beforeEach(() => {
    const translateServiceMock = createTranslateServiceMock();
    vi.mocked(translateServiceMock.instant).mockImplementation(
      key => TRANSLATIONS[String(key)] ?? `${translationNotFoundMessage}[${String(key)}]`,
    );
    TestBed.configureTestingModule({
      providers: [provideTranslateMock(translateServiceMock)],
    });
    vi.useFakeTimers();
    extAlerts = [];
  });

  it('should add alert to external array when provided', inject([AlertService], (service: AlertService) => {
    service.addAlert({ type: 'success', message: 'Hello' }, extAlerts);

    expect(extAlerts.length).toBe(1);
    expect(service.get().length).toBe(0);
  }));

  it('should close alerts via close handler', inject([AlertService], (service: AlertService) => {
    const alert0 = service.addAlert({ type: 'info', message: 'a' });
    const alert1 = service.addAlert({ type: 'info', message: 'b' });
    expect(service.get().length).toBe(2);

    alert1.close?.(service.get());
    expect(service.get().length).toBe(1);
    alert0.close?.(service.get());
    expect(service.get().length).toBe(0);
  }));

  it('should auto-close alert after default timeout', inject([AlertService], (service: AlertService) => {
    service.addAlert({ type: 'info', message: 'Hello' });
    expect(service.get().length).toBe(1);

    vi.advanceTimersByTime(6000);

    expect(service.get().length).toBe(0);
  }));

  it.each([
    { scenario: 'the translation when the key exists', message: 'Hello', translationKey: 'hello.jhipster', expected: 'Translated message' },
    { scenario: 'the given message when the key is missing', message: 'Hello', translationKey: 'hello.missing', expected: 'Hello' },
    {
      scenario: 'the key when neither translation nor message exist',
      message: undefined,
      translationKey: 'hello.missing',
      expected: 'hello.missing',
    },
  ])('should show $scenario', ({ message, translationKey, expected }) => {
    const service = TestBed.inject(AlertService);

    expect(service.addAlert({ type: 'info', message, translationKey }).message).toBe(expected);
  });
});
