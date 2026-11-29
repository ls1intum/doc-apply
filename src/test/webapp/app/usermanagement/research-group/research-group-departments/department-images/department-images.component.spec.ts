import { ComponentFixture, TestBed } from '@angular/core/testing';
import { describe, it, expect, beforeEach } from 'vitest';
import { of, throwError } from 'rxjs';
import { DepartmentImages } from 'app/usermanagement/research-group/research-group-departments/department-images/department-images.component';
import { ImageDTO } from 'app/generated/model/image-dto';
import { DepartmentDTO } from 'app/generated/model/department-dto';
import { provideTranslateMock } from 'util/translate.mock';
import { provideToastServiceMock, createToastServiceMock } from 'util/toast-service.mock';
import { provideDepartmentResourceApiMock, createDepartmentResourceApiMock } from 'util/department-resource-api.service.mock';
import { provideImageResourceApiMock, createImageResourceApiMock } from 'util/image-resource-api.service.mock';
import { provideActivatedRouteMock, createActivatedRouteMock } from 'util/activated-route.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';

const createFile = () => new File(['content'], 'banner.png', { type: 'image/png' });

describe('DepartmentImages', () => {
  let component: DepartmentImages;
  let fixture: ComponentFixture<DepartmentImages>;
  let mockImageApi: ReturnType<typeof createImageResourceApiMock>;
  let mockDepartmentApi: ReturnType<typeof createDepartmentResourceApiMock>;
  let mockToastService: ReturnType<typeof createToastServiceMock>;
  let routeMock: ReturnType<typeof createActivatedRouteMock>;

  const mockDepartments: DepartmentDTO[] = [
    { departmentId: 'd1', name: 'Dept 1' },
    { departmentId: 'd2', name: 'Dept 2' },
  ];

  const imageInUse: ImageDTO = { imageId: 'i1', url: '/img/1.png', isInUse: true };
  const imageNotInUse: ImageDTO = { imageId: 'i2', url: '/img/2.png', isInUse: false };

  const createComponent = async () => {
    fixture = TestBed.createComponent(DepartmentImages);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  };

  beforeEach(async () => {
    mockImageApi = createImageResourceApiMock();
    mockImageApi.getDefaultJobBanners.mockReturnValue(of([]));
    mockImageApi.uploadDefaultJobBanner.mockReturnValue(of(imageNotInUse));
    mockImageApi.deleteImage.mockReturnValue(of({}));

    mockDepartmentApi = createDepartmentResourceApiMock();
    mockDepartmentApi.getDepartments.mockReturnValue(of(mockDepartments));

    mockToastService = createToastServiceMock();
    routeMock = createActivatedRouteMock();

    await TestBed.configureTestingModule({
      imports: [DepartmentImages],
      providers: [
        provideImageResourceApiMock(mockImageApi),
        provideDepartmentResourceApiMock(mockDepartmentApi),
        provideToastServiceMock(mockToastService),
        provideActivatedRouteMock(routeMock),
        provideTranslateMock(),
        provideFontAwesomeTesting(),
      ],
    }).compileComponents();
  });

  describe('initialization', () => {
    it('should load departments and the images of the department preselected in the URL', async () => {
      routeMock.setQueryParams({ departmentId: 'd1' });
      mockImageApi.getDefaultJobBanners.mockReturnValue(of([imageInUse]));

      await createComponent();

      expect(component.selectedDepartment()?.value).toBe('d1');
      expect(mockImageApi.getDefaultJobBanners).toHaveBeenCalledWith('d1');
      expect(component.defaultImages()).toEqual([imageInUse]);
    });

    it('should show an error toast when departments fail to load', async () => {
      mockDepartmentApi.getDepartments.mockReturnValue(throwError(() => new Error('Error')));

      await createComponent();

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.departments.images.error.loadDepartments');
    });
  });

  describe('loadDefaultImages', () => {
    it('should show an error toast and clear the images when loading images fails', async () => {
      await createComponent();
      const option = { name: 'Dept 1', value: 'd1' };
      component.selectedDepartment.set(option);
      mockImageApi.getDefaultJobBanners.mockReturnValue(throwError(() => new Error('Error')));

      await component.loadDefaultImages();

      expect(component.defaultImages()).toEqual([]);
      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.departments.images.error.loadImages');
    });
  });

  describe('uploading', () => {
    it('should block the upload when no department is selected', async () => {
      await createComponent();
      component.selectedDepartment.set(undefined);
      let completed = false;

      component.uploadDefaultImage(createFile()).subscribe({ complete: () => (completed = true) });

      expect(completed).toBe(true);
      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.departments.images.error.noDepartment');
      expect(mockImageApi.uploadDefaultJobBanner).not.toHaveBeenCalled();
    });

    it('should upload a default image for the selected department', async () => {
      await createComponent();
      const file = createFile();
      component.selectedDepartment.set({ name: 'Dept 1', value: 'd1' });

      let received: ImageDTO | undefined;
      component.uploadDefaultImage(file).subscribe(value => {
        received = value;
      });

      expect(mockImageApi.uploadDefaultJobBanner).toHaveBeenCalledWith('d1', file);
      expect(received).toEqual(imageNotInUse);
    });
  });

  describe('deleting', () => {
    it('should delete an image and remove it from the list', async () => {
      await createComponent();
      component.defaultImages.set([imageInUse, imageNotInUse]);

      await component.onDeleteImage('i1');

      expect(mockImageApi.deleteImage).toHaveBeenCalledWith('i1');
      expect(component.defaultImages()).toEqual([imageNotInUse]);
      expect(mockToastService.showSuccessKey).toHaveBeenCalledWith('researchGroup.departments.images.success.imageDeleted');
    });

    it('should show an error toast when delete fails', async () => {
      await createComponent();
      mockImageApi.deleteImage.mockReturnValue(throwError(() => new Error('Error')));

      await component.onDeleteImage('i1');

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.departments.images.error.deleteFailed');
    });
  });
});
