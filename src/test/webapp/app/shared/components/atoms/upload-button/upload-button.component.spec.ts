import { TestBed } from '@angular/core/testing';
import { describe, it, expect, beforeEach, vi, afterEach } from 'vitest';

import { UploadButtonComponent, DocumentType } from 'app/shared/components/atoms/upload-button/upload-button.component';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { provideTranslateMock } from 'util/translate.mock';

import rxjs, { of } from 'rxjs';
import { createToastServiceMock, provideToastServiceMock, ToastServiceMock } from 'util/toast-service.mock';
import { provideHttpClientMock } from 'util/http-client.mock';
import {
  ApplicationResourceApiMock,
  createApplicationResourceApiMock,
  provideApplicationResourceApiMock,
} from 'util/application-resource-api.service.mock';
import {
  ApplicantResourceApiMock,
  createApplicantResourceApiMock,
  provideApplicantResourceApiMock,
} from 'util/applicant-resource-api.service.mock';
import { DocumentResourceApi } from 'app/generated/api/document-resource-api';
import { DocumentCacheService } from 'app/service/document-cache.service';

describe('UploadButtonComponent', () => {
  let applicationApi: ApplicationResourceApiMock;
  let applicantApi: ApplicantResourceApiMock;
  let toastService: ToastServiceMock;

  function createUploadButtonFixture(inputs: {
    documentType: DocumentType;
    applicationId: string;
    deferUpload?: boolean;
    allowMultiple?: boolean;
  }) {
    const fixture = TestBed.createComponent(UploadButtonComponent);
    Object.entries(inputs).forEach(([key, value]) => {
      fixture.componentRef.setInput(key, value);
    });
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(async () => {
    applicationApi = createApplicationResourceApiMock();
    applicantApi = createApplicantResourceApiMock();
    toastService = createToastServiceMock();
    await TestBed.configureTestingModule({
      imports: [UploadButtonComponent],
      providers: [
        provideApplicationResourceApiMock(applicationApi),
        provideApplicantResourceApiMock(applicantApi),
        provideToastServiceMock(toastService),
        provideHttpClientMock(),
        provideFontAwesomeTesting(),
        provideTranslateMock(),
        { provide: DocumentResourceApi, useValue: { downloadDocument: vi.fn().mockReturnValue(of({ body: new ArrayBuffer(0) })) } },
        { provide: DocumentCacheService, useValue: { get: vi.fn(), set: vi.fn() } },
      ],
    }).compileComponents();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('should show error if file exceeds max upload size', async () => {
    const fixture = createUploadButtonFixture({ applicationId: '1234', documentType: 'CV' });
    const component = fixture.componentInstance;

    const toastSpy = vi.spyOn(toastService, 'showErrorKey');

    const bigFile = new File([new ArrayBuffer(26 * 1024 * 1024)], 'bigfile.pdf'); // 26MB (exceeds 25MB limit)
    await component.onFileSelected([bigFile]);

    expect(toastSpy).toHaveBeenCalledWith('entity.upload.error.too_large_detailed', {
      maxSize: '25',
      totalSize: `bigfile.pdf (${component.formatSize(26 * 1024 * 1024)})`,
    });
    expect(component.selectedFiles()).toBe(undefined);
  });

  it('should ignore files that are not PDFs', async () => {
    const fixture = createUploadButtonFixture({ applicationId: '1234', documentType: 'CV' });
    const component = fixture.componentInstance;

    await component.onFileSelected([new File(['x'], 'photo.png', { type: 'image/png' })]);

    expect(applicationApi.uploadDocuments).not.toHaveBeenCalled();
    expect(component.documentIds()).toBe(undefined);
  });

  it('should upload the files picked in the native file dialog', async () => {
    const fixture = createUploadButtonFixture({ applicationId: '1234', documentType: 'CV' });
    const component = fixture.componentInstance;
    const mockDoc = [{ id: '1', name: 'cv.pdf', size: 3 }];
    applicationApi.uploadDocuments.mockReturnValue(of(mockDoc));

    const fileInput: HTMLInputElement = fixture.nativeElement.querySelector('input[type="file"]');
    const pickedFile = new File(['abc'], 'cv.pdf', { type: 'application/pdf' });
    Object.defineProperty(fileInput, 'files', { value: [pickedFile] });
    fileInput.dispatchEvent(new Event('change'));
    await fixture.whenStable();

    expect(applicationApi.uploadDocuments).toHaveBeenCalledWith('1234', 'CV', pickedFile);
    expect(component.documentIds()).toEqual(mockDoc);
  });

  it('should delete a document and update the list', async () => {
    const fixture = createUploadButtonFixture({ applicationId: '1234', documentType: 'CV' });
    const component = fixture.componentInstance;

    const doc1 = { id: '1', name: 'doc1', size: 1234 };
    const doc2 = { id: '2', name: 'doc2', size: 5678 };
    component.documentIds.set([doc1, doc2]);

    await component.deleteDictionary(doc1);

    expect(applicationApi.deleteDocumentFromApplication).toHaveBeenCalledWith('1');
    expect(component.documentIds()).toEqual([doc2]);
  });

  it('should upload applicant profile documents when configured for applicant profile target', async () => {
    const fixture = createUploadButtonFixture({ applicationId: 'unused-app-id', documentType: 'CV' });
    const component = fixture.componentInstance;
    fixture.componentRef.setInput('uploadTarget', 'applicantProfile');

    const uploadedDoc = [{ id: 'profile-doc-1', name: 'cv.pdf', size: 1234 }];
    applicantApi.uploadApplicantProfileDocuments.mockReturnValue(of(uploadedDoc));

    await component.onFileSelected([new File([''], 'cv.pdf', { type: 'application/pdf' })]);

    expect(applicantApi.uploadApplicantProfileDocuments).toHaveBeenCalledOnce();
    expect(applicantApi.uploadApplicantProfileDocuments).toHaveBeenCalledWith('CV', expect.any(File));
    expect(component.documentIds()).toEqual(uploadedDoc);
  });

  it('should show error toast if deletion fails', async () => {
    const fixture = createUploadButtonFixture({ applicationId: '1234', documentType: 'CV' });
    const component = fixture.componentInstance;

    const toastSpy = vi.spyOn(toastService, 'showErrorKey');

    const error = new Error('Delete failed');

    vi.spyOn(applicationApi, 'deleteDocumentFromApplication').mockReturnValue(rxjs.throwError(() => error));

    vi.spyOn(rxjs, 'firstValueFrom').mockRejectedValue(error);

    const document = { id: '1', name: 'doc1', size: 1234 };
    component.documentIds.set([document]);

    await component.deleteDictionary(document);

    expect(toastSpy).toHaveBeenCalledWith('entity.upload.error.delete_failed');
  });

  it('should show error toast if renaming fails', async () => {
    const fixture = createUploadButtonFixture({ applicationId: 'app-id', documentType: 'CV' });
    const component = fixture.componentInstance;

    const toastSpy = vi.spyOn(toastService, 'showErrorKey');

    vi.spyOn(applicationApi, 'renameDocument').mockReturnValue(rxjs.throwError(() => new Error('Rename failed')));

    vi.spyOn(rxjs, 'firstValueFrom').mockRejectedValue(new Error('Rename failed'));

    const doc = { id: '1', name: 'newName', size: 1234 };
    component.documentIds.set([doc]);

    await component.renameDocument(doc);

    expect(toastSpy).toHaveBeenCalledWith('entity.upload.error.rename_failed');
  });

  it('should handle error during upload and show error toast', async () => {
    const fixture = createUploadButtonFixture({ applicationId: '1234', documentType: 'CV' });
    const component = fixture.componentInstance;

    const mockFile = new File(['test content'], 'test.pdf');
    component.selectedFiles.set([mockFile]);

    const toastSpy = vi.spyOn(toastService, 'showErrorKey');

    const firstValueFromSpy = vi.spyOn(rxjs, 'firstValueFrom').mockRejectedValue(new Error('Simulated upload failure'));

    await component.onUpload();

    expect(toastSpy).toHaveBeenCalledWith('entity.upload.error.upload_failed');

    expect(component.isUploading()).toBe(false);
    expect(component.documentIds()).toBe(undefined);

    firstValueFromSpy.mockRestore();
  });

  it('should rename document if name is valid and update documentIds correctly', async () => {
    const fixture = createUploadButtonFixture({ applicationId: 'app-id', documentType: 'CV' });
    const component = fixture.componentInstance;

    const docId = 'doc-1';
    const newName = 'UpdatedName';

    component.documentIds.set([
      { id: 'doc-1', name: 'OldName', size: 1000 },
      { id: 'doc-2', name: 'OtherDoc', size: 2000 },
    ]);

    await component.renameDocument({ id: docId, name: newName, size: 3 });

    const updatedDocs = component.documentIds();
    expect(updatedDocs?.length).toBe(2);
    expect(updatedDocs?.find(d => d.id === docId)?.name).toBe(newName);
    expect(updatedDocs?.find(d => d.id === 'doc-2')?.name).toBe('OtherDoc');
  });

  it('should remove a deferred queued file by placeholder id after renaming and deleting it', async () => {
    const fixture = createUploadButtonFixture({ applicationId: '1234', documentType: 'CV', deferUpload: true });
    const component = fixture.componentInstance;

    await component.onFileSelected([new File(['old-content'], 'original.pdf', { type: 'application/pdf' })]);

    const queuedDocument = component.documentIds()?.[0];
    expect(queuedDocument).toBeDefined();
    if (!queuedDocument) {
      return;
    }

    await component.renameDocument({ id: queuedDocument.id, name: 'renamed.pdf', size: queuedDocument.size });

    const renamedDocument = component.documentIds()?.[0];
    expect(renamedDocument).toBeDefined();
    expect(renamedDocument?.name).toBe('renamed.pdf');
    expect(component.queuedFiles()[0].name).toBe('renamed.pdf');

    if (!renamedDocument) {
      return;
    }

    await component.deleteDictionary(renamedDocument);

    expect(component.documentIds()).toEqual([]);
    expect(component.queuedFiles()).toEqual([]);
    expect(applicationApi.deleteDocumentFromApplication).not.toHaveBeenCalled();
  });

  describe('Duplicate Handling', () => {
    it('should detect duplicate filename and show dialog instead of uploading', async () => {
      vi.useFakeTimers();
      const fixture = createUploadButtonFixture({ applicationId: '1234', documentType: 'CV' });
      const component = fixture.componentInstance;

      component.documentIds.set([{ id: '1', name: 'existing.pdf', size: 1000 }]);

      const newFile = new File(['content'], 'existing.pdf');
      const uploadSpy = vi.spyOn(component, 'onUpload');

      await component.onFileSelected([newFile]);

      await vi.runAllTimersAsync();

      expect(component.showDuplicateDialog()).toBe(true);
      expect(component.pendingDuplicateFile()).toBe(newFile);
      expect(component.duplicateFileName()).toBe('existing.pdf');
      expect(uploadSpy).not.toHaveBeenCalled();

      vi.useRealTimers();
    });

    it('should replace duplicate file: delete old then upload new', async () => {
      const fixture = createUploadButtonFixture({ applicationId: '1234', documentType: 'CV' });
      const component = fixture.componentInstance;

      const existingDoc = { id: 'old-id', name: 'duplicate.pdf', size: 1000 };
      component.documentIds.set([existingDoc]);

      const newFile = new File(['new content'], 'duplicate.pdf');
      component.pendingDuplicateFile.set(newFile);

      applicationApi.deleteDocumentFromApplication.mockReturnValue(of({}));
      applicationApi.uploadDocuments.mockReturnValue(of([{ id: 'new-id', name: 'duplicate.pdf', size: 2000 }]));

      await runSilently(() => component.onConfirmDuplicate());

      expect(applicationApi.deleteDocumentFromApplication).toHaveBeenCalledWith('old-id');
      expect(applicationApi.uploadDocuments).toHaveBeenCalledOnce();

      expect(component.documentIds()).toEqual([{ id: 'new-id', name: 'duplicate.pdf', size: 2000 }]);
    });
  });

  describe('Auth gate via requestAuth', () => {
    it('should invoke requestAuth when applicationId is empty', async () => {
      const fixture = TestBed.createComponent(UploadButtonComponent);
      const component = fixture.componentInstance;
      fixture.componentRef.setInput('documentType', 'CV');
      fixture.componentRef.setInput('applicationId', undefined);
      const trigger = vi.fn().mockImplementation(async () => {
        fixture.componentRef.setInput('applicationId', 'app-after-auth');
      });
      fixture.componentRef.setInput('requestAuth', trigger);
      fixture.detectChanges();

      await component.onFileSelected([new File([new ArrayBuffer(10)], 'cv.pdf')]);

      expect(trigger).toHaveBeenCalledOnce();
    });

    it('should not upload when applicationId is empty and the sign-in is cancelled', async () => {
      const fixture = TestBed.createComponent(UploadButtonComponent);
      const component = fixture.componentInstance;
      fixture.componentRef.setInput('documentType', 'CV');
      fixture.componentRef.setInput('applicationId', undefined);
      fixture.componentRef.setInput('requestAuth', () => Promise.reject(new Error('cancelled')));
      fixture.detectChanges();

      await component.onFileSelected([new File([new ArrayBuffer(10)], 'cv.pdf')]);

      expect(applicationApi.uploadDocuments).not.toHaveBeenCalled();
    });
  });
});
