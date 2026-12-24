import { LocalStorageService, ApplicationDraftData } from 'app/service/localStorage.service';

describe('LocalStorageService', () => {
  let service: LocalStorageService;

  beforeEach(() => {
    service = new LocalStorageService();
    localStorage.clear();
    sessionStorage.clear();
    vi.restoreAllMocks();
  });

  const emptyPersonalInfo: ApplicationDraftData['personalInfoData'] = {
    firstName: '',
    lastName: '',
    email: '',
    phoneNumber: '',
    dateOfBirth: '',
    website: '',
    linkedIn: '',
    street: '',
    city: '',
    postcode: '',
  };

  function makeDraft(timestamp: Date): ApplicationDraftData {
    return {
      personalInfoData: emptyPersonalInfo,
      applicationId: 'A123',
      jobId: 'J999',
      timestamp: timestamp.toISOString(),
    };
  }

  it('should save a draft under its application id and load it back', () => {
    service.saveApplicationDraft(makeDraft(new Date()));

    expect(sessionStorage.getItem('application_draft_A123')).not.toBeNull();
    expect(service.loadApplicationDraft('A123', undefined)?.applicationId).toBe('A123');
  });

  it('should keep drafts out of the storage that outlives the browser tab', () => {
    localStorage.setItem('application_draft_job_old', '{}');

    new LocalStorageService().saveApplicationDraft(makeDraft(new Date()));

    expect(Object.keys(localStorage).filter(key => key.startsWith('application_draft_'))).toEqual([]);
  });

  it('should save a draft under its job id when it has no application id', () => {
    const draftOnlyJob: ApplicationDraftData = {
      personalInfoData: emptyPersonalInfo,
      applicationId: '',
      jobId: 'J123',
      timestamp: new Date().toISOString(),
    };

    service.saveApplicationDraft(draftOnlyJob);

    expect(JSON.parse(sessionStorage.getItem('application_draft_job_J123') ?? '{}').jobId).toBe('J123');
  });

  it('should drop a draft older than 30 days instead of loading it', () => {
    service.saveApplicationDraft(makeDraft(new Date(Date.now() - 31 * 24 * 60 * 60 * 1000)));

    expect(service.loadApplicationDraft('A123', undefined)).toBeNull();
    expect(sessionStorage.getItem('application_draft_A123')).toBeNull();
  });

  it.each([
    { scenario: 'the stored value when it is valid', stored: '20', allowed: undefined, expected: 20 },
    { scenario: 'the fallback when the stored value is not allowed', stored: '7', allowed: [5, 10, 15, 20], expected: 10 },
  ])('should load $scenario as page size', ({ stored, allowed, expected }) => {
    localStorage.setItem('jobsPerPage', stored);

    expect(service.loadPageSize('jobsPerPage', 10, allowed)).toBe(expected);
  });
});
