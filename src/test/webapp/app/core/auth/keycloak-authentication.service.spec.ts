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

describe('KeycloakAuthenticationService', () => {
  let service: KeycloakAuthenticationService;
  let keycloakInstance: KeycloakMock;
  let applicationConfigService: ApplicationConfigServiceMock;
  let serviceInternals: KeycloakAuthenticationServiceInternals;
  let toastService: ToastServiceMock;

  beforeEach(() => {
    vi.resetAllMocks();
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
    vi.unstubAllGlobals();
    vi.clearAllMocks();
  });

  describe('initialization', () => {
    it.each([
      { description: 'authenticated', authenticated: true, initResolves: true, expected: true },
      { description: 'non-authenticated', authenticated: false, initResolves: false, expected: false },
    ])('should return $expected when init resolves and user is $description', async ({ authenticated, initResolves, expected }) => {
      keycloakInstance.authenticated = authenticated;
      keycloakInstance.init.mockResolvedValue(initResolves);
      const result = await runSilently(() => service.init());
      expect(result).toBe(expected);
    });

    it('should not start a session when Keycloak is not configured', async () => {
      applicationConfigService.keycloak = { url: '', tumLoginRealm: '', clientId: '', relyingPartyId: '' };
      const consoleWarnSpy = vi.spyOn(console, 'warn').mockImplementation(() => {});

      const result = await service.init();

      expect(result).toBe(false);
      expect(keycloakInstance.init).not.toHaveBeenCalled();
      consoleWarnSpy.mockRestore();
    });

    it('should report that signing in is unavailable when Keycloak is not configured', async () => {
      applicationConfigService.keycloak = { url: '', tumLoginRealm: '', clientId: '', relyingPartyId: '' };
      const consoleWarnSpy = vi.spyOn(console, 'warn').mockImplementation(() => {});

      await service.loginWithProvider('TUM' as IdpProvider);

      expect(keycloakInstance.login).not.toHaveBeenCalled();
      expect(toastService.showError).toHaveBeenCalledOnce();
      consoleWarnSpy.mockRestore();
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
    it.each([
      { label: 'external evil URI', uri: 'https://evil.com/phish', shouldNotContain: 'evil.com' },
      { label: 'origin-prefix domain', uri: window.location.origin + '.evil.com/phish', shouldNotContain: 'evil.com' },
    ])('should reject $label and fall back to origin', async ({ uri, shouldNotContain }) => {
      await service.loginWithProvider(IdpProvider.Google, uri);
      expect(keycloakInstance.login).toHaveBeenCalledWith(
        expect.objectContaining({ redirectUri: expect.not.stringContaining(shouldNotContain) }),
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
    it('should refresh token when authenticated', async () => {
      keycloakInstance.authenticated = true;
      await service.ensureFreshToken();
      expect(keycloakInstance.updateToken).toHaveBeenCalledWith(20);
      expect(keycloakInstance.updateToken).toHaveBeenCalledOnce();
    });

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

      expect(keycloakInstance.updateToken).toHaveBeenCalledOnce();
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
    it('should not call keycloak logout when not authenticated', async () => {
      keycloakInstance.authenticated = false;
      await service.logout();
      expect(keycloakInstance.logout).not.toHaveBeenCalled();
    });

    it.each([
      { label: 'custom relative URI', uri: '/custom-redirect', shouldContain: '/custom-redirect' },
      {
        label: 'same-origin absolute URI',
        uri: window.location.origin + '/dashboard',
        shouldContain: window.location.origin + '/dashboard',
      },
    ])('should accept $label as redirect', async ({ uri, shouldContain }) => {
      keycloakInstance.authenticated = true;
      await service.logout(uri);

      expect(keycloakInstance.logout).toHaveBeenCalledWith(
        expect.objectContaining({ redirectUri: expect.stringContaining(shouldContain) }),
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
