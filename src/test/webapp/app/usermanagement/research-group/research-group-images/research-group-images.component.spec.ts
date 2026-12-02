import { ComponentFixture, TestBed } from '@angular/core/testing';
import { describe, it, expect, beforeEach } from 'vitest';
import { of, throwError } from 'rxjs';
import { ResearchGroupImagesComponent } from 'app/usermanagement/research-group/research-group-images/research-group-images.component';
import { ImageDTO } from 'app/generated/model/image-dto';
import { provideTranslateMock } from 'util/translate.mock';
import { provideToastServiceMock, createToastServiceMock } from 'util/toast-service.mock';
import { provideImageResourceApiMock, createImageResourceApiMock } from 'util/image-resource-api.service.mock';
import { provideActivatedRouteMock, createActivatedRouteMock } from 'util/activated-route.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';

const createFile = () => new File(['content'], 'banner.png', { type: 'image/png' });

describe('ResearchGroupImagesComponent', () => {
  let component: ResearchGroupImagesComponent;
  let fixture: ComponentFixture<ResearchGroupImagesComponent>;
  let mockImageApi: ReturnType<typeof createImageResourceApiMock>;
  let mockToastService: ReturnType<typeof createToastServiceMock>;
  let routeMock: ReturnType<typeof createActivatedRouteMock>;

  const imageInUse: ImageDTO = { imageId: 'i1', url: '/img/1.png', isInUse: true };
  const imageNotInUse: ImageDTO = { imageId: 'i2', url: '/img/2.png', isInUse: false };

  const createComponent = async () => {
    fixture = TestBed.createComponent(ResearchGroupImagesComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
    await fixture.whenStable();
  };

  beforeEach(async () => {
    mockImageApi = createImageResourceApiMock();
    mockImageApi.getResearchGroupJobBanners.mockReturnValue(of([imageInUse, imageNotInUse]));
    mockImageApi.getResearchGroupJobBannersByResearchGroup.mockReturnValue(of([imageNotInUse]));
    mockImageApi.uploadJobBanner.mockReturnValue(of(imageNotInUse));
    mockImageApi.uploadJobBannerForResearchGroup.mockReturnValue(of(imageInUse));
    mockImageApi.deleteImage.mockReturnValue(of({}));

    mockToastService = createToastServiceMock();
    routeMock = createActivatedRouteMock();

    await TestBed.configureTestingModule({
      imports: [ResearchGroupImagesComponent],
      providers: [
        provideImageResourceApiMock(mockImageApi),
        provideToastServiceMock(mockToastService),
        provideActivatedRouteMock(routeMock),
        provideTranslateMock(),
        provideFontAwesomeTesting(),
      ],
    }).compileComponents();
  });

  it('should load and upload through the own research group endpoints without a research group id', async () => {
    await createComponent();
    const file = createFile();

    component.uploadImage(file).subscribe();

    expect(mockImageApi.getResearchGroupJobBanners).toHaveBeenCalledOnce();
    expect(mockImageApi.getResearchGroupJobBannersByResearchGroup).not.toHaveBeenCalled();
    expect(component.allImages()).toEqual([imageInUse, imageNotInUse]);
    expect(mockImageApi.uploadJobBanner).toHaveBeenCalledWith(file);
    expect(mockImageApi.uploadJobBannerForResearchGroup).not.toHaveBeenCalled();
  });

  it('should load and upload through the admin endpoints for the research group id in the URL', async () => {
    routeMock.setQueryParams({ researchGroupId: 'rg-1' });
    await createComponent();
    const file = createFile();

    component.uploadImage(file).subscribe();

    expect(mockImageApi.getResearchGroupJobBannersByResearchGroup).toHaveBeenCalledWith('rg-1');
    expect(mockImageApi.getResearchGroupJobBanners).not.toHaveBeenCalled();
    expect(component.allImages()).toEqual([imageNotInUse]);
    expect(mockImageApi.uploadJobBannerForResearchGroup).toHaveBeenCalledWith('rg-1', file);
    expect(mockImageApi.uploadJobBanner).not.toHaveBeenCalled();
  });

  it('should show an error toast when loading images fails', async () => {
    mockImageApi.getResearchGroupJobBanners.mockReturnValue(throwError(() => new Error('Error')));

    await createComponent();

    expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.imageLibrary.error.loadFailed');
    expect(component.isLoading()).toBe(false);
  });

  describe('deleting', () => {
    it('should delete the image and remove it from the list', async () => {
      await createComponent();
      component.allImages.set([imageInUse, imageNotInUse]);

      await component.deleteImage('i1');

      expect(mockImageApi.deleteImage).toHaveBeenCalledWith('i1');
      expect(component.allImages()).toEqual([imageNotInUse]);
      expect(mockToastService.showSuccessKey).toHaveBeenCalledWith('researchGroup.imageLibrary.success.imageDeleted');
    });

    it('should show an error toast when delete fails', async () => {
      await createComponent();
      mockImageApi.deleteImage.mockReturnValue(throwError(() => new Error('Error')));

      await component.deleteImage('i1');

      expect(mockToastService.showErrorKey).toHaveBeenCalledWith('researchGroup.imageLibrary.error.deleteFailed');
    });
  });
});
