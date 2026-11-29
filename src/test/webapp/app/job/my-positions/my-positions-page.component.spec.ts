import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, it, expect, vi } from 'vitest';
import { of, throwError } from 'rxjs';

import { MyPositionsPageComponent } from 'app/job/my-positions/my-positions-page.component';
import { CreatedJobDTO, CreatedJobDTOStateEnum } from 'app/generated/model/created-job-dto';
import { PageCreatedJobDTO } from 'app/generated/model/page-created-job-dto';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { provideTranslateMock } from 'util/translate.mock';
import { createJobResourceApiMock, JobResourceApiMock, provideJobResourceApiMock } from 'util/job-resource-api.service.mock';
import { createToastServiceMock, provideToastServiceMock, ToastServiceMock } from 'util/toast-service.mock';
import { AccountServiceMock, createAccountServiceMock, provideAccountServiceMock } from 'util/account.service.mock';
import { createRouterMock, provideRouterMock, RouterMock } from 'util/router.mock';
import { createResearchGroupResourceApiMock, provideResearchGroupResourceApiMock } from 'util/research-group-resource-api.service.mock';

type MyPositionsPageComponentInternals = {
  loadJobs(): Promise<void>;
};

describe('MyPositionsPageComponent', () => {
  let fixture: ComponentFixture<MyPositionsPageComponent>;
  let component: MyPositionsPageComponent;
  let internals: MyPositionsPageComponentInternals;
  let accountService: AccountServiceMock;
  let router: RouterMock;
  let mockJobApi: JobResourceApiMock;
  let mockToastService: ToastServiceMock;

  beforeEach(async () => {
    mockJobApi = createJobResourceApiMock();
    mockJobApi.getJobsForCurrentResearchGroup.mockReturnValue(
      of<PageCreatedJobDTO>({
        content: [{ jobId: '1', title: 'Job A', state: CreatedJobDTOStateEnum.Draft } as CreatedJobDTO],
        totalElements: 1,
      }),
    );
    mockJobApi.deleteJob.mockReturnValue(of({}));
    mockJobApi.changeJobState.mockReturnValue(of({}));
    const researchGroupApi = createResearchGroupResourceApiMock();
    researchGroupApi.getResearchGroupProfessors.mockReturnValue(of([]));

    mockToastService = createToastServiceMock();
    accountService = createAccountServiceMock();
    router = createRouterMock();

    await TestBed.configureTestingModule({
      imports: [MyPositionsPageComponent],
      providers: [
        provideJobResourceApiMock(mockJobApi),
        provideResearchGroupResourceApiMock(researchGroupApi),
        provideAccountServiceMock(accountService),
        provideRouterMock(router),
        provideToastServiceMock(mockToastService),
        provideFontAwesomeTesting(),
        provideTranslateMock(),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(MyPositionsPageComponent);
    component = fixture.componentInstance;
    internals = component as unknown as MyPositionsPageComponentInternals;
    fixture.detectChanges();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('Search and Filters', () => {
    it.each([
      { input: ' new   query ', expectedQuery: 'new query', expectedCalls: 1, expectedPage: 0 },
      { input: '  same   query ', expectedQuery: 'same query', expectedCalls: 0, expectedPage: 2 },
    ])('should reload jobs $expectedCalls time(s) when searching for "$input"', ({ input, expectedQuery, expectedCalls, expectedPage }) => {
      const loadSpy = vi.spyOn(internals, 'loadJobs').mockResolvedValue(undefined);
      component.searchQuery.set('same query');
      component.page.set(2);

      component.onSearchEmit(input);

      expect(component.searchQuery()).toBe(expectedQuery);
      expect(component.page()).toBe(expectedPage);
      expect(loadSpy).toHaveBeenCalledTimes(expectedCalls);
    });

    it('should map status labels to states and ignore unknown filters', () => {
      const loadSpy = vi.spyOn(internals, 'loadJobs').mockResolvedValue(undefined);
      component.onFilterEmit({ filterId: 'status', selectedValues: ['jobState.draft'] });
      expect(component.selectedStatusFilters()).toEqual([CreatedJobDTOStateEnum.Draft]);
      expect(loadSpy).toHaveBeenCalledOnce();

      loadSpy.mockClear();
      component.onFilterEmit({ filterId: 'subjectArea', selectedValues: ['CS'] });
      expect(component.selectedStatusFilters()).toEqual([CreatedJobDTOStateEnum.Draft]);
      expect(loadSpy).not.toHaveBeenCalled();
    });

    it('should derive the page from the table offset and reload jobs', () => {
      const loadSpy = vi.spyOn(internals, 'loadJobs').mockResolvedValue(undefined);
      component.loadOnTableEmit({ first: 20, rows: 10 });
      expect(component.page()).toBe(2);
      expect(component.pageSize()).toBe(10);
      expect(loadSpy).toHaveBeenCalledOnce();
    });
  });

  describe('Load Jobs', () => {
    it('should request jobs with the current filters, sort and search and show them', async () => {
      component.selectedStatusFilters.set([CreatedJobDTOStateEnum.Published]);
      mockJobApi.getJobsForCurrentResearchGroup.mockClear();

      await internals.loadJobs();

      expect(mockJobApi.getJobsForCurrentResearchGroup).toHaveBeenCalledOnce();
      expect(mockJobApi.getJobsForCurrentResearchGroup).toHaveBeenCalledWith(
        component.pageSize(),
        component.page(),
        [CreatedJobDTOStateEnum.Published],
        undefined,
        component.sortBy(),
        component.sortDirection(),
        component.searchQuery(),
      );
      expect(component.jobs().length).toBe(1);
      expect(component.totalRecords()).toBe(1);
    });

    it('should show an error toast when loading jobs fails', async () => {
      mockJobApi.getJobsForCurrentResearchGroup.mockReturnValueOnce(throwError(() => new Error('fail')));
      await internals.loadJobs();
      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('myPositionsPage.errors.loadJobs');
    });

    it('should not request jobs when no user is loaded', async () => {
      accountService.user.set(undefined);
      mockJobApi.getJobsForCurrentResearchGroup.mockClear();
      await internals.loadJobs();
      expect(mockJobApi.getJobsForCurrentResearchGroup).not.toHaveBeenCalled();
    });
  });

  describe('Job Actions', () => {
    it('should delete a job and reload the list', async () => {
      const loadSpy = vi.spyOn(internals, 'loadJobs').mockResolvedValue(undefined);
      await component.onDeleteJob('1');
      expect(mockJobApi.deleteJob).toHaveBeenCalledWith('1');
      expect(mockToastService.showSuccessKey).toHaveBeenCalledWith('myPositionsPage.toastMessages.deleteJobSuccess');
      expect(loadSpy).toHaveBeenCalledOnce();
    });

    it('should close a job and reload the list', async () => {
      const loadSpy = vi.spyOn(internals, 'loadJobs').mockResolvedValue(undefined);
      await component.onCloseJob('1');
      expect(mockJobApi.changeJobState).toHaveBeenCalledWith('1', CreatedJobDTOStateEnum.Closed);
      expect(mockToastService.showSuccessKey).toHaveBeenCalledWith('myPositionsPage.toastMessages.closeJobSuccess');
      expect(loadSpy).toHaveBeenCalledOnce();
    });

    it('should show an error toast when deleting fails', async () => {
      mockJobApi.deleteJob.mockReturnValueOnce(throwError(() => new Error('delete failed')));
      await component.onDeleteJob('1');
      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('myPositionsPage.toastMessages.deleteJobFailed', {
        detail: 'delete failed',
      });
    });
  });

  describe('Confirm Actions', () => {
    type ConfirmActionTarget = 'onEditJob' | 'onDeleteJob' | 'onCloseJob';
    const confirmRows: ReadonlyArray<readonly [string, ConfirmActionTarget, () => void | Promise<void>, boolean]> = [
      ['onConfirmEdit', 'onEditJob', () => component.onConfirmEdit(), false],
      ['onConfirmDelete', 'onDeleteJob', () => component.onConfirmDelete(), true],
      ['onConfirmClose', 'onCloseJob', () => component.onConfirmClose(), true],
    ];

    it.each(confirmRows)('should make %s invoke %s with the current job id', async (_name, target, call, isAsync) => {
      const spy = vi.spyOn(component, target).mockImplementation(() => (isAsync ? Promise.resolve() : undefined));
      component.currentJobId.set('job-x');
      await call();
      expect(spy).toHaveBeenCalledWith('job-x');
    });

    it('should skip every confirm action when no job is selected', async () => {
      const editSpy = vi.spyOn(component, 'onEditJob').mockImplementation(() => undefined);
      const deleteSpy = vi.spyOn(component, 'onDeleteJob').mockResolvedValue(undefined);
      const closeSpy = vi.spyOn(component, 'onCloseJob').mockResolvedValue(undefined);
      component.currentJobId.set(undefined);

      component.onConfirmEdit();
      await component.onConfirmDelete();
      await component.onConfirmClose();

      expect(editSpy).not.toHaveBeenCalled();
      expect(deleteSpy).not.toHaveBeenCalled();
      expect(closeSpy).not.toHaveBeenCalled();
    });
  });

  describe('Job Menu Items', () => {
    it.each([
      [CreatedJobDTOStateEnum.Draft, ['button.edit', 'button.delete']],
      [CreatedJobDTOStateEnum.Published, ['button.edit', 'button.close']],
      [CreatedJobDTOStateEnum.Closed, []],
    ])('should build the menu labels for %s jobs', (state, labels) => {
      component.jobs.set([{ jobId: 'jx', state, title: 'X' } as CreatedJobDTO]);
      expect((component.jobMenuItems().get('jx') ?? []).map(i => i.label)).toEqual(labels);
    });

    it('should edit drafts directly and confirm edits, deletes and closes through dialogs', () => {
      component.jobs.set([
        { jobId: 'draft', state: CreatedJobDTOStateEnum.Draft, title: 'D' } as CreatedJobDTO,
        { jobId: 'published', state: CreatedJobDTOStateEnum.Published, title: 'P' } as CreatedJobDTO,
      ]);
      const draftItems = component.jobMenuItems().get('draft') ?? [];
      const publishedItems = component.jobMenuItems().get('published') ?? [];

      draftItems[0].command?.();
      expect(router.navigate).toHaveBeenCalledWith(['/job/edit/draft']);

      draftItems[1].command?.();
      expect(component.currentJobId()).toBe('draft');
      expect(component.showDeleteDialog()).toBe(true);

      publishedItems[0].command?.();
      expect(component.currentJobId()).toBe('published');
      expect(component.showEditPublishedDialog()).toBe(true);

      publishedItems[1].command?.();
      expect(component.showCloseDialog()).toBe(true);
    });
  });
});
