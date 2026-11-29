import { AccountService } from 'app/core/auth/account.service';
import { of, throwError } from 'rxjs';
import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { createUserResourceApiMock, provideUserResourceApiMock, UserResourceApiMock } from 'util/user-resource-api.service.mock';

describe('AccountService', () => {
  let service: AccountService;
  let api: UserResourceApiMock;

  beforeEach(() => {
    api = createUserResourceApiMock();
    TestBed.configureTestingModule({
      providers: [AccountService, provideUserResourceApiMock(api)],
    });
    service = TestBed.inject(AccountService);
  });

  afterEach(() => {
    vi.clearAllMocks();
  });

  it('should load the user and mark it signed in', async () => {
    api.getCurrentUser.mockReturnValue(
      of({
        userId: 'U1',
        email: 'user@example.com',
        firstName: 'Jane',
        lastName: 'Doe',
        memberships: [{ researchGroupId: 'RG1', name: 'Group' }],
        roles: ['ROLE_USER', 'ROLE_ADMIN'],
      }),
    );
    await service.loadUser();
    expect(service.loaded()).toBe(true);
    const user = service.user();
    expect(user?.id).toBe('U1');
    expect(user?.email).toBe('user@example.com');
    expect(user?.name).toBe('Jane Doe');
    expect(user?.memberships).toEqual([{ researchGroupId: 'RG1', name: 'Group' }]);
    expect(user?.authorities).toEqual(['ROLE_USER', 'ROLE_ADMIN']);
    expect(service.signedIn()).toBe(true);
  });

  it('should treat a response without a user id as signed out', async () => {
    api.getCurrentUser.mockReturnValue(of({ userId: undefined }));
    await service.loadUser();
    expect(service.loaded()).toBe(true);
    expect(service.user()).toBeUndefined();
    expect(service.signedIn()).toBe(false);
  });

  it('should finish loading without a user when the request fails', async () => {
    api.getCurrentUser.mockReturnValue(throwError(() => new Error('fail')));
    const consoleSpy = vi.spyOn(console, 'error').mockImplementation(() => {});
    await service.loadUser();
    expect(service.loaded()).toBe(true);
    expect(service.user()).toBeUndefined();
    consoleSpy.mockRestore();
  });

  it('should report whether the user has any of the required authorities', async () => {
    api.getCurrentUser.mockReturnValue(of({ userId: 'U2', firstName: 'A', lastName: 'B', roles: ['ROLE_USER'] }));
    await service.loadUser();
    expect(service.hasAnyAuthority(['ROLE_USER', 'ROLE_ADMIN'])).toBe(true);
    expect(service.hasAnyAuthority(['ROLE_ADMIN'])).toBe(false);
  });

  it('should trim the new name and reload the user', async () => {
    api.getCurrentUser.mockReturnValue(of({ userId: 'U3', firstName: 'F', lastName: 'L', roles: [] }));
    await service.loadUser();
    api.updateUserName.mockReturnValue(of(void 0));
    const loadSpy = vi.spyOn(service, 'loadUser');
    await service.updateUser('  New  ', '  Name  ');
    expect(api.updateUserName).toHaveBeenCalledWith({ firstName: 'New', lastName: 'Name' });
    expect(loadSpy).toHaveBeenCalledOnce();
  });

  it('should send the trimmed password', async () => {
    api.updatePassword.mockReturnValue(of(void 0));
    await service.updatePassword('  secret  ');
    expect(api.updatePassword).toHaveBeenCalledWith({ newPassword: 'secret' });
  });

  it('should not send a password that is blank after trimming', async () => {
    api.updatePassword.mockReturnValue(of(void 0));
    await service.updatePassword('   ');
    expect(api.updatePassword).not.toHaveBeenCalled();
  });
});
