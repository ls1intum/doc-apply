import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { describe, it, expect, beforeEach } from 'vitest';
import { ResearchGroupSchoolsComponent } from 'app/usermanagement/research-group/research-group-schools/research-group-schools.component';
import { SchoolShortDTO } from 'app/generated/model/school-short-dto';
import { provideTranslateMock } from 'util/translate.mock';
import { provideToastServiceMock, createToastServiceMock } from 'util/toast-service.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { createDialogServiceMock, provideDialogServiceMock } from 'util/dialog.service.mock';
import { createDialogRefMock } from 'util/dialog-ref.mock';
import { createSchoolResourceApiMock, provideSchoolResourceApiMock } from 'util/school-resource-api.service.mock';
import { SchoolEditDialogComponent } from 'app/usermanagement/research-group/research-group-schools/school-edit-dialog/school-edit-dialog.component';

describe('ResearchGroupSchoolsComponent', () => {
  let component: ResearchGroupSchoolsComponent;
  let fixture: ComponentFixture<ResearchGroupSchoolsComponent>;
  let mockSchoolApi: ReturnType<typeof createSchoolResourceApiMock>;
  let mockToastService: ReturnType<typeof createToastServiceMock>;
  let mockDialogService: ReturnType<typeof createDialogServiceMock>;

  const mockSchools: SchoolShortDTO[] = [
    { schoolId: 's1', name: 'School 1', abbreviation: 'S1' },
    { schoolId: 's2', name: 'School 2', abbreviation: 'S2' },
  ];

  beforeEach(async () => {
    mockSchoolApi = createSchoolResourceApiMock();
    mockSchoolApi.getSchoolsForAdmin.mockReturnValue(of({ content: mockSchools, totalElements: mockSchools.length }));
    mockSchoolApi.deleteSchool.mockReturnValue(of({}));

    mockToastService = createToastServiceMock();
    mockDialogService = createDialogServiceMock();

    await TestBed.configureTestingModule({
      imports: [ResearchGroupSchoolsComponent],
      providers: [
        provideSchoolResourceApiMock(mockSchoolApi),
        provideDialogServiceMock(mockDialogService),
        provideToastServiceMock(mockToastService),
        provideTranslateMock(),
        provideFontAwesomeTesting(),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(ResearchGroupSchoolsComponent);
    component = fixture.componentInstance;
  });

  it('should show an error toast when loading schools fails', async () => {
    mockSchoolApi.getSchoolsForAdmin.mockReturnValue(throwError(() => new Error('Error')));

    await component.loadSchools();

    expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.schools.toastMessages.loadFailed');
  });

  it('should reload the first page with the search query', async () => {
    mockSchoolApi.getSchoolsForAdmin.mockClear();
    component.pageNumber.set(3);

    component.onSearchEmit('School');
    await Promise.resolve();

    expect(mockSchoolApi.getSchoolsForAdmin).toHaveBeenCalledWith(10, 0, 'School', 'name', 'DESC');
  });

  describe('dialog interactions', () => {
    it.each([
      { closedWith: true, expectedReloads: 1 },
      { closedWith: false, expectedReloads: 0 },
    ])('should reload $expectedReloads times when the create dialog closes with $closedWith', async ({ closedWith, expectedReloads }) => {
      mockDialogService.open.mockReturnValue(createDialogRefMock({ closedWith }));
      mockSchoolApi.getSchoolsForAdmin.mockClear();

      await component.onCreateSchool();

      expect(mockDialogService.open).toHaveBeenCalledWith(
        SchoolEditDialogComponent,
        expect.objectContaining({ header: expect.any(String) }),
      );
      expect(mockSchoolApi.getSchoolsForAdmin).toHaveBeenCalledTimes(expectedReloads);
    });

    it('should open edit dialog and reload on success', async () => {
      await component.loadSchools();
      const mockDialogRef = createDialogRefMock({ closedWith: true });
      mockDialogService.open.mockReturnValue(mockDialogRef);

      mockSchoolApi.getSchoolsForAdmin.mockClear();
      await component.onEditSchool('s1');

      expect(mockDialogService.open).toHaveBeenCalledWith(
        SchoolEditDialogComponent,
        expect.objectContaining({
          data: { school: mockSchools[0] },
        }),
      );
      expect(mockSchoolApi.getSchoolsForAdmin).toHaveBeenCalledOnce();
    });
  });

  describe('actions', () => {
    it('should delete school and reload', async () => {
      mockSchoolApi.deleteSchool.mockReturnValue(of({}));

      mockSchoolApi.getSchoolsForAdmin.mockClear();
      await component.onDeleteSchool('s1');

      expect(mockSchoolApi.deleteSchool).toHaveBeenCalledWith('s1');
      expect(mockToastService.showSuccessKey).toHaveBeenCalledWith('researchGroup.schools.toastMessages.deleteSuccess');
      expect(mockSchoolApi.getSchoolsForAdmin).toHaveBeenCalledOnce();
    });

    it('should handle delete error', async () => {
      mockSchoolApi.deleteSchool.mockReturnValue(throwError(() => new Error('Error')));

      await component.onDeleteSchool('s1');

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.schools.toastMessages.deleteFailed');
    });
  });
});
