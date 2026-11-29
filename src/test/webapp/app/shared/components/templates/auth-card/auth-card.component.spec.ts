import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { AuthCardComponent } from 'app/shared/components/templates/auth-card/auth-card.component';
import {
  AuthOrchestratorServiceMock,
  createAuthOrchestratorServiceMock,
  provideAuthOrchestratorServiceMock,
} from '../../../../../util/auth-orchestrator.service.mock';
import { createHttpClientMock, HttpClientMock, provideHttpClientMock } from '../../../../../util/http-client.mock';
import { createToastServiceMock, provideToastServiceMock, ToastServiceMock } from '../../../../../util/toast-service.mock';
import { provideTranslateMock } from '../../../../../util/translate.mock';
import {
  ApplicationConfigServiceMock,
  createApplicationConfigServiceMock,
  provideApplicationConfigServiceMock,
} from '../../../../../util/application-config.service.mock';
import { provideFontAwesomeTesting } from '../../../../../util/fontawesome.testing';

describe('AuthCardComponent', () => {
  let fixture: ComponentFixture<AuthCardComponent>;

  let authOrchestrator: AuthOrchestratorServiceMock;
  let applicationConfigService: ApplicationConfigServiceMock;
  let toastService: ToastServiceMock;
  let httpClientService: HttpClientMock;

  beforeEach(async () => {
    authOrchestrator = createAuthOrchestratorServiceMock();
    applicationConfigService = createApplicationConfigServiceMock();
    toastService = createToastServiceMock();
    httpClientService = createHttpClientMock();

    TestBed.configureTestingModule({
      imports: [AuthCardComponent],
      providers: [
        provideAuthOrchestratorServiceMock(authOrchestrator),
        provideApplicationConfigServiceMock(applicationConfigService),
        provideToastServiceMock(toastService),
        provideHttpClientMock(httpClientService),
        provideTranslateMock(),
        provideFontAwesomeTesting(),
      ],
    });

    fixture = TestBed.createComponent(AuthCardComponent);

    fixture.detectChanges();
  });

  it.each([
    ['login', 'jhi-login', 'jhi-registration'],
    ['register', 'jhi-registration', 'jhi-login'],
  ] as const)('should show only the %s form for that mode', (mode, shown, hidden) => {
    authOrchestrator.mode.set(mode);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector(shown)).not.toBeNull();
    expect(fixture.nativeElement.querySelector(hidden)).toBeNull();
  });
});
