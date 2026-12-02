import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';

import { AdminDependenciesComponent } from 'app/admin/dependencies/admin-dependencies.component';
import { AdminDependencyResourceApi } from 'app/generated/api/admin-dependency-resource-api';
import { DependenciesOverviewDTO } from 'app/generated/model/dependencies-overview-dto';
import { DependencyDTO } from 'app/generated/model/dependency-dto';
import { VulnerabilityDTO } from 'app/generated/model/vulnerability-dto';
import { createTranslateServiceMock, provideTranslateMock, TranslateServiceMock } from 'util/translate.mock';
import { provideToastServiceMock, createToastServiceMock, ToastServiceMock } from 'util/toast-service.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { FilterChange } from 'app/shared/components/atoms/filter-multiselect/filter-multiselect';
import { Sort } from 'app/shared/components/atoms/sorting/sorting';

/**
 * Builds a dependency with defaults for every field that is not given.
 *
 * @param overrides the fields to set, at least the name
 * @returns the dependency
 */
function dep(overrides: Partial<DependencyDTO> & Pick<DependencyDTO, 'name'>): DependencyDTO {
  return {
    name: overrides.name,
    group: overrides.group ?? '',
    version: overrides.version ?? '1.0.0',
    source: overrides.source ?? 'client',
    purl: overrides.purl ?? `pkg:npm/${overrides.name}@${overrides.version ?? '1.0.0'}`,
    vulnerabilities: overrides.vulnerabilities ?? [],
  };
}

/**
 * Builds a vulnerability.
 *
 * @param id the advisory id
 * @param severity the severity level
 * @param summary the short description
 * @returns the vulnerability
 */
function vuln(id: string, severity: string, summary = ''): VulnerabilityDTO {
  return { id, severity, summary };
}

