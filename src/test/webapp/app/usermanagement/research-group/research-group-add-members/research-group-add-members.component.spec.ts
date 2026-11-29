import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError, Observable } from 'rxjs';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { HttpErrorResponse } from '@angular/common/http';

import { ResearchGroupAddMembersComponent } from 'app/usermanagement/research-group/research-group-add-members/research-group-add-members.component';
import { ResearchGroupResourceApi } from 'app/generated/api/research-group-resource-api';
import { UserResourceApi } from 'app/generated/api/user-resource-api';
import { PageResponseDTOUserShortDTO } from 'app/generated/model/page-response-dto-user-short-dto';
import { provideTranslateMock } from 'util/translate.mock';
import { provideToastServiceMock, createToastServiceMock, ToastServiceMock } from 'util/toast-service.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { createDialogRefMock, DialogRefMock, provideDialogDataMock, provideDialogRefMock, DialogDataMock } from 'util/dialog-ref.mock';
import { KeycloakUserDTO } from 'app/generated/model/keycloak-user-dto';
import { UserShortDTORolesEnum } from 'app/generated/model/user-short-dto';
import { provideHttpClientMock } from 'util/http-client.mock';
import { AccountServiceMock, createAccountServiceMock, provideAccountServiceMock } from 'util/account.service.mock';

