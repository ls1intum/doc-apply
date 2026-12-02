import { TestBed } from '@angular/core/testing';
import { beforeEach, vi } from 'vitest';
import { IdpProvider, KeycloakAuthenticationService } from 'app/core/auth/keycloak-authentication.service';
import type { PasskeyCredentialSummary } from 'app/core/auth/models/auth.model';
import { createKeycloakMock, KeycloakMock, provideKeycloakMock } from 'util/keycloak.mock';
import {
  ApplicationConfigServiceMock,
  createApplicationConfigServiceMock,
  provideApplicationConfigServiceMock,
} from 'util/application-config.service.mock';
import { ToastServiceMock, createToastServiceMock, provideToastServiceMock } from 'util/toast-service.mock';
import { provideTranslateMock } from 'util/translate.mock';

vi.mock('keycloak-js', () => ({
  default: function () {
    return createKeycloakMock();
  },
}));

type PasskeyManagerLike = {
  loginWithPasskey: () => Promise<void>;
  registerPasskey: () => Promise<void>;
  listPasskeys: () => Promise<PasskeyCredentialSummary[]>;
  removePasskey: (id: string) => Promise<void>;
};

type KeycloakAuthenticationServiceInternals = {
  createKeycloakClient: () => KeycloakMock;
  getPasskeyManager: () => PasskeyManagerLike;
  refreshKeycloakSessionFromBrowser: () => Promise<void>;
  redirectAfterPasskeyLogin: (redirectUri?: string) => void;
};

const KEYCLOAK_SESSION_HINT_KEY = 'docApply.keycloakSession';

