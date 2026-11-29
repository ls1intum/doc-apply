import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { describe, it, expect, beforeEach, vi } from 'vitest';
import { ResearchGroupDepartmentsComponent } from 'app/usermanagement/research-group/research-group-departments/research-group-departments.component';
import { DepartmentDTO } from 'app/generated/model/department-dto';
import { provideTranslateMock } from 'util/translate.mock';
import { provideToastServiceMock, createToastServiceMock } from 'util/toast-service.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { createDialogServiceMock, provideDialogServiceMock } from 'util/dialog.service.mock';
import { createDialogRefMock } from 'util/dialog-ref.mock';
import { createDepartmentResourceApiMock, provideDepartmentResourceApiMock } from 'util/department-resource-api.service.mock';
import { createSchoolResourceApiMock, provideSchoolResourceApiMock } from 'util/school-resource-api.service.mock';
import { DepartmentEditDialogComponent } from 'app/usermanagement/research-group/research-group-departments/department-edit-dialog/department-edit-dialog.component';
import { createRouterMock, provideRouterMock } from 'util/router.mock';

describe('ResearchGroupDepartmentsComponent', () => {
  let component: ResearchGroupDepartmentsComponent;
  let fixture: ComponentFixture<ResearchGroupDepartmentsComponent>;
  let mockDepartmentApi: ReturnType<typeof createDepartmentResourceApiMock>;
  let mockToastService: ReturnType<typeof createToastServiceMock>;
  let mockDialogService: ReturnType<typeof createDialogServiceMock>;
  let mockSchoolApi: ReturnType<typeof createSchoolResourceApiMock>;
  let mockRouter: ReturnType<typeof createRouterMock>;

  const mockDepartments: DepartmentDTO[] = [
    {
      departmentId: '1',
      name: 'Dept 1',
      school: { name: 'School 1', abbreviation: 'S1' },
    },
    {
      departmentId: '2',
      name: 'Dept 2',
      school: { name: 'School 2', abbreviation: 'S2' },
    },
  ];

  beforeEach(async () => {
    mockDepartmentApi = createDepartmentResourceApiMock();
    mockDepartmentApi.getDepartmentsForAdmin.mockReturnValue(of({ content: mockDepartments, totalElements: mockDepartments.length }));
    mockDepartmentApi.deleteDepartment.mockReturnValue(of({}));

    mockSchoolApi = createSchoolResourceApiMock();
    mockSchoolApi.getAllSchools.mockReturnValue(of([{ schoolId: 's1', name: 'School 1', abbreviation: 'S1' }]));

    mockToastService = createToastServiceMock();
    mockDialogService = createDialogServiceMock();
    mockRouter = createRouterMock();

    await TestBed.configureTestingModule({
      imports: [ResearchGroupDepartmentsComponent],
      providers: [
        provideDepartmentResourceApiMock(mockDepartmentApi),
        provideSchoolResourceApiMock(mockSchoolApi),
        provideDialogServiceMock(mockDialogService),
        provideToastServiceMock(mockToastService),
        provideTranslateMock(),
        provideFontAwesomeTesting(),
        provideRouterMock(mockRouter),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(ResearchGroupDepartmentsComponent);
    component = fixture.componentInstance;
  });

  it('should show an error toast when loading departments fails', async () => {
    mockDepartmentApi.getDepartmentsForAdmin.mockReturnValue(throwError(() => new Error('Error')));

    await component.loadDepartments();

    expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.departments.toastMessages.loadFailed');
  });

  it('should reload the first page with the search query', async () => {
    mockDepartmentApi.getDepartmentsForAdmin.mockClear();
    component.pageNumber.set(3);

    component.onSearchEmit('Dept');
    await Promise.resolve();

    expect(mockDepartmentApi.getDepartmentsForAdmin).toHaveBeenCalledWith(10, 0, [], 'Dept', 'name', 'DESC');
  });

  it('should reload with the selected schools only for the school filter', async () => {
    mockDepartmentApi.getDepartmentsForAdmin.mockClear();

    component.onFilterEmit({ filterId: 'other', selectedValues: ['X'] });
    component.onFilterEmit({ filterId: 'school', selectedValues: ['School 1'] });
    await Promise.resolve();

    expect(mockDepartmentApi.getDepartmentsForAdmin).toHaveBeenCalledOnce();
    expect(mockDepartmentApi.getDepartmentsForAdmin).toHaveBeenCalledWith(10, 0, ['School 1'], '', 'name', 'DESC');
  });

  describe('dialog interactions', () => {
    it.each([
      { closedWith: true, expectedReloads: 1 },
      { closedWith: false, expectedReloads: 0 },
    ])('should reload $expectedReloads times when the create dialog closes with $closedWith', async ({ closedWith, expectedReloads }) => {
      mockDialogService.open.mockReturnValue(createDialogRefMock({ closedWith }));
      mockDepartmentApi.getDepartmentsForAdmin.mockClear();

      await component.onCreateDepartment();

      expect(mockDialogService.open).toHaveBeenCalledWith(
        DepartmentEditDialogComponent,
        expect.objectContaining({ header: expect.any(String) }),
      );
      expect(mockDepartmentApi.getDepartmentsForAdmin).toHaveBeenCalledTimes(expectedReloads);
    });

    it('should open edit dialog and reload on success', async () => {
      await component.loadDepartments();
      const mockDialogRef = createDialogRefMock({ closedWith: true });
      mockDialogService.open.mockReturnValue(mockDialogRef);

      mockDepartmentApi.getDepartmentsForAdmin.mockClear();

      await component.onEditDepartment('1');

      expect(mockDialogService.open).toHaveBeenCalledWith(
        DepartmentEditDialogComponent,
        expect.objectContaining({
          data: { department: mockDepartments[0] },
        }),
      );
      expect(mockDepartmentApi.getDepartmentsForAdmin).toHaveBeenCalledOnce();
    });
  });

  describe('actions', () => {
    it('should build menu items and execute commands', () => {
      const deleteDialog = { confirm: vi.fn() };
      const mockMenu = { toggle: vi.fn() } as unknown as Parameters<typeof component.onMenuToggle>[1];

      component.onMenuToggle(new Event('click'), mockMenu, { departmentId: '1' }, deleteDialog);
      const items = component.menuItems();
      expect(items.length).toBe(2);

      items[0].command?.();
      expect(mockRouter.navigate).toHaveBeenCalledWith(['/research-group/departments/images'], {
        queryParams: { departmentId: '1' },
      });

      items[1].command?.();
      expect(deleteDialog.confirm).toHaveBeenCalledOnce();
    });

    it('should delete department and reload', () => {
      mockDepartmentApi.deleteDepartment.mockReturnValue(of({}));

      mockDepartmentApi.getDepartmentsForAdmin.mockClear();

      component.onDeleteDepartment('1');

      expect(mockDepartmentApi.deleteDepartment).toHaveBeenCalledWith('1');
      expect(mockToastService.showSuccessKey).toHaveBeenCalledWith('researchGroup.departments.toastMessages.deleteSuccess');
      expect(mockDepartmentApi.getDepartmentsForAdmin).toHaveBeenCalledOnce();
    });

    it('should handle delete error', () => {
      mockDepartmentApi.deleteDepartment.mockReturnValue(throwError(() => new Error('Error')));

      component.onDeleteDepartment('1');

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.departments.toastMessages.deleteFailed');
    });
  });
});
