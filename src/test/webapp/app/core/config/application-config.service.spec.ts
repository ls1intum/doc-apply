import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { ApplicationConfigService } from 'app/core/config/application-config.service';
import { provideToastServiceMock } from 'util/toast-service.mock';

describe('ApplicationConfigService', () => {
  let service: ApplicationConfigService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideToastServiceMock()],
    });
    service = TestBed.inject(ApplicationConfigService);
  });

  describe('setAppConfig & getAppConfig', () => {
    it('should store a frozen clone and not the original reference', () => {
      const input = {
        keycloak: {
          url: 'http://kc',
          tumLoginRealm: 'tumidpldap',
          clientId: 'client',
          relyingPartyId: 'localhost',
        },
        otp: { length: 3, ttlSeconds: 120, resendCooldownSeconds: 30 },
      };

      service.setAppConfig(input);

      const stored = service.getAppConfig();
      expect(stored).toEqual(input);
      expect(stored).not.toBe(input);
      expect(Object.isFrozen(stored)).toBe(true);

      input.keycloak.url = 'changed-after-set';
      expect(service.getAppConfig().keycloak?.url).toBe('http://kc');
    });
  });

  describe('convenience getters with defaults', () => {
    it('should return defaults from the keycloak and otp getters when sub-objects are missing', () => {
      service.setAppConfig({});

      expect(service.keycloak).toEqual({ url: '', tumLoginRealm: '', clientId: '', relyingPartyId: '' });
      expect(service.otp).toEqual({ length: 6, ttlSeconds: 900, resendCooldownSeconds: 60 });
    });
  });
});