describe('ResearchGroupAddMembersComponent', () => {
  let component: ResearchGroupAddMembersComponent;
  let fixture: ComponentFixture<ResearchGroupAddMembersComponent>;
  let mockUserService: {
    getAvailableUsersForResearchGroup: ReturnType<typeof vi.fn>;
  };
  let mockResearchGroupService: {
    addMembersToResearchGroup: ReturnType<typeof vi.fn>;
  };
  let mockDialogRef: DialogRefMock;
  let mockDialogConfig: DialogDataMock;
  let mockToastService: ToastServiceMock;
  let mockAccountService: AccountServiceMock;

  const mockUser1: KeycloakUserDTO = {
    id: 'user-1',
    firstName: 'John',
    lastName: 'Doe',
    email: 'john.doe@example.com',
    username: 'johndoe',
  };

  const mockUser2: KeycloakUserDTO = {
    id: 'user-2',
    firstName: 'Jane',
    lastName: 'Smith',
    email: 'jane.smith@example.com',
    username: 'janesmith',
  };

  const mockPageResponse: PageResponseDTOUserShortDTO = {
    content: [mockUser1, mockUser2],
    totalElements: 2,
  };

  const withDisplayName = (user: KeycloakUserDTO) => ({
    email: user.email,
    firstName: user.firstName,
    id: user.id,
    lastName: user.lastName,
    universityId: user.universityId,
    displayName: `${user.firstName ?? ''} ${user.lastName ?? ''}`.trim(),
  });

  const withoutId = (user: KeycloakUserDTO): KeycloakUserDTO => ({
    email: user.email,
    firstName: user.firstName,
    id: undefined,
    lastName: user.lastName,
    universityId: user.universityId,
    username: user.username,
  });

  beforeEach(async () => {
    mockUserService = {
      getAvailableUsersForResearchGroup: vi.fn().mockReturnValue(of({ content: [], totalElements: 0 })),
    };

    mockResearchGroupService = {
      addMembersToResearchGroup: vi.fn(),
    };

    mockDialogRef = createDialogRefMock();

    mockDialogConfig = {
      data: {
        researchGroupId: 'research-group-1',
      },
    };

    mockToastService = createToastServiceMock();
    mockAccountService = createAccountServiceMock();

    await TestBed.configureTestingModule({
      imports: [ResearchGroupAddMembersComponent],
      providers: [
        { provide: UserResourceApi, useValue: mockUserService },
        { provide: ResearchGroupResourceApi, useValue: mockResearchGroupService },
        provideHttpClientMock(),
        provideDialogRefMock(mockDialogRef),
        provideDialogDataMock(mockDialogConfig),
        provideToastServiceMock(mockToastService),
        provideAccountServiceMock(mockAccountService),
        provideTranslateMock(),
        provideFontAwesomeTesting(),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(ResearchGroupAddMembersComponent);
    component = fixture.componentInstance;
  });

  afterEach(() => {
    vi.clearAllMocks();
  });

  describe('Load users', () => {
    it('should load available users when a search query is provided', async () => {
      vi.clearAllMocks();
      mockUserService.getAvailableUsersForResearchGroup.mockReturnValue(of(mockPageResponse));

      await component.loadAvailableUsers('john');

      expect(component.users()).toEqual((mockPageResponse.content ?? []).map(withDisplayName));
      expect(component.totalRecords()).toBe(mockPageResponse.totalElements);
      expect(mockUserService.getAvailableUsersForResearchGroup).toHaveBeenCalledWith(5, 0, 'john', 'research-group-1');
    });

    it('should show error toast when loading users fails', async () => {
      vi.clearAllMocks();
      mockUserService.getAvailableUsersForResearchGroup.mockReturnValue(throwError(() => new Error('API Error')));

      await component.loadAvailableUsers('john');

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.members.toastMessages.loadUsersFailed');
    });

    it('should reset the page and reload on a changed query and skip the reload for the same query', async () => {
      component.page.set(2);
      component.searchQuery.set('old-query');
      vi.clearAllMocks();
      mockUserService.getAvailableUsersForResearchGroup.mockReturnValue(of(mockPageResponse));

      component.onSearch('new-query');
      component.onSearch('new-query');
      await Promise.resolve();

      expect(component.page()).toBe(0);
      expect(mockUserService.getAvailableUsersForResearchGroup).toHaveBeenCalledOnce();
      expect(mockUserService.getAvailableUsersForResearchGroup).toHaveBeenCalledWith(5, 0, 'new-query', 'research-group-1');
    });

    it('should skip the server for short queries and clear previous results for an empty query', async () => {
      component.users.set([withDisplayName(mockUser1)]);
      component.totalRecords.set(1);
      vi.clearAllMocks();

      await component.loadAvailableUsers('ab');
      expect(component.users()).toEqual([withDisplayName(mockUser1)]);

      await component.loadAvailableUsers();

      expect(component.users()).toEqual([]);
      expect(component.totalRecords()).toBe(0);
      expect(mockUserService.getAvailableUsersForResearchGroup).not.toHaveBeenCalled();
    });

    it('should ignore stale requests and only apply the latest result', async () => {
      vi.clearAllMocks();

      let firstSubscriber: { next: (value: PageResponseDTOUserShortDTO) => void; complete: () => void } | undefined;
      const first$ = new Observable<PageResponseDTOUserShortDTO>(sub => {
        firstSubscriber = sub;
      });

      let secondSubscriber: { next: (value: PageResponseDTOUserShortDTO) => void; complete: () => void } | undefined;
      const second$ = new Observable<PageResponseDTOUserShortDTO>(sub => {
        secondSubscriber = sub;
      });

      mockUserService.getAvailableUsersForResearchGroup.mockReturnValueOnce(first$).mockReturnValueOnce(second$);

      const p1 = component.loadAvailableUsers('wag');
      const p2 = component.loadAvailableUsers('wagne');

      if (secondSubscriber) {
        secondSubscriber.next({ content: [mockUser2], totalElements: 1 });
        secondSubscriber.complete();
      }
      await p2;

      expect(component.users()).toEqual([withDisplayName(mockUser2)]);

      if (firstSubscriber) {
        firstSubscriber.next({ content: [mockUser1], totalElements: 1 });
        firstSubscriber.complete();
      }
      await p1;

      expect(component.users()).toEqual([withDisplayName(mockUser2)]);
      expect(mockToastService.showErrorKey).not.toHaveBeenCalled();
    });
  });

  it('should load the requested page and keep the selection across page changes', async () => {
    vi.clearAllMocks();
    component.toggleUserSelection(mockUser1);
    mockUserService.getAvailableUsersForResearchGroup.mockReturnValue(of(mockPageResponse));
    component.searchQuery.set('test-search');

    component.onPageChange(2);
    await Promise.resolve();

    expect(mockUserService.getAvailableUsersForResearchGroup).toHaveBeenCalledWith(5, 2, 'test-search', 'research-group-1');
    expect(component.isUserSelected(mockUser1)).toBe(true);
  });

  describe('User Selection', () => {
    it('should toggle user selection on and off and support multiple selections', () => {
      component.toggleUserSelection(mockUser1);
      expect(component.selectedUserCount()).toBe(1);
      expect(component.isUserSelected(mockUser1)).toBe(true);

      component.toggleUserSelection(mockUser2);
      expect(component.selectedUserCount()).toBe(2);

      component.toggleUserSelection(mockUser1);
      expect(component.selectedUserCount()).toBe(1);
      expect(component.isUserSelected(mockUser1)).toBe(false);
    });

    it('should show error toast when toggling user with undefined id', () => {
      component.toggleUserSelection(withoutId(mockUser1));

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.members.toastMessages.invalidUser');
      expect(component.selectedUserCount()).toBe(0);
    });
  });

  describe('Dialog Actions', () => {
    it('should add members successfully and close dialog with true', async () => {
      component.toggleUserSelection(mockUser1);
      component.toggleUserSelection(mockUser2);
      mockResearchGroupService.addMembersToResearchGroup.mockReturnValue(of(void 0));

      await component.onAddMembers();

      expect(mockResearchGroupService.addMembersToResearchGroup).toHaveBeenCalledWith({
        keycloakUsers: [mockUser1, mockUser2],
        researchGroupId: 'research-group-1',
        role: 'EMPLOYEE',
      });
      expect(mockToastService.showSuccessKey).toHaveBeenCalledWith('researchGroup.members.toastMessages.addMembersSuccess');
      expect(mockDialogRef.close).toHaveBeenCalledWith(true);
    });

    it.each([
      { label: 'a generic error', error: new Error('API Error'), expectedKey: 'addMembersFailed' },
      {
        label: 'an already-member error',
        error: new HttpErrorResponse({
          error: { message: "User with universityId 'ab12abc' is already a member of research group." },
          status: 400,
        }),
        expectedKey: 'addMembersFailedAlreadyMember',
      },
      {
        label: 'an invalid-university-id error',
        error: new HttpErrorResponse({ error: { message: 'User does not have a valid universityId' }, status: 400 }),
        expectedKey: 'addMembersFailedInvalidUniversityId',
      },
    ])('should show the matching toast and close with false for $label', async ({ error, expectedKey }) => {
      component.toggleUserSelection(mockUser1);
      mockResearchGroupService.addMembersToResearchGroup.mockReturnValue(throwError(() => error));

      await component.onAddMembers();

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith(`researchGroup.members.toastMessages.${expectedKey}`);
      expect(mockDialogRef.close).toHaveBeenCalledWith(false);
    });
  });

  describe('Role Selection', () => {
    it('should pass the selected role through to the add-members API call', async () => {
      component.toggleUserSelection(mockUser1);
      component.toggleUserSelection(mockUser2);
      component.onRoleChange({ value: 'PROFESSOR', name: 'manageUsersPage.roles.PROFESSOR' });
      mockResearchGroupService.addMembersToResearchGroup.mockReturnValue(of(void 0));

      await component.onAddMembers();

      expect(mockResearchGroupService.addMembersToResearchGroup).toHaveBeenCalledWith(expect.objectContaining({ role: 'PROFESSOR' }));
    });

    it.each([
      { role: UserShortDTORolesEnum.Professor, expected: false },
      { role: UserShortDTORolesEnum.Admin, expected: true },
    ])('should only offer the role picker to admins ($role)', ({ role, expected }) => {
      mockAccountService.setAuthorities([role]);

      expect(component.canChooseRole()).toBe(expected);
    });
  });
});