describe('AdminDependenciesComponent', () => {
  let component: AdminDependenciesComponent;
  let fixture: ComponentFixture<AdminDependenciesComponent>;
  let mockDependencyApi: {
    getOverview: ReturnType<typeof vi.fn>;
    refresh: ReturnType<typeof vi.fn>;
  };
  let mockToastService: ToastServiceMock;
  let mockTranslateService: TranslateServiceMock;

  const vulnerableDep = dep({
    name: 'lodash',
    group: 'npm',
    version: '4.17.20',
    purl: 'pkg:npm/lodash@4.17.20',
    vulnerabilities: [vuln('GHSA-001', 'CRITICAL', 'Prototype pollution'), vuln('GHSA-002', 'HIGH', 'ReDoS')],
  });

  const secureDep = dep({ name: 'rxjs', group: 'npm', version: '7.8.1', purl: 'pkg:npm/rxjs@7.8.1' });

  const serverDep = dep({
    name: 'spring-boot-starter-web',
    group: 'org.springframework.boot',
    version: '3.2.0',
    source: 'server',
    purl: 'pkg:maven/org.springframework.boot/spring-boot-starter-web@3.2.0',
    vulnerabilities: [vuln('CVE-2024-001', 'CRITICAL', 'Remote code execution')],
  });

  const mediumVulnDep = dep({
    name: 'jackson-databind',
    group: 'com.fasterxml.jackson.core',
    version: '2.15.0',
    source: 'server',
    purl: 'pkg:maven/com.fasterxml.jackson.core/jackson-databind@2.15.0',
    vulnerabilities: [vuln('CVE-2024-002', 'MEDIUM', 'Deserialization flaw')],
  });

  const mockOverview: DependenciesOverviewDTO = {
    dependencies: [vulnerableDep, secureDep, serverDep, mediumVulnDep],
    serverCount: 2,
    clientCount: 2,
    totalVulnerabilities: 4,
    criticalCount: 2,
    highCount: 1,
    mediumCount: 1,
    lowCount: 0,
  };

  const emptyOverview: DependenciesOverviewDTO = {
    dependencies: [],
    serverCount: 0,
    clientCount: 0,
    totalVulnerabilities: 0,
    criticalCount: 0,
    highCount: 0,
    mediumCount: 0,
    lowCount: 0,
  };

  beforeEach(async () => {
    mockDependencyApi = {
      getOverview: vi.fn(),
      refresh: vi.fn(),
    };

    mockToastService = createToastServiceMock();
    mockTranslateService = createTranslateServiceMock();

    mockDependencyApi.getOverview.mockReturnValue(of(mockOverview));

    await TestBed.configureTestingModule({
      imports: [AdminDependenciesComponent],
      providers: [
        { provide: AdminDependencyResourceApi, useValue: mockDependencyApi },
        provideTranslateMock(mockTranslateService),
        provideToastServiceMock(mockToastService),
        provideFontAwesomeTesting(),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(AdminDependenciesComponent);
    component = fixture.componentInstance;
  });

  afterEach(() => {
    vi.clearAllMocks();
  });

  describe('Loading Dependencies', () => {
    it('should call getOverview on construction and populate the overview signal', async () => {
      await Promise.resolve();

      expect(mockDependencyApi.getOverview).toHaveBeenCalledOnce();
      expect(component.dependenciesOverview()).toEqual(mockOverview);
    });

    it('should show error toast when loading fails and reset isLoading', async () => {
      mockDependencyApi.getOverview.mockReturnValue(throwError(() => new Error('Network error')));

      await component.loadDependencies();

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('dependencies.toast.loadError');
      expect(component.isLoading()).toBe(false);
    });
  });

  describe('Refreshing Vulnerabilities', () => {
    it('should call refresh API, update the overview and show a success toast', async () => {
      const refreshedOverview: DependenciesOverviewDTO = Object.assign({}, mockOverview, { totalVulnerabilities: 5 });
      mockDependencyApi.refresh.mockReturnValue(of(refreshedOverview));

      await component.refreshVulnerabilities();

      expect(mockDependencyApi.refresh).toHaveBeenCalledOnce();
      expect(component.dependenciesOverview()).toEqual(refreshedOverview);
      expect(component.isRefreshing()).toBe(false);
      expect(mockToastService.showSuccessKey).toHaveBeenCalledWith('dependencies.toast.vulnerabilityRefreshSuccess');
    });

    it('should show error toast when refresh fails and reset isRefreshing', async () => {
      mockDependencyApi.refresh.mockReturnValue(throwError(() => new Error('API error')));

      await component.refreshVulnerabilities();

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('dependencies.toast.vulnerabilityLoadError');
      expect(component.isRefreshing()).toBe(false);
    });
  });

  it.each([{ field: 'name (case-insensitive)', query: 'LODASH', expectedName: 'lodash' }])(
    'should filter dependencies by $field',
    async ({ query, expectedName }) => {
      await Promise.resolve();

      component.onSearchChange(query);
      const filtered = component.filteredDependencies();

      expect(filtered).toHaveLength(1);
      expect(filtered[0].name).toBe(expectedName);
    },
  );

  it.each([
    { label: 'server only', filters: [{ filterId: 'source', selectedValues: ['dependencies.sourceServer'] }], expectedCount: 2 },
    {
      label: 'vulnerable only',
      filters: [{ filterId: 'security', selectedValues: ['dependencies.showVulnerableOnly'] }],
      expectedCount: 3,
    },
    {
      label: 'server and secure combined',
      filters: [
        { filterId: 'source', selectedValues: ['dependencies.sourceServer'] },
        { filterId: 'security', selectedValues: ['dependencies.secure'] },
      ],
      expectedCount: 0,
    },
  ])('should show $expectedCount dependencies when filtering by $label', async ({ filters, expectedCount }) => {
    await Promise.resolve();

    const changes: FilterChange[] = filters;
    for (const change of changes) {
      component.onFilterChange(change);
    }

    expect(component.filteredDependencies()).toHaveLength(expectedCount);
  });

  it('should reset to the first page when search, filter or sort changes', () => {
    component.currentPage.set(3);
    component.onSearchChange('lodash');
    expect(component.currentPage()).toBe(0);

    component.currentPage.set(3);
    component.onFilterChange({ filterId: 'source', selectedValues: ['dependencies.sourceServer'] });
    expect(component.currentPage()).toBe(0);

    component.currentPage.set(3);
    component.onSortChange({ field: 'name', direction: 'ASC' });
    expect(component.currentPage()).toBe(0);
  });

  const sortCases: { label: string; sort: Sort; expected: string[] }[] = [
    {
      label: 'name ascending',
      sort: { field: 'name', direction: 'ASC' },
      expected: ['jackson-databind', 'lodash', 'rxjs', 'spring-boot-starter-web'],
    },
    {
      label: 'security ascending',
      sort: { field: 'security', direction: 'ASC' },
      expected: ['rxjs', 'spring-boot-starter-web', 'jackson-databind', 'lodash'],
    },
  ];

  it.each(sortCases)('should sort dependencies by $label', async ({ sort, expected }) => {
    await Promise.resolve();

    component.onSortChange(sort);

    expect(component.filteredDependencies().map(d => d.name)).toEqual(expected);
  });

  it('should sort by vulnerability count descending by default', async () => {
    await Promise.resolve();

    expect(component.filteredDependencies().map(d => d.vulnerabilities?.length ?? 0)).toEqual([2, 1, 1, 0]);
  });

  it('should derive page and page size from the table page event and slice the filtered list', async () => {
    await Promise.resolve();
    component.onSortChange({ field: 'name', direction: 'ASC' });

    component.onPageChange({ first: 2, rows: 2 });

    expect(component.currentPage()).toBe(1);
    expect(component.pageSize()).toBe(2);
    expect(component.paginatedDependencies().map(d => d.name)).toEqual(['rxjs', 'spring-boot-starter-web']);
  });

  it.each([{ depName: 'lodash', expectedSeverity: 'CRITICAL', expectedColor: 'danger' }])(
    'should enrich $depName with severity=$expectedSeverity, color=$expectedColor',
    async ({ depName, expectedSeverity, expectedColor }) => {
      await Promise.resolve();

      const enriched = component.paginatedDependencies().find(d => d.name === depName);

      expect(enriched?.highestSeverity).toBe(expectedSeverity);
      expect(enriched?.severityTagColor).toBe(expectedColor);
    },
  );

  it('should offer only the source filter when no vulnerabilities exist', async () => {
    mockDependencyApi.getOverview.mockReturnValue(of(emptyOverview));
    await component.loadDependencies();

    expect(component.filters().map(f => f.filterId)).toEqual(['source']);
  });

  it('should download the filtered dependencies as a JSON file', async () => {
    await Promise.resolve();
    const anchor = document.createElement('a');
    const clickSpy = vi.spyOn(anchor, 'click').mockImplementation(() => undefined);
    const createElementSpy = vi.spyOn(document, 'createElement').mockReturnValue(anchor);
    const revokeObjectURLSpy = vi.spyOn(URL, 'revokeObjectURL');

    component.downloadDependencies();

    expect(anchor.download).toBe('docapply-dependencies.json');
    expect(clickSpy).toHaveBeenCalledOnce();
    expect(revokeObjectURLSpy).toHaveBeenCalledOnce();

    createElementSpy.mockRestore();
    revokeObjectURLSpy.mockRestore();
  });
});
