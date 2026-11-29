import { ComponentFixture, TestBed } from '@angular/core/testing';
import { describe, it, expect, beforeEach, vi } from 'vitest';
import { of, throwError } from 'rxjs';
import { provideRouter } from '@angular/router';

import { JobCardListComponent } from 'app/job/job-overview/job-card-list/job-card-list.component';
import { JobResourceApi } from 'app/generated/api/job-resource-api';
import { createTranslateServiceMock, provideTranslateMock, TranslateServiceMock } from 'util/translate.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { JobCardComponent } from 'app/job/job-overview/job-card/job-card.component';
import * as DropdownOptions from 'app/job/dropdown-options';
import { JobCardDTOLocationEnum as JobLocationEnum } from 'app/generated/model/job-card-dto';
import { UserShortDTORolesEnum } from 'app/generated/model/user-short-dto';
import { By } from '@angular/platform-browser';
import { createAccountServiceMock, provideAccountServiceMock } from 'util/account.service.mock';
import { createToastServiceMock, provideToastServiceMock, ToastServiceMock } from 'util/toast-service.mock';

describe('JobCardListComponent', () => {
  let fixture: ComponentFixture<JobCardListComponent>;
  let component: JobCardListComponent;
  let translate: TranslateServiceMock;

  let jobApi: {
    getAllFilters: ReturnType<typeof vi.fn>;
    getAvailableJobs: ReturnType<typeof vi.fn>;
  };

  let mockToastService: ToastServiceMock;

  beforeEach(async () => {
    localStorage.clear();
    jobApi = {
      getAllFilters: vi.fn().mockReturnValue(of({ supervisorNames: ['Prof. X'] })),
      getAvailableJobs: vi.fn().mockReturnValue(
        of({
          content: [{ jobId: '1', title: 'Test Job', professorName: 'Prof. Y', location: JobLocationEnum.Munich }],
          totalElements: 1,
        }),
      ),
    };
    mockToastService = createToastServiceMock();
    translate = createTranslateServiceMock();
    const accountService = createAccountServiceMock();
    accountService.setAuthorities([UserShortDTORolesEnum.Applicant]);

    await TestBed.configureTestingModule({
      imports: [JobCardListComponent],
      providers: [
        { provide: JobResourceApi, useValue: jobApi },
        provideTranslateMock(translate),
        provideFontAwesomeTesting(),
        provideToastServiceMock(mockToastService),
        provideAccountServiceMock(accountService),
        provideRouter([]),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(JobCardListComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('should load the supervisor filter options', async () => {
    await component.loadAllFilter();

    expect(component.allSupervisorNames()).toEqual(['Prof. X']);
    expect(mockToastService.showErrorKey).not.toHaveBeenCalled();
  });

  it('should show an error toast and clear the supervisors when loading the filters fails', async () => {
    jobApi.getAllFilters.mockReturnValueOnce(throwError(() => new Error('fail')));

    await component.loadAllFilter();

    expect(component.allSupervisorNames()).toEqual([]);
    expect(mockToastService.showErrorKey).toHaveBeenCalledWith('jobOverviewPage.errors.loadFilter');
  });

  it('should request jobs with the current page, filters, sort and search', async () => {
    component.page.set(1);
    component.pageSize.set(6);
    component.selectedLocationFilters.set([JobLocationEnum.Munich]);
    component.sortBy.set('title');
    component.sortDirection.set('ASC');
    component.searchQuery.set('robotics');
    jobApi.getAvailableJobs.mockClear();

    await component.loadJobs();

    expect(jobApi.getAvailableJobs).toHaveBeenCalledOnce();
    expect(jobApi.getAvailableJobs).toHaveBeenCalledWith(6, 1, undefined, [JobLocationEnum.Munich], undefined, 'title', 'ASC', 'robotics');
    expect(component.jobs().length).toBe(1);
    expect(component.totalRecords()).toBe(1);
  });

  it('should show an error toast when loading jobs fails', async () => {
    jobApi.getAvailableJobs.mockReturnValueOnce(throwError(() => new Error('fail')));
    vi.spyOn(console, 'error').mockImplementation(() => {});

    await component.loadJobs();

    expect(mockToastService.showErrorKey).toHaveBeenCalledWith('jobOverviewPage.errors.loadJobs');
  });

  it.each([
    { input: 'New   query ', expectedQuery: 'New query', expectedCalls: 1, expectedPage: 0 },
    { input: '   Same   query   ', expectedQuery: 'Same query', expectedCalls: 0, expectedPage: 5 },
  ])('should reload jobs $expectedCalls time(s) when searching for "$input"', ({ input, expectedQuery, expectedCalls, expectedPage }) => {
    const spy = vi.spyOn(component, 'loadJobs').mockResolvedValue(true);
    component.searchQuery.set('Same query');
    component.page.set(5);

    component.onSearchEmit(input);

    expect(component.searchQuery()).toBe(expectedQuery);
    expect(component.page()).toBe(expectedPage);
    expect(spy).toHaveBeenCalledTimes(expectedCalls);
  });

  it.each<{
    filterId: string;
    values: string[];
    selector: 'selectedSubjectAreaFilters' | 'selectedLocationFilters';
    expected: string[];
  }>([
    {
      filterId: 'subjectArea',
      values: [DropdownOptions.subjectAreas[0].name],
      selector: 'selectedSubjectAreaFilters',
      expected: [DropdownOptions.subjectAreas[0].value],
    },
    {
      filterId: 'location',
      values: ['jobCreationForm.basicInformationSection.locations.Munich'],
      selector: 'selectedLocationFilters',
      expected: ['MUNICH'],
    },
  ])('should map the $filterId filter labels to enum values and reload jobs', ({ filterId, values, selector, expected }) => {
    const spy = vi.spyOn(component, 'loadJobs').mockResolvedValue(true);

    component.onFilterEmit({ filterId, selectedValues: values });

    expect(component[selector]()).toEqual(expected);
    expect(spy).toHaveBeenCalledOnce();
  });

  it('should reset to the first page and reload jobs when the sort changes', () => {
    const spy = vi.spyOn(component, 'loadJobs').mockResolvedValue(true);
    component.page.set(3);

    component.onSortEmit({ field: 'title', direction: 'ASC' });

    expect(component.page()).toBe(0);
    expect(component.sortBy()).toBe('title');
    expect(component.sortDirection()).toBe('ASC');
    expect(spy).toHaveBeenCalledOnce();
  });

  it('should derive the page from the table offset and reload jobs', () => {
    const spy = vi.spyOn(component, 'loadJobs').mockResolvedValue(true);

    component.loadOnTableEmit({ first: 16, rows: 8 });

    expect(component.page()).toBe(2);
    expect(component.pageSize()).toBe(8);
    expect(spy).toHaveBeenCalledOnce();
  });

  it('should show the relative time in the current language', () => {
    component.jobs.set([
      {
        jobId: '1',
        title: 'A',
        professorName: 'P1',
        location: JobLocationEnum.Garching,
        subjectArea: DropdownOptions.subjectAreas[0].value,
        relativeTimeEnglish: '2 days ago',
        relativeTimeGerman: 'vor 2 Tagen',
      },
    ]);
    fixture.detectChanges();
    const card = (): JobCardComponent => fixture.debugElement.query(By.directive(JobCardComponent)).componentInstance;
    expect(card().relativeTime()).toBe('2 days ago');

    translate.use('de');
    fixture.detectChanges();

    expect(card().relativeTime()).toBe('vor 2 Tagen');
  });
});
