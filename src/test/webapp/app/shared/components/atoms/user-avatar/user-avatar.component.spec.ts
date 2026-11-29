import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';
import { UserAvatarComponent } from 'app/shared/components/atoms/user-avatar/user-avatar.component';
import { provideThemeServiceMock } from 'util/theme.service.mock';

describe('UserAvatarComponent', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [UserAvatarComponent],
      providers: [provideThemeServiceMock()],
    }).compileComponents();
  });

  it.each<[string | undefined, string]>([
    ['   ', 'U'],
    ['Max Applicant', 'MA'],
    ['max', 'M'],
  ])('should derive the initials of %o as %o', (fullName, expected) => {
    const fixture = TestBed.createComponent(UserAvatarComponent);
    fixture.componentRef.setInput('fullName', fullName);
    fixture.detectChanges();

    expect(fixture.componentInstance.initials()).toBe(expected);
  });
});
