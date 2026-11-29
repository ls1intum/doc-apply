import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { describe, it, expect, vi } from 'vitest';
import { provideRouter } from '@angular/router';

import FooterComponent from 'app/layouts/footer/footer.component';
import { ProfileService } from 'app/layouts/profiles/profile.service';
import { GitInfo, ProfileInfo } from 'app/layouts/profiles/profile-info.model';
import { provideTranslateMock } from 'util/translate.mock';

const gitInfo: GitInfo = {
  branch: 'main',
  commitHashShort: 'abc1234',
  commitHashFull: 'abc1234def5678ghi9012jkl3456mno7890pqrst',
  commitTime: '2026-05-10T16:24:58+0200',
  lastCommitter: 'Test Committer',
};

function buildComponent(profileInfo: Partial<ProfileInfo>): ComponentFixture<FooterComponent> {
  const profileServiceMock = {
    getProfileInfo: vi.fn().mockReturnValue(of(Object.assign({ activeProfiles: [] }, profileInfo))),
  };
  TestBed.configureTestingModule({
    imports: [FooterComponent],
    providers: [provideRouter([]), provideTranslateMock(), { provide: ProfileService, useValue: profileServiceMock }],
  });
  const fixture = TestBed.createComponent(FooterComponent);
  fixture.detectChanges();
  return fixture;
}

describe('FooterComponent', () => {
  it('should render the git info row with a link to the full commit sha when ribbonEnv and gitInfo are both present', () => {
    const fixture = buildComponent({ ribbonEnv: 'dev', gitInfo });
    const row = fixture.nativeElement.querySelector('[data-testid="footer-git-info"]');
    expect(row.textContent).toContain('main');
    expect(row.textContent).toContain('abc1234');
    expect(row.textContent).toContain('Test Committer');
    expect(row.querySelector('a').getAttribute('href')).toBe(
      'https://github.com/ls1intum/doc-apply/commit/abc1234def5678ghi9012jkl3456mno7890pqrst',
    );
  });

  it.each([
    { label: 'ribbonEnv', profileInfo: { gitInfo } },
    { label: 'gitInfo', profileInfo: { ribbonEnv: 'dev' } },
  ])('should hide the git info row when $label is missing', ({ profileInfo }) => {
    const fixture = buildComponent(profileInfo);
    expect(fixture.nativeElement.querySelector('[data-testid="footer-git-info"]')).toBeNull();
  });
});