describe('KeycloakAuthenticationService', () => {
  let service: KeycloakAuthenticationService;
  let keycloakInstance: KeycloakMock;
  let applicationConfigService: ApplicationConfigServiceMock;
  let serviceInternals: KeycloakAuthenticationServiceInternals;
  let toastService: ToastServiceMock;

  beforeEach(() => {
    vi.resetAllMocks();
    localStorage.setItem(KEYCLOAK_SESSION_HINT_KEY, 'true');
    keycloakInstance = createKeycloakMock();
    applicationConfigService = createApplicationConfigServiceMock();
    toastService = createToastServiceMock();
    TestBed.configureTestingModule({
      providers: [
        KeycloakAuthenticationService,
        provideApplicationConfigServiceMock(applicationConfigService),
        provideKeycloakMock(keycloakInstance),
        provideToastServiceMock(toastService),
        provideTranslateMock(),
      ],
    });
    service = TestBed.inject(KeycloakAuthenticationService);
    serviceInternals = service as unknown as KeycloakAuthenticationServiceInternals;
    service['keycloak'] = keycloakInstance as unknown as (typeof service)['keycloak'];
    vi.spyOn(serviceInternals, 'createKeycloakClient').mockReturnValue(keycloakInstance);
  });

  afterEach(() => {
    sessionStorage.clear();
    localStorage.clear();
    vi.unstubAllGlobals();
    vi.clearAllMocks();
  });

  describe('initialization', () => {
    it('should return true when init resolves and the user is authenticated', async () => {
      keycloakInstance.authenticated = true;
      keycloakInstance.init.mockResolvedValue(true);
      const result = await runSilently(() => service.init());
      expect(result).toBe(true);
    });

    it('should neither start a session nor sign in when Keycloak is not configured', async () => {
      applicationConfigService.keycloak = { url: '', tumLoginRealm: '', clientId: '', relyingPartyId: '' };
      const consoleWarnSpy = vi.spyOn(console, 'warn').mockImplementation(() => {});

      expect(await service.init()).toBe(false);
      await service.loginWithProvider('TUM' as IdpProvider);

      expect(keycloakInstance.init).not.toHaveBeenCalled();
      expect(keycloakInstance.login).not.toHaveBeenCalled();
      expect(toastService.showError).toHaveBeenCalledOnce();
      consoleWarnSpy.mockRestore();
    });

    it('should skip the session check when this browser never signed in through Keycloak', async () => {
      localStorage.removeItem(KEYCLOAK_SESSION_HINT_KEY);

      const result = await service.init();

      expect(result).toBe(false);
      expect(keycloakInstance.init).not.toHaveBeenCalled();
    });

    it('should check for a session when Keycloak redirects back after a login', async () => {
      localStorage.removeItem(KEYCLOAK_SESSION_HINT_KEY);
      const originalUrl = window.location.href;
      window.history.replaceState(window.history.state, '', '/#state=abc&code=xyz');
      keycloakInstance.authenticated = true;
      keycloakInstance.init.mockResolvedValue(true);
      vi.spyOn(service, 'ensureFreshToken').mockResolvedValue();

      const result = await service.init();

      window.history.replaceState(window.history.state, '', originalUrl);
      expect(keycloakInstance.init).toHaveBeenCalledOnce();
      expect(result).toBe(true);
    });

    it.each([
      { description: 'remember the session when Keycloak authenticates', outcome: 'authenticated', expectedHint: 'true' },
      { description: 'forget the session when Keycloak finds none', outcome: 'unauthenticated', expectedHint: undefined },
      { description: 'keep the session hint when Keycloak cannot be reached', outcome: 'error', expectedHint: 'true' },
    ])('should $description', async ({ outcome, expectedHint }) => {
      keycloakInstance.authenticated = outcome === 'authenticated';
      if (outcome === 'error') {
        keycloakInstance.init.mockRejectedValue(new Error('Timeout when waiting for 3rd party check iframe message.'));
      } else {
        keycloakInstance.init.mockResolvedValue(outcome === 'authenticated');
      }
      vi.spyOn(service, 'ensureFreshToken').mockResolvedValue();

      await runSilently(() => service.init());

      expect(localStorage.getItem(KEYCLOAK_SESSION_HINT_KEY) ?? undefined).toBe(expectedHint);
    });

    it('should handle init error and return false', async () => {
      keycloakInstance.init.mockRejectedValue(new Error('Init failed'));
      const consoleErrorSpy = vi.spyOn(console, 'error').mockImplementation(() => {});

      const result = await service.init();

      expect(result).toBe(false);
      expect(consoleErrorSpy).not.toHaveBeenCalled();
      consoleErrorSpy.mockRestore();
    });
  });

  describe('login with providers', () => {
    it('should reject an origin-prefix domain and fall back to origin', async () => {
      await service.loginWithProvider(IdpProvider.Google, window.location.origin + '.evil.com/phish');
      expect(keycloakInstance.login).toHaveBeenCalledWith(
        expect.objectContaining({ redirectUri: expect.not.stringContaining('evil.com') }),
      );
      expect(keycloakInstance.login).toHaveBeenCalledWith(
        expect.objectContaining({ redirectUri: expect.stringContaining(window.location.origin) }),
      );
    });

    it('should allow same-origin absolute redirect URIs', async () => {
      const sameOriginUri = window.location.origin + '/jobs';
      await service.loginWithProvider(IdpProvider.Google, sameOriginUri);
      expect(keycloakInstance.login).toHaveBeenCalledWith(expect.objectContaining({ redirectUri: sameOriginUri }));
    });
  });

  describe('token refresh', () => {
    it('should handle token refresh errors gracefully', async () => {
      keycloakInstance.authenticated = true;
      keycloakInstance.updateToken.mockRejectedValue(new Error('Token refresh failed'));
      const consoleErrorSpy = vi.spyOn(console, 'warn').mockImplementation(() => {});
      const logoutSpy = vi.spyOn(service, 'logout').mockResolvedValue();

      await expect(service.ensureFreshToken()).rejects.toThrow('Token refresh failed');

      expect(consoleErrorSpy).toHaveBeenCalledWith('Failed to refresh token, logging out...', expect.any(Error));
      expect(logoutSpy).toHaveBeenCalledOnce();
      consoleErrorSpy.mockRestore();
      logoutSpy.mockRestore();
    });

    it('should not start new refresh if already in flight', async () => {
      keycloakInstance.authenticated = true;
      const firstRefresh = service.ensureFreshToken();
      const secondRefresh = service.ensureFreshToken();

      await Promise.all([firstRefresh, secondRefresh]);

      expect(keycloakInstance.updateToken).toHaveBeenCalledExactlyOnceWith(20);
    });
  });

  it('should call ensureFreshToken on visibility/focus/online events', () => {
    const ensureFreshTokenSpy = vi.spyOn(service, 'ensureFreshToken').mockResolvedValue();
    Object.defineProperty(document, 'hidden', { value: false, configurable: true });

    (service as unknown as { bindWindowListeners(): void }).bindWindowListeners();

    document.dispatchEvent(new Event('visibilitychange'));
    window.dispatchEvent(new Event('focus'));
    window.dispatchEvent(new Event('online'));

    expect(ensureFreshTokenSpy).toHaveBeenCalledTimes(3);
    ensureFreshTokenSpy.mockRestore();
  });

  describe('logout', () => {
    it('should call keycloak logout and forget the session when authenticated', async () => {
      keycloakInstance.authenticated = true;
      await service.logout();
      expect(keycloakInstance.logout).toHaveBeenCalledOnce();
      expect(localStorage.getItem(KEYCLOAK_SESSION_HINT_KEY) ?? undefined).toBeUndefined();
    });

    it('should not call keycloak logout when not authenticated', async () => {
      keycloakInstance.authenticated = false;
      await service.logout();
      expect(keycloakInstance.logout).not.toHaveBeenCalled();
    });

    it('should accept a relative URI as redirect', async () => {
      keycloakInstance.authenticated = true;
      await service.logout('/custom-redirect');

      expect(keycloakInstance.logout).toHaveBeenCalledWith(
        expect.objectContaining({ redirectUri: expect.stringContaining('/custom-redirect') }),
      );
    });

    it('should reject external redirect URIs and fall back to origin', async () => {
      keycloakInstance.authenticated = true;
      await service.logout('https://external.com/redirect');

      expect(keycloakInstance.logout).toHaveBeenCalledWith(
        expect.objectContaining({ redirectUri: expect.not.stringContaining('external.com') }),
      );
    });
  });

  describe('passkey delegation', () => {
    let passkeyManager: PasskeyManagerLike;

    beforeEach(() => {
      passkeyManager = {
        loginWithPasskey: vi.fn().mockResolvedValue(undefined),
        registerPasskey: vi.fn().mockResolvedValue(undefined),
        listPasskeys: vi.fn().mockResolvedValue([]),
        removePasskey: vi.fn().mockResolvedValue(undefined),
      };
      vi.spyOn(serviceInternals, 'getPasskeyManager').mockReturnValue(passkeyManager);
    });

    it('should delegate passkey login and redirect', async () => {
      const refreshSpy = vi.spyOn(serviceInternals, 'refreshKeycloakSessionFromBrowser').mockResolvedValue(undefined);
      const redirectSpy = vi.spyOn(serviceInternals, 'redirectAfterPasskeyLogin').mockImplementation(() => {});

      await service.loginWithPasskey('/after-login');

      expect(passkeyManager.loginWithPasskey).toHaveBeenCalledOnce();
      expect(refreshSpy).toHaveBeenCalledOnce();
      expect(redirectSpy).toHaveBeenCalledWith('/after-login');
    });
  });
});
