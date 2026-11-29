import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { createActivatedRouteMock, provideActivatedRouteMock } from 'util/activated-route.mock';
import { Router } from '@angular/router';

import { ResearchGroupDetailViewComponent } from 'app/usermanagement/research-group/research-group-admin-view/research-group-detail-view/research-group-detail-view.component';
import { ResearchGroupResourceApi } from 'app/generated/api/research-group-resource-api';
import { DepartmentResourceApi } from 'app/generated/api/department-resource-api';
import { ResearchGroupDTO } from 'app/generated/model/research-group-dto';
import { DepartmentDTO } from 'app/generated/model/department-dto';
import { provideTranslateMock } from 'util/translate.mock';
import { provideToastServiceMock, createToastServiceMock, ToastServiceMock } from 'util/toast-service.mock';
import { provideRouterMock } from 'util/router.mock';

describe('ResearchGroupDetailViewComponent', () => {
  let component: ResearchGroupDetailViewComponent;
  let fixture: ComponentFixture<ResearchGroupDetailViewComponent>;
  let mockResearchGroupService: {
    getResearchGroup: ReturnType<typeof vi.fn>;
    updateResearchGroup: ReturnType<typeof vi.fn>;
  };
  let mockDepartmentService: { getDepartments: ReturnType<typeof vi.fn> };
  let mockToastService: ToastServiceMock;
  let mockActivatedRoute: ReturnType<typeof createActivatedRouteMock>;

  const mockResearchGroupData: ResearchGroupDTO = {
    name: 'AI Research Lab',
    abbreviation: 'ARL',
    head: 'Prof. Dr. Smith',
    email: 'ai.lab@example.com',
    website: 'https://ai-lab.example.com',
    departmentId: 'dept-1',
    description: 'Leading AI research',
    street: 'Main Street 1',
    postalCode: '12345',
    city: 'Munich',
  };

  const mockDepartments: DepartmentDTO[] = [
    { departmentId: 'dept-1', name: 'Computer Science' },
    { departmentId: 'dept-2', name: 'Physics' },
  ];

  beforeEach(async () => {
    mockResearchGroupService = {
      getResearchGroup: vi.fn(),
      updateResearchGroup: vi.fn(),
    };
    mockDepartmentService = {
      getDepartments: vi.fn().mockReturnValue(of(mockDepartments)),
    };
    mockToastService = createToastServiceMock();
    mockActivatedRoute = createActivatedRouteMock({ researchGroupId: 'rg-123' });

    await TestBed.configureTestingModule({
      imports: [ResearchGroupDetailViewComponent],
      providers: [
        { provide: ResearchGroupResourceApi, useValue: mockResearchGroupService },
        { provide: DepartmentResourceApi, useValue: mockDepartmentService },
        provideActivatedRouteMock(mockActivatedRoute),
        provideToastServiceMock(mockToastService),
        provideTranslateMock(),
        provideRouterMock(),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(ResearchGroupDetailViewComponent);
    component = fixture.componentInstance;
  });

  afterEach(() => {
    vi.clearAllMocks();
  });

  describe('initialization', () => {
    it('should load research group data on init', async () => {
      mockResearchGroupService.getResearchGroup.mockReturnValue(of(mockResearchGroupData));

      await component.ngOnInit();

      expect(mockResearchGroupService.getResearchGroup).toHaveBeenCalledWith('rg-123');
      expect(component.form.value).toEqual({
        name: 'AI Research Lab',
        abbreviation: 'ARL',
        head: 'Prof. Dr. Smith',
        email: 'ai.lab@example.com',
        website: 'https://ai-lab.example.com',
        departmentId: 'dept-1',
        description: 'Leading AI research',
        street: 'Main Street 1',
        postalCode: '12345',
        city: 'Munich',
      });
    });

    it('should show error toast when loading fails', async () => {
      mockResearchGroupService.getResearchGroup.mockReturnValue(throwError(() => new Error('API Error')));

      await component.ngOnInit();

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.detailView.errors.view');
    });

    it.each<{ description: string; params: Record<string, string> }>([
      { description: 'undefined', params: {} },
      { description: 'whitespace', params: { researchGroupId: '   ' } },
    ])('should not load data when researchGroupId is $description', async ({ params }) => {
      mockActivatedRoute.setParams(params);

      await component.ngOnInit();

      expect(mockResearchGroupService.getResearchGroup).not.toHaveBeenCalled();
    });
  });

  describe('saving', () => {
    it('should not save when form is invalid', async () => {
      component.form.patchValue({ name: '', head: '' });

      await component.onSave();

      expect(mockResearchGroupService.updateResearchGroup).not.toHaveBeenCalled();
    });

    it('should show an error and skip saving when the researchGroupId is blank', async () => {
      mockActivatedRoute.setParams({ researchGroupId: '   ' });
      component.form.patchValue({ name: 'Test', head: 'Test Head', departmentId: 'dept-1' });

      await component.onSave();

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.detailView.errors.noId');
      expect(mockResearchGroupService.updateResearchGroup).not.toHaveBeenCalled();
    });

    it('should save the research group with the chosen department', async () => {
      mockResearchGroupService.updateResearchGroup.mockReturnValue(of(void 0));

      component.form.patchValue({
        name: 'Updated Lab',
        abbreviation: 'UL',
        head: 'Prof. Dr. Jones',
        email: 'updated@example.com',
        website: 'https://updated.com',
        description: 'Updated description',
        street: 'New Street 2',
        postalCode: '54321',
        city: 'Berlin',
      });
      component.onDepartmentChange({ name: 'Physics', value: 'dept-2' });

      await component.onSave();

      expect(mockResearchGroupService.updateResearchGroup).toHaveBeenCalledWith('rg-123', {
        name: 'Updated Lab',
        abbreviation: 'UL',
        head: 'Prof. Dr. Jones',
        email: 'updated@example.com',
        website: 'https://updated.com',
        departmentId: 'dept-2',
        description: 'Updated description',
        street: 'New Street 2',
        postalCode: '54321',
        city: 'Berlin',
      });
      expect(mockToastService.showSuccessKey).toHaveBeenCalledWith('researchGroup.detailView.success.updated');
    });

    it('should show error toast when saving fails', async () => {
      mockResearchGroupService.updateResearchGroup.mockReturnValue(throwError(() => new Error('API Error')));
      component.form.patchValue({ name: 'Test', head: 'Test Head', departmentId: 'dept-1' });

      await component.onSave();

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.detailView.errors.save');
      expect(component.isSaving()).toBe(false);
    });
  });

  describe('departments', () => {
    it('should show error toast when loading departments fails', async () => {
      mockDepartmentService.getDepartments.mockReturnValue(throwError(() => new Error('API Error')));

      await component.loadDepartments();

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.detailView.errors.loadDepartments');
    });
  });
});
