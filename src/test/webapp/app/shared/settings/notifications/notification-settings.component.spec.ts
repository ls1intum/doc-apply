import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { of, throwError } from 'rxjs';
import { UserShortDTORolesEnum } from 'app/generated/model/user-short-dto';
import { NotificationSettingsComponent, NotificationGroup } from 'app/shared/settings/notifications/notification-settings.component';
import { EmailSettingResourceApi } from 'app/generated/api/email-setting-resource-api';
import { createToastServiceMock, provideToastServiceMock } from '../../../../util/toast-service.mock';
import { provideTranslateMock } from '../../../../util/translate.mock';
import { JobCardDTOSubjectAreaEnum as ApplicantSubjectAreaSubscriptionsEnum } from 'app/generated/model/job-card-dto';
import { EmailSettingDTO, EmailSettingDTOEmailTypeEnum } from 'app/generated/model/email-setting-dto';
import { createApplicantResourceApiMock, provideApplicantResourceApiMock } from 'util/applicant-resource-api.service.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';

const RolesEnum = UserShortDTORolesEnum;
const EmailTypeEnum = EmailSettingDTOEmailTypeEnum;
const SubjectAreaEnum = ApplicantSubjectAreaSubscriptionsEnum;

describe('NotificationSettingsComponent', () => {
  let fixture: ComponentFixture<NotificationSettingsComponent>;
  let component: NotificationSettingsComponent;
  let subjectAreaSubscriptions: () => NotificationSettingsComponent['subjectAreaSubscriptions'];
  let getSubmissionGroup: () => NotificationGroup;

  const emailSettingServiceMock = {
    getEmailSettings: vi.fn(),
    updateEmailSettings: vi.fn(),
  };

  const applicantApiMock = createApplicantResourceApiMock();
  const toastServiceMock = createToastServiceMock();
  const createComponent = () => {
    fixture = TestBed.createComponent(NotificationSettingsComponent);
    component = fixture.componentInstance;

    subjectAreaSubscriptions = () => component['subjectAreaSubscriptions'];
    getSubmissionGroup = () => {
      const groups = component['roleSettings']().get(RolesEnum.Applicant) ?? [];
      const group = groups.find(entry => entry.groupKey.includes('submission'));
      if (!group) {
        throw new Error('Expected applicant submission notification group');
      }
      return group;
    };
  };

  beforeEach(() => {
    vi.clearAllMocks();

    TestBed.configureTestingModule({
      imports: [NotificationSettingsComponent],
      providers: [
        { provide: EmailSettingResourceApi, useValue: emailSettingServiceMock },
        provideApplicantResourceApiMock(applicantApiMock),
        provideFontAwesomeTesting(),
        provideToastServiceMock(toastServiceMock),
        provideTranslateMock(),
      ],
    });

    createComponent();
  });

  describe('loadSettings', () => {
    it.each([
      [false, false],
      [undefined, true],
    ])('should treat ApplicationSent enabled=%s as group.enabled=%s', async (enabled, expected) => {
      emailSettingServiceMock.getEmailSettings.mockReturnValue(
        of<EmailSettingDTO[]>([
          { emailType: EmailTypeEnum.ApplicationSent, enabled },
          { emailType: EmailTypeEnum.ApplicationWithdrawn, enabled: true },
        ]),
      );
      applicantApiMock.getSubjectAreaSubscriptions.mockReturnValue(of([]));

      await component.loadSettings(RolesEnum.Applicant);

      expect(getSubmissionGroup().enabled).toBe(expected);
    });

    it('should show error toast and still mark loaded on service failure', async () => {
      emailSettingServiceMock.getEmailSettings.mockReturnValue(throwError(() => new Error('fail')));
      applicantApiMock.getSubjectAreaSubscriptions.mockReturnValue(of([]));

      await component.loadSettings(RolesEnum.Applicant);

      expect(toastServiceMock.showErrorKey).toHaveBeenCalledWith('settings.notifications.loadFailed');
      expect(component['loaded']()).toBe(true);
    });

    it('should load and sort subject area subscriptions for applicants only', async () => {
      emailSettingServiceMock.getEmailSettings.mockReturnValue(
        of<EmailSettingDTO[]>([{ emailType: EmailTypeEnum.JobPublishedSubjectArea, enabled: false }]),
      );
      applicantApiMock.getSubjectAreaSubscriptions.mockReturnValue(of([SubjectAreaEnum.Mathematics, SubjectAreaEnum.ComputerScience]));

      await component.loadSettings(RolesEnum.Applicant);

      expect(subjectAreaSubscriptions().selected()).toEqual([SubjectAreaEnum.ComputerScience, SubjectAreaEnum.Mathematics]);
      expect(component['subjectAreaNotificationsEnabled']()).toBe(false);
    });

    it('should clear subject area subscriptions for non-applicants and skip the API call', async () => {
      emailSettingServiceMock.getEmailSettings.mockReturnValue(of<EmailSettingDTO[]>([]));
      subjectAreaSubscriptions().selected.set([SubjectAreaEnum.ComputerScience]);

      await component.loadSettings(RolesEnum.Professor);

      expect(subjectAreaSubscriptions().selected()).toEqual([]);
      expect(applicantApiMock.getSubjectAreaSubscriptions).not.toHaveBeenCalled();
    });

    it.each([RolesEnum.Admin])('should ignore role-specific groups for %s, who has no configured groups', async role => {
      emailSettingServiceMock.getEmailSettings.mockReturnValue(
        of<EmailSettingDTO[]>([{ emailType: EmailTypeEnum.JobPublishedSubjectArea, enabled: false }]),
      );

      await component.loadSettings(role);

      expect(component['roleSettings']().has(role)).toBe(false);
      expect(component['loaded']()).toBe(true);
    });
  });

  describe('onToggleChanged', () => {
    it('should call updateEmailSettings with correct payload', () => {
      const group: NotificationGroup = {
        groupKey: 'test',
        descriptionKey: 'desc',
        emailTypes: [EmailTypeEnum.ApplicationSent, EmailTypeEnum.ApplicationWithdrawn],
        enabled: true,
      };

      emailSettingServiceMock.updateEmailSettings.mockReturnValue(of(undefined));

      component.onToggleChanged(group);

      expect(emailSettingServiceMock.updateEmailSettings).toHaveBeenCalledOnce();
      expect(emailSettingServiceMock.updateEmailSettings).toHaveBeenCalledWith([
        { emailType: EmailTypeEnum.ApplicationSent, enabled: true },
        { emailType: EmailTypeEnum.ApplicationWithdrawn, enabled: true },
      ]);
    });

    it('should reload the email notification groups when an update fails and a role is set', async () => {
      fixture.componentRef.setInput('currentRole', RolesEnum.Applicant);
      emailSettingServiceMock.updateEmailSettings.mockReturnValue(throwError(() => new Error('boom')));
      emailSettingServiceMock.getEmailSettings.mockReturnValue(of([]));
      const reloadSpy = vi.spyOn(component, 'loadEmailNotificationGroups').mockResolvedValue();

      component.onToggleChanged({
        groupKey: 'test',
        descriptionKey: 'desc',
        emailTypes: [EmailTypeEnum.ApplicationAccepted],
        enabled: false,
      });
      await Promise.resolve();

      expect(toastServiceMock.showErrorKey).toHaveBeenCalledWith('settings.notifications.saveFailed');
      expect(reloadSpy).toHaveBeenCalledWith(RolesEnum.Applicant);
    });
  });

  describe('onSubjectAreaToggleChanged', () => {
    it('should persist the subject area notification setting', () => {
      emailSettingServiceMock.updateEmailSettings.mockReturnValue(of(undefined));

      component.onSubjectAreaToggleChanged(false);

      expect(emailSettingServiceMock.updateEmailSettings).toHaveBeenCalledOnce();
      expect(emailSettingServiceMock.updateEmailSettings).toHaveBeenCalledWith([
        { emailType: EmailTypeEnum.JobPublishedSubjectArea, enabled: false },
      ]);
      expect(component['subjectAreaNotificationsEnabled']()).toBe(false);
    });

    it('should not clear selected subject areas when toggled off', () => {
      subjectAreaSubscriptions().selected.set([SubjectAreaEnum.ComputerScience, SubjectAreaEnum.Mathematics]);
      emailSettingServiceMock.updateEmailSettings.mockReturnValue(of(undefined));

      component.onSubjectAreaToggleChanged(false);

      expect(applicantApiMock.removeSubjectAreaSubscription).not.toHaveBeenCalled();
      expect(subjectAreaSubscriptions().selected()).toEqual([SubjectAreaEnum.ComputerScience, SubjectAreaEnum.Mathematics]);
    });

    it('should reload only when a role is set after a subject area toggle save failure', async () => {
      emailSettingServiceMock.updateEmailSettings.mockReturnValue(throwError(() => new Error('boom')));
      const reloadSpy = vi.spyOn(component, 'loadEmailNotificationGroups').mockResolvedValue();

      component.onSubjectAreaToggleChanged(false);
      await Promise.resolve();

      expect(toastServiceMock.showErrorKey).toHaveBeenCalledWith('settings.notifications.saveFailed');
      expect(reloadSpy).not.toHaveBeenCalled();

      fixture.componentRef.setInput('currentRole', RolesEnum.Applicant);
      component.onSubjectAreaToggleChanged(false);
      await Promise.resolve();

      expect(reloadSpy).toHaveBeenCalledWith(RolesEnum.Applicant);
    });
  });
});
