import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, it, expect, vi } from 'vitest';
import { of, throwError } from 'rxjs';

import { AllPositionsPageComponent } from 'app/job/all-positions/all-positions-page.component';
import { AdminCreatedJobDTO, AdminCreatedJobDTOStateEnum } from 'app/generated/model/admin-created-job-dto';
import { PageAdminCreatedJobDTO } from 'app/generated/model/page-admin-created-job-dto';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { provideTranslateMock } from 'util/translate.mock';
import { createJobResourceApiMock, JobResourceApiMock, provideJobResourceApiMock } from 'util/job-resource-api.service.mock';
import {
  createResearchGroupResourceApiMock,
  provideResearchGroupResourceApiMock,
  ResearchGroupResourceApiMock,
} from 'util/research-group-resource-api.service.mock';
import { createUserResourceApiMock, provideUserResourceApiMock, UserResourceApiMock } from 'util/user-resource-api.service.mock';
import { createRouterMock, provideRouterMock, RouterMock } from 'util/router.mock';
import { createToastServiceMock, provideToastServiceMock, ToastServiceMock } from 'util/toast-service.mock';

type AllPositionsPageComponentInternals = {
  loadJobs: () => Promise<void>;
};

describe('AllPositionsPageComponent', () => {
  let fixture: ComponentFixture<AllPositionsPageComponent>;
  let component: AllPositionsPageComponent;
  let internals: AllPositionsPageComponentInternals;

  let router: RouterMock;
  let mockJobApi: JobResourceApiMock;
  let mockRgApi: ResearchGroupResourceApiMock;
  let mockUserApi: UserResourceApiMock;
  let mockToastService: ToastServiceMock;

  /**
   * Creates a second page instance so the constructor loads the filter options again with the current mocks.
   *
   * @returns the freshly created and stabilised component
   */
  async function createFreshComponent(): Promise<AllPositionsPageComponent> {
    const newFixture = TestBed.createComponent(AllPositionsPageComponent);
    newFixture.detectChanges();
    await newFixture.whenStable();
    return newFixture.componentInstance;
  }

  beforeEach(async () => {
    mockJobApi = createJobResourceApiMock();
    mockJobApi.getAllJobs.mockReturnValue(
      of<PageAdminCreatedJobDTO>({
        content: [{ jobId: '1', title: 'Job A', state: AdminCreatedJobDTOStateEnum.Draft } as AdminCreatedJobDTO],
        totalElements: 1,
      }),
    );
    mockJobApi.deleteJob.mockReturnValue(of({}));
    mockJobApi.changeJobState.mockReturnValue(of({}));

    mockRgApi = createResearchGroupResourceApiMock();
    mockRgApi.getResearchGroupsForAdmin.mockReturnValue(of({ content: [{ id: 'r1', researchGroup: 'RG 1' }], totalElements: 1 }));

    mockUserApi = createUserResourceApiMock();
    mockUserApi.getAllProfessors.mockReturnValue(of([{ userId: 'p1', firstName: 'Prof', lastName: 'One' }]));

    mockToastService = createToastServiceMock();
    router = createRouterMock();

    await TestBed.configureTestingModule({
      imports: [AllPositionsPageComponent],
      providers: [
        provideJobResourceApiMock(mockJobApi),
        provideResearchGroupResourceApiMock(mockRgApi),
        provideUserResourceApiMock(mockUserApi),
        provideRouterMock(router),
        provideToastServiceMock(mockToastService),
        provideFontAwesomeTesting(),
        provideTranslateMock(),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(AllPositionsPageComponent);
    component = fixture.componentInstance;
    internals = component as unknown as AllPositionsPageComponentInternals;
    fixture.detectChanges();
    await fixture.whenStable();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('Filter options', () => {
    it('should load research groups and professors and drop entries without an id or name', async () => {
      mockRgApi.getResearchGroupsForAdmin.mockReturnValueOnce(
        of({
          content: [
            { id: 'r1', researchGroup: 'RG 1' },
            { id: '', researchGroup: 'No Id' },
            { id: 'r2', researchGroup: '' },
          ],
          totalElements: 3,
        }),
      );
      mockUserApi.getAllProfessors.mockReturnValueOnce(
        of([
          { userId: 'p1', firstName: 'Prof', lastName: 'One' },
          { userId: '', firstName: 'No', lastName: 'Id' },
          { userId: 'p2', firstName: '', lastName: '' },
        ]),
      );

      const fresh = await createFreshComponent();

      expect(mockRgApi.getResearchGroupsForAdmin).toHaveBeenLastCalledWith(1000, 0);
      expect(fresh.researchGroupOptions()).toEqual([{ id: 'r1', name: 'RG 1' }]);
      expect(fresh.professorOptions()).toEqual([{ id: 'p1', name: 'Prof One' }]);
    });

    it.each([
      { failing: 'research groups', failRg: true },
      { failing: 'professors', failRg: false },
    ])('should show the filter error toast when loading $failing fails', async ({ failRg }) => {
      mockRgApi.getResearchGroupsForAdmin.mockReturnValueOnce(failRg ? throwError(() => new Error('fail')) : of({ content: [] }));
      mockUserApi.getAllProfessors.mockReturnValueOnce(failRg ? of([]) : throwError(() => new Error('fail')));

      await createFreshComponent();

      expect(mockToastService.showErrorKey).toHaveBeenCalledExactlyOnceWith('allPositionsPage.errors.loadFilters');
    });
  });

  describe('Search, filters and paging', () => {
    it('should request the page derived from the table offset', async () => {
      mockJobApi.getAllJobs.mockClear();
      component.loadOnTableEmit({ first: 20, rows: 10 });
      await fixture.whenStable();
      expect(component.page()).toBe(2);
      expect(component.pageSize()).toBe(10);
      expect(mockJobApi.getAllJobs).toHaveBeenCalledOnce();
    });

    it('should reload with the normalized query only when the search changes', () => {
      const loadSpy = vi.spyOn(internals, 'loadJobs').mockResolvedValue();
      component.searchQuery.set('old');
      component.page.set(2);

      component.onSearchEmit('  new   query ');
      component.onSearchEmit(' new query');

      expect(component.searchQuery()).toBe('new query');
      expect(component.page()).toBe(0);
      expect(loadSpy).toHaveBeenCalledOnce();
    });

    it.each<{
      filterId: string;
      values: string[];
      selector: 'selectedStatusFilters' | 'selectedResearchGroupIds' | 'selectedProfessorIds';
      expected: string[];
    }>([
      {
        filterId: 'status',
        values: ['jobState.draft', 'jobState.published'],
        selector: 'selectedStatusFilters',
        expected: [AdminCreatedJobDTOStateEnum.Draft, AdminCreatedJobDTOStateEnum.Published],
      },
      { filterId: 'researchGroup', values: ['RG 1'], selector: 'selectedResearchGroupIds', expected: ['r1'] },
      { filterId: 'professor', values: ['Prof One'], selector: 'selectedProfessorIds', expected: ['p1'] },
    ])('should map the $filterId filter labels to ids and reload', ({ filterId, values, selector, expected }) => {
      const loadSpy = vi.spyOn(internals, 'loadJobs').mockResolvedValue();
      component.onFilterEmit({ filterId, selectedValues: values });
      expect(component[selector]()).toEqual(expected);
      expect(loadSpy).toHaveBeenCalledOnce();
    });
  });

  describe('Load jobs', () => {
    it('should request jobs with the selected filter ids', async () => {
      component.selectedStatusFilters.set([AdminCreatedJobDTOStateEnum.Published]);
      component.selectedResearchGroupIds.set(['r1']);
      component.selectedProfessorIds.set(['p1']);
      mockJobApi.getAllJobs.mockClear();

      await internals.loadJobs();

      expect(mockJobApi.getAllJobs).toHaveBeenCalledExactlyOnceWith(
        component.pageSize(),
        component.page(),
        [AdminCreatedJobDTOStateEnum.Published],
        ['r1'],
        ['p1'],
        component.sortBy(),
        component.sortDirection(),
        component.searchQuery(),
      );
      expect(component.jobs().length).toBe(1);
    });

    it('should show an error toast when loading jobs fails', async () => {
      mockJobApi.getAllJobs.mockReturnValueOnce(throwError(() => new Error('fail')));
      await internals.loadJobs();
      expect(mockToastService.showErrorKey).toHaveBeenCalledExactlyOnceWith('allPositionsPage.errors.loadJobs');
    });
  });

  describe('Job actions', () => {
    it('should delete a job and reload the list', async () => {
      const loadSpy = vi.spyOn(internals, 'loadJobs').mockResolvedValue();
      await component.onDeleteJob('1');
      expect(mockJobApi.deleteJob).toHaveBeenCalledExactlyOnceWith('1');
      expect(mockToastService.showSuccessKey).toHaveBeenCalledExactlyOnceWith('allPositionsPage.toastMessages.deleteJobSuccess');
      expect(loadSpy).toHaveBeenCalledOnce();
    });

    it('should show an error toast when deleting fails', async () => {
      mockJobApi.deleteJob.mockReturnValueOnce(throwError(() => new Error('delete failed')));
      await component.onDeleteJob('1');
      expect(mockToastService.showErrorKey).toHaveBeenCalledExactlyOnceWith('allPositionsPage.toastMessages.deleteJobFailed', {
        detail: 'delete failed',
      });
    });

    it.each([
      { action: 'close', run: () => component.onCloseJob('1'), state: AdminCreatedJobDTOStateEnum.Closed, toast: 'closeJobSuccess' },
      { action: 'reopen', run: () => component.onReopenJob('1'), state: AdminCreatedJobDTOStateEnum.Published, toast: 'reopenJobSuccess' },
    ])('should $action a job and reload the list', async ({ run, state, toast }) => {
      const loadSpy = vi.spyOn(internals, 'loadJobs').mockResolvedValue();
      await run();
      expect(mockJobApi.changeJobState).toHaveBeenCalledExactlyOnceWith('1', state);
      expect(mockToastService.showSuccessKey).toHaveBeenCalledExactlyOnceWith(`allPositionsPage.toastMessages.${toast}`);
      expect(loadSpy).toHaveBeenCalledOnce();
    });

    it('should show an error toast when reopening fails', async () => {
      mockJobApi.changeJobState.mockReturnValueOnce(throwError(() => new Error('boom')));
      await component.onReopenJob('j');
      expect(mockToastService.showErrorKey).toHaveBeenCalledExactlyOnceWith('allPositionsPage.toastMessages.reopenJobFailed', {
        detail: 'boom',
      });
    });
  });

  describe('Confirm actions', () => {
    type ConfirmActionTarget = 'onEditJob' | 'onDeleteJob' | 'onCloseJob' | 'onReopenJob';
    const confirmRows: ReadonlyArray<readonly [string, ConfirmActionTarget, () => void | Promise<void>]> = [
      ['onConfirmEdit', 'onEditJob', () => component.onConfirmEdit()],
      ['onConfirmDelete', 'onDeleteJob', () => component.onConfirmDelete()],
      ['onConfirmClose', 'onCloseJob', () => component.onConfirmClose()],
      ['onConfirmReopen', 'onReopenJob', () => component.onConfirmReopen()],
    ];

    it.each(confirmRows)('should make %s invoke %s with the current job id', async (_name, target, call) => {
      const spy = vi.spyOn(component, target).mockImplementation(() => undefined);
      component.currentJobId.set('job-x');
      await call();
      expect(spy).toHaveBeenCalledExactlyOnceWith('job-x');
    });

    it('should skip every confirm action when no job is selected', async () => {
      const spies = [
        vi.spyOn(component, 'onEditJob').mockImplementation(() => undefined),
        vi.spyOn(component, 'onDeleteJob').mockResolvedValue(),
        vi.spyOn(component, 'onCloseJob').mockResolvedValue(),
        vi.spyOn(component, 'onReopenJob').mockResolvedValue(),
      ];
      component.currentJobId.set('');

      component.onConfirmEdit();
      await component.onConfirmDelete();
      await component.onConfirmClose();
      await component.onConfirmReopen();

      spies.forEach(spy => expect(spy).not.toHaveBeenCalled());
    });
  });

  describe('Job menu items', () => {
    it.each([
      [AdminCreatedJobDTOStateEnum.Draft, ['button.edit', 'button.delete']],
      [AdminCreatedJobDTOStateEnum.Published, ['button.edit', 'button.delete', 'button.close']],
      [AdminCreatedJobDTOStateEnum.Closed, ['button.edit', 'button.delete', 'button.reopen']],
      [AdminCreatedJobDTOStateEnum.ApplicantFound, ['button.edit', 'button.delete', 'button.reopen']],
    ] as const)('should build menu items for %s jobs', (state, expectedLabels) => {
      component.jobs.set([{ jobId: '1', state, title: 'T' } as AdminCreatedJobDTO]);
      const items = component.jobMenuItems().get('1') ?? [];
      expect(items.map(i => i.label)).toEqual(expectedLabels);
    });

    it('should edit drafts directly and confirm edits, deletes, closes and reopens through dialogs', () => {
      component.jobs.set([
        { jobId: 'draft', state: AdminCreatedJobDTOStateEnum.Draft, title: 'D' } as AdminCreatedJobDTO,
        { jobId: 'published', state: AdminCreatedJobDTOStateEnum.Published, title: 'P' } as AdminCreatedJobDTO,
        { jobId: 'closed', state: AdminCreatedJobDTOStateEnum.Closed, title: 'C' } as AdminCreatedJobDTO,
      ]);
      const draftItems = component.jobMenuItems().get('draft') ?? [];
      const publishedItems = component.jobMenuItems().get('published') ?? [];
      const closedItems = component.jobMenuItems().get('closed') ?? [];

      draftItems[0].command?.();
      expect(router.navigate).toHaveBeenCalledExactlyOnceWith(['/job/edit/draft']);

      draftItems[1].command?.();
      expect(component.currentJobId()).toBe('draft');
      expect(component.showDeleteDialog()).toBe(true);

      publishedItems[0].command?.();
      expect(component.currentJobId()).toBe('published');
      expect(component.showEditPublishedDialog()).toBe(true);

      publishedItems[2].command?.();
      expect(component.showCloseDialog()).toBe(true);

      closedItems[2].command?.();
      expect(component.currentJobId()).toBe('closed');
      expect(component.showReopenDialog()).toBe(true);
    });
  });

  it.each([
    [AdminCreatedJobDTOStateEnum.Draft, 'deleteHeader', 'deleteMessage'],
    [AdminCreatedJobDTOStateEnum.Published, 'deleteHeaderNonDraft', 'deleteMessageNonDraft'],
  ])('should pick the delete dialog copy for a %s job', (state, header, message) => {
    component.jobs.set([{ jobId: 'j', title: 'T', state } as AdminCreatedJobDTO]);
    component.currentJobId.set('j');
    expect(component.deleteDialogHeaderKey()).toBe(`allPositionsPage.confirmDialog.${header}`);
    expect(component.deleteDialogMessageKey()).toBe(`allPositionsPage.confirmDialog.${message}`);
  });
});
