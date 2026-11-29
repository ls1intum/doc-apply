import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { createDialogRefMock } from 'util/dialog-ref.mock';

import { ResearchGroupAdminView } from 'app/usermanagement/research-group/research-group-admin-view/research-group-admin-view.component';
import { ResearchGroupResourceApi } from 'app/generated/api/research-group-resource-api';
import { ResearchGroupAdminDTO, ResearchGroupAdminDTOStatusEnum } from 'app/generated/model/research-group-admin-dto';
import { PageResponseDTOResearchGroupAdminDTO } from 'app/generated/model/page-response-dto-research-group-admin-dto';
import { createTranslateServiceMock, provideTranslateMock, TranslateServiceMock } from 'util/translate.mock';
import { provideToastServiceMock, createToastServiceMock, ToastServiceMock } from 'util/toast-service.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { FilterChange } from 'app/shared/components/atoms/filter-multiselect/filter-multiselect';
import { createDialogServiceMock, DialogServiceMock, provideDialogServiceMock } from 'util/dialog.service.mock';
import { Router } from '@angular/router';
import { TablePageEvent } from 'app/shared/components/organisms/dynamic-table/dynamic-table.component';

describe('ResearchGroupAdminView', () => {
  let component: ResearchGroupAdminView;
  let fixture: ComponentFixture<ResearchGroupAdminView>;
  let mockResearchGroupService: {
    getResearchGroupsForAdmin: ReturnType<typeof vi.fn>;
    activateResearchGroup: ReturnType<typeof vi.fn>;
    denyResearchGroup: ReturnType<typeof vi.fn>;
    withdrawResearchGroup: ReturnType<typeof vi.fn>;
  };
  let mockToastService: ToastServiceMock;
  let mockDialogService: DialogServiceMock;
  let mockTranslateService: TranslateServiceMock;

  const mockResearchGroup1: ResearchGroupAdminDTO = {
    id: 'rg-1',
    professorName: 'Prof. Dr. Smith',
    status: ResearchGroupAdminDTOStatusEnum.Draft,
    researchGroup: 'AI Research Lab',
    createdAt: '2024-01-01T00:00:00.000Z',
  };

  const mockResearchGroup2: ResearchGroupAdminDTO = {
    id: 'rg-2',
    professorName: 'Prof. Dr. Jones',
    status: ResearchGroupAdminDTOStatusEnum.Active,
    researchGroup: 'ML Research Lab',
    createdAt: '2024-01-02T00:00:00.000Z',
  };

  const mockResearchGroup3: ResearchGroupAdminDTO = {
    id: 'rg-3',
    professorName: 'Prof. Dr. Brown',
    status: ResearchGroupAdminDTOStatusEnum.Denied,
    researchGroup: 'Data Science Lab',
    createdAt: '2024-01-03T00:00:00.000Z',
  };

  const mockPageResponse: PageResponseDTOResearchGroupAdminDTO = {
    content: [mockResearchGroup1, mockResearchGroup2, mockResearchGroup3],
    totalElements: 3,
  };

  beforeEach(async () => {
    mockResearchGroupService = {
      getResearchGroupsForAdmin: vi.fn(),
      activateResearchGroup: vi.fn(),
      denyResearchGroup: vi.fn(),
      withdrawResearchGroup: vi.fn(),
    };

    mockToastService = createToastServiceMock();
    mockDialogService = createDialogServiceMock();
    mockTranslateService = createTranslateServiceMock();

    await TestBed.configureTestingModule({
      imports: [ResearchGroupAdminView],
      providers: [
        { provide: ResearchGroupResourceApi, useValue: mockResearchGroupService },
        provideDialogServiceMock(mockDialogService),
        provideTranslateMock(mockTranslateService),
        provideToastServiceMock(mockToastService),
        provideFontAwesomeTesting(),
        { provide: Router, useValue: { navigate: vi.fn(), events: of() } },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(ResearchGroupAdminView);
    component = fixture.componentInstance;
  });

  afterEach(() => {
    vi.clearAllMocks();
  });

  describe('Loading Research Groups', () => {
    it('should load research groups on table emit', async () => {
      mockResearchGroupService.getResearchGroupsForAdmin.mockReturnValue(of(mockPageResponse));

      const event: TablePageEvent = { first: 20, rows: 10 };
      component.loadOnTableEmit(event);
      await Promise.resolve();

      expect(component.page()).toBe(2);
      expect(component.researchGroups()).toEqual(mockPageResponse.content);
      expect(component.totalRecords()).toBe(3);
      expect(mockResearchGroupService.getResearchGroupsForAdmin).toHaveBeenCalledWith(10, 2, [], '', 'state', 'DESC');
    });

    it('should show error toast on load failure', async () => {
      mockResearchGroupService.getResearchGroupsForAdmin.mockReturnValue(throwError(() => new Error('API Error')));

      component.loadOnTableEmit({ first: 0, rows: 10 });
      await Promise.resolve();

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.adminView.errors.loadResearchGroups');
    });
  });

  describe('Search and Filter Handlers', () => {
    it('should reset the page and reload on a changed search and skip the reload for the same search', async () => {
      component.page.set(2);
      mockResearchGroupService.getResearchGroupsForAdmin.mockReturnValue(of(mockPageResponse));

      component.onSearchEmit('test query');
      component.onSearchEmit('test query');
      await Promise.resolve();

      expect(component.page()).toBe(0);
      expect(mockResearchGroupService.getResearchGroupsForAdmin).toHaveBeenCalledOnce();
      expect(mockResearchGroupService.getResearchGroupsForAdmin).toHaveBeenCalledWith(10, 0, [], 'test query', 'state', 'DESC');
    });

    it('should map status filter selectedValues to enum values', async () => {
      mockResearchGroupService.getResearchGroupsForAdmin.mockReturnValue(of(mockPageResponse));

      const filterChange: FilterChange = {
        filterId: 'status',
        selectedValues: ['researchGroup.adminView.groupState.draft', 'researchGroup.adminView.groupState.active'],
      };

      component.onFilterEmit(filterChange);
      await Promise.resolve();

      expect(mockResearchGroupService.getResearchGroupsForAdmin).toHaveBeenCalledWith(10, 0, ['DRAFT', 'ACTIVE'], '', 'state', 'DESC');
    });
  });

  it.each([
    { closedWith: mockResearchGroup1, expectedReloads: 1 },
    { closedWith: undefined, expectedReloads: 0 },
  ])('should reload $expectedReloads times after the create dialog closes', async ({ closedWith, expectedReloads }) => {
    mockDialogService.open.mockReturnValue(createDialogRefMock({ closedWith }));
    mockResearchGroupService.getResearchGroupsForAdmin.mockReturnValue(of(mockPageResponse));

    await component.onCreateResearchGroup();

    expect(mockDialogService.open).toHaveBeenCalledWith(
      expect.anything(),
      expect.objectContaining({ header: 'researchGroup.adminView.createDialog.title', data: { mode: 'admin' } }),
    );
    expect(mockResearchGroupService.getResearchGroupsForAdmin).toHaveBeenCalledTimes(expectedReloads);
  });

  const groupActions: {
    action: 'onApproveResearchGroup' | 'onDenyResearchGroup' | 'onWithdrawResearchGroup';
    apiMethod: 'activateResearchGroup' | 'denyResearchGroup' | 'withdrawResearchGroup';
    keySuffix: string;
  }[] = [
    { action: 'onApproveResearchGroup', apiMethod: 'activateResearchGroup', keySuffix: 'approve' },
    { action: 'onDenyResearchGroup', apiMethod: 'denyResearchGroup', keySuffix: 'deny' },
    { action: 'onWithdrawResearchGroup', apiMethod: 'withdrawResearchGroup', keySuffix: 'withdraw' },
  ];

  it.each(groupActions)(
    'should reload after $action succeeds and show an error without reloading when it fails',
    async ({ action, apiMethod, keySuffix }) => {
      mockResearchGroupService[apiMethod].mockReturnValue(of(void 0));
      mockResearchGroupService.getResearchGroupsForAdmin.mockReturnValue(of(mockPageResponse));

      await component[action]('rg-1');

      expect(mockResearchGroupService[apiMethod]).toHaveBeenCalledWith('rg-1');
      expect(mockToastService.showSuccessKey).toHaveBeenCalledWith(`researchGroup.adminView.success.${keySuffix}`);
      expect(mockResearchGroupService.getResearchGroupsForAdmin).toHaveBeenCalledOnce();

      mockResearchGroupService[apiMethod].mockReturnValue(throwError(() => new Error('API Error')));

      await component[action]('rg-1');

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith(`researchGroup.adminView.errors.${keySuffix}`);
      expect(mockResearchGroupService.getResearchGroupsForAdmin).toHaveBeenCalledOnce();
    },
  );

  describe('Action menu and confirm dialogs', () => {
    it('should build menu items per status and open the matching confirm dialogs', async () => {
      component.researchGroups.set([mockResearchGroup1, mockResearchGroup2, mockResearchGroup3]);
      fixture.detectChanges();

      const manageMembersSpy = vi.spyOn(component, 'onManageMembers');
      const manageImagesSpy = vi.spyOn(component, 'onManageImages');

      const menuMap = component.actionMenuItems();

      const draftItems = menuMap.get('rg-1') ?? [];
      const activeItems = menuMap.get('rg-2') ?? [];
      const deniedItems = menuMap.get('rg-3') ?? [];

      expect(draftItems.map(item => item.label)).toEqual([
        'researchGroup.members.manageMembers',
        'researchGroup.imageLibrary.manageButton',
        'button.confirm',
        'button.deny',
      ]);
      expect(activeItems.map(item => item.label)).toEqual([
        'researchGroup.members.manageMembers',
        'researchGroup.imageLibrary.manageButton',
        'button.withdraw',
      ]);
      expect(deniedItems.map(item => item.label)).toEqual(['researchGroup.imageLibrary.manageButton', 'button.confirm']);

      draftItems.find(item => item.label === 'researchGroup.members.manageMembers')?.command?.();
      expect(manageMembersSpy).toHaveBeenCalledWith('rg-1');

      draftItems.find(item => item.label === 'researchGroup.imageLibrary.manageButton')?.command?.();
      expect(manageImagesSpy).toHaveBeenCalledWith('rg-1', 'AI Research Lab');

      draftItems.find(item => item.label === 'button.confirm')?.command?.();
      expect(component.currentResearchGroupId()).toBe('rg-1');
      expect(component.showApproveDialog()).toBe(true);
      component.showApproveDialog.set(false);

      draftItems.find(item => item.label === 'button.deny')?.command?.();
      expect(component.showDenyDialog()).toBe(true);

      activeItems.find(item => item.label === 'button.withdraw')?.command?.();
      expect(component.showWithdrawDialog()).toBe(true);
    });

    it('should run the confirmed action only when a research group is selected', () => {
      const approveSpy = vi.spyOn(component, 'onApproveResearchGroup').mockResolvedValue(undefined);
      const denySpy = vi.spyOn(component, 'onDenyResearchGroup').mockResolvedValue(undefined);
      const withdrawSpy = vi.spyOn(component, 'onWithdrawResearchGroup').mockResolvedValue(undefined);

      component.onConfirmApprove();
      expect(approveSpy).not.toHaveBeenCalled();

      component.currentResearchGroupId.set('rg-1');
      component.onConfirmApprove();
      expect(approveSpy).toHaveBeenCalledWith('rg-1');

      component.currentResearchGroupId.set('rg-2');
      component.onConfirmDeny();
      expect(denySpy).toHaveBeenCalledWith('rg-2');

      component.currentResearchGroupId.set('rg-3');
      component.onConfirmWithdraw();
      expect(withdrawSpy).toHaveBeenCalledWith('rg-3');
    });
  });
});
