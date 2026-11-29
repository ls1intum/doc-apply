import { ComponentFixture, TestBed } from '@angular/core/testing';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { createDialogRefMock } from 'util/dialog-ref.mock';
import { of, throwError } from 'rxjs';

import { ResearchGroupMembersComponent } from 'app/usermanagement/research-group/research-group-members/research-group-members.component';
import { UserShortDTO, UserShortDTORolesEnum } from 'app/generated/model/user-short-dto';
import { PageResponseDTOUserShortDTO } from 'app/generated/model/page-response-dto-user-short-dto';
import { provideTranslateMock } from 'util/translate.mock';
import { provideToastServiceMock, createToastServiceMock } from 'util/toast-service.mock';
import { createDialogServiceMock, DialogServiceMock, provideDialogServiceMock } from 'util/dialog.service.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { createAccountServiceMock, provideAccountServiceMock } from 'util/account.service.mock';
import { ActivatedRouteMock, createActivatedRouteMock, provideActivatedRouteMock } from 'util/activated-route.mock';
import { createRouterMock, provideRouterMock, RouterMock } from 'util/router.mock';
import {
  createResearchGroupResourceApiMock,
  provideResearchGroupResourceApiMock,
  ResearchGroupResourceApiMock,
} from 'util/research-group-resource-api.service.mock';

