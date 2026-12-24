import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { TranslateService } from '@ngx-translate/core';
import { of } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import TranslateDirective from 'app/shared/language/translate.directive';
import { createTranslateServiceMock, provideTranslateMock } from 'util/translate.mock';

@Component({
  imports: [TranslateDirective],
  template: `<p jhiTranslate="greeting" [translateValues]="{ name: name() }"></p>`,
})
class HostComponent {
  readonly name = signal('<b>Ada</b>');
}

describe('TranslateDirective', () => {
  let translateService: ReturnType<typeof createTranslateServiceMock>;

  beforeEach(() => {
    translateService = createTranslateServiceMock();
    TestBed.configureTestingModule({ imports: [HostComponent], providers: [provideTranslateMock(translateService)] });
  });

  it.each([
    ['keep the markup of a translation but show values as text', '<a href="https://example.com">Hi</a> ', 'Hi <b>Ada</b>', 'a'],
    ['remove event handlers from the rendered text', '<img src="x" onerror="x()"> ', ' <b>Ada</b>', 'img:not([onerror])'],
  ])('should %s', (_label, translation, expectedText, expectedElement) => {
    translateService.get = vi.fn((_key: string | string[], params?: object) => of(translation + Object.values(params ?? {}).join('')));

    const fixture = TestBed.createComponent(HostComponent);
    fixture.detectChanges();
    const paragraph: HTMLElement = fixture.nativeElement.querySelector('p');

    expect(paragraph.querySelector('b')).toBeNull();
    expect(paragraph.querySelector(expectedElement)).not.toBeNull();
    expect(paragraph.textContent).toBe(expectedText);
  });
});