describe('ResearchGroupMembersComponent', () => {
  let dialogServiceMock: DialogServiceMock;
  let component: ResearchGroupMembersComponent;
  let fixture: ComponentFixture<ResearchGroupMembersComponent>;
  let mockResearchGroupApi: ResearchGroupResourceApiMock;
  let mockToastService: ReturnType<typeof createToastServiceMock>;
  let mockAccountService: ReturnType<typeof createAccountServiceMock>;
  let mockActivatedRoute: ActivatedRouteMock;
  let mockRouter: RouterMock;

  const mockUserData: UserShortDTO = {
    userId: 'user-1',
    firstName: 'John',
    lastName: 'Doe',
    roles: [UserShortDTORolesEnum.Professor],
  };

  const mockCurrentUser: UserShortDTO = {
    userId: 'current-user',
    firstName: 'Current',
    lastName: 'User',
    roles: [UserShortDTORolesEnum.Admin],
  };

  const mockPageResponse: PageResponseDTOUserShortDTO = {
    content: [mockUserData, mockCurrentUser],
    totalElements: 2,
  };

  beforeEach(async () => {
    mockResearchGroupApi = createResearchGroupResourceApiMock();
    mockResearchGroupApi.getResearchGroupMembers.mockReturnValue(of({ content: [], totalElements: 0 }));
    mockResearchGroupApi.getResearchGroupMembersById.mockReturnValue(of({ content: [], totalElements: 0 }));
    mockActivatedRoute = createActivatedRouteMock();
    mockToastService = createToastServiceMock();
    mockAccountService = createAccountServiceMock();
    mockAccountService.user.set({ id: 'current-user', name: 'Current User', email: 'test@test.com', authorities: [] });
    mockRouter = createRouterMock();

    dialogServiceMock = createDialogServiceMock();

    await TestBed.configureTestingModule({
      imports: [ResearchGroupMembersComponent],
      providers: [
        provideResearchGroupResourceApiMock(mockResearchGroupApi),
        provideAccountServiceMock(mockAccountService),
        provideDialogServiceMock(dialogServiceMock),
        provideToastServiceMock(mockToastService),
        provideTranslateMock(),
        provideFontAwesomeTesting(),
        provideActivatedRouteMock(mockActivatedRoute),
        provideRouterMock(mockRouter),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(ResearchGroupMembersComponent);
    component = fixture.componentInstance;
    vi.clearAllMocks();
  });

  afterEach(() => {
    vi.clearAllMocks();
  });

  const routeCases: { description: string; params: Record<string, string>; queryParams: Record<string, string>; expectedId?: string }[] = [
    { description: 'own group without an id', params: {}, queryParams: {}, expectedId: undefined },
    { description: 'route param id', params: { id: '123' }, queryParams: {}, expectedId: '123' },
    { description: 'researchGroupId query param', params: {}, queryParams: { researchGroupId: '456' }, expectedId: '456' },
  ];

  it.each(routeCases)('should load the members of the $description', ({ params, queryParams, expectedId }) => {
    mockResearchGroupApi.getResearchGroupMembers.mockReturnValue(of(mockPageResponse));
    mockResearchGroupApi.getResearchGroupMembersById.mockReturnValue(of(mockPageResponse));
    mockActivatedRoute.setQueryParams(queryParams);
    mockActivatedRoute.setParams(params);

    fixture.detectChanges();

    if (expectedId === undefined) {
      expect(mockResearchGroupApi.getResearchGroupMembers).toHaveBeenCalledWith(10, 0);
      expect(mockResearchGroupApi.getResearchGroupMembersById).not.toHaveBeenCalled();
    } else {
      expect(mockResearchGroupApi.getResearchGroupMembersById).toHaveBeenCalledWith(expectedId, 10, 0);
      expect(mockResearchGroupApi.getResearchGroupMembers).not.toHaveBeenCalled();
    }
  });

  it('should show error toast when loading members fails', async () => {
    mockResearchGroupApi.getResearchGroupMembers.mockReturnValue(throwError(() => new Error('API Error')));

    await component.loadMembers();

    expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.members.toastMessages.loadFailed');
  });

  it('should remove member and reload', async () => {
    mockResearchGroupApi.removeMemberFromResearchGroup.mockReturnValue(of(void 0));
    mockResearchGroupApi.getResearchGroupMembers.mockReturnValue(of(mockPageResponse));

    await component.removeMember(mockUserData);

    expect(mockResearchGroupApi.removeMemberFromResearchGroup).toHaveBeenCalledWith('user-1');
    expect(mockToastService.showSuccessKey).toHaveBeenCalledWith('researchGroup.members.toastMessages.removeSuccess', {
      memberName: 'John Doe',
    });
    expect(mockResearchGroupApi.getResearchGroupMembers).toHaveBeenCalledWith(10, 0);
  });

  it('should show error toast and not reload when remove fails', async () => {
    mockResearchGroupApi.removeMemberFromResearchGroup.mockReturnValue(throwError(() => new Error('API Error')));

    await component.removeMember(mockUserData);

    expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.members.toastMessages.removeFailed', {
      memberName: 'John Doe',
    });
    expect(mockResearchGroupApi.getResearchGroupMembers).not.toHaveBeenCalled();
  });

  it('should transform members data and prevent removing the current user', () => {
    component.members.set([mockUserData, mockCurrentUser]);

    const tableData = component.tableData();

    expect(tableData[0]).toEqual({
      userId: 'user-1',
      firstName: 'John',
      lastName: 'Doe',
      roles: [UserShortDTORolesEnum.Professor],
      name: 'John Doe',
      role: 'Professor',
      isCurrentUser: false,
      canRemove: true,
    });
    expect(tableData[1].isCurrentUser).toBe(true);
    expect(tableData[1].canRemove).toBe(false);
  });

  it('should not allow employee to remove members regardless of target role', () => {
    mockAccountService.user.update(user => {
      if (!user) return user;
      return { id: user.id, name: user.name, email: user.email, authorities: [UserShortDTORolesEnum.Employee] };
    });
    component.members.set([
      { userId: 'user-1', firstName: 'John', lastName: 'Doe', roles: [UserShortDTORolesEnum.Professor] },
      { userId: 'user-2', firstName: 'Jane', lastName: 'Smith', roles: [UserShortDTORolesEnum.Employee] },
    ]);

    const rows = component.tableData();

    expect(rows[0].canRemove).toBe(false);
    expect(rows[1].canRemove).toBe(false);
  });

  it.each([
    { closedWith: true, expectedReloads: 1 },
    { closedWith: false, expectedReloads: 0 },
  ])(
    'should reload members $expectedReloads times when the add members dialog closes with $closedWith',
    async ({ closedWith, expectedReloads }) => {
      mockResearchGroupApi.getResearchGroupMembers.mockReturnValue(of(mockPageResponse));
      fixture.detectChanges();
      vi.clearAllMocks();
      dialogServiceMock.open.mockReturnValue(createDialogRefMock({ closedWith }));

      await component.openAddMembersModal();

      expect(mockResearchGroupApi.getResearchGroupMembers).toHaveBeenCalledTimes(expectedReloads);
    },
  );
});
