import { describe, it, expect, beforeEach, vi } from 'vitest';
import { TestBed } from '@angular/core/testing';
import { TranslateService } from '@ngx-translate/core';
import { provideTranslateMock } from '../../../util/translate.mock';
import { formatGradeDisplay } from 'app/shared/language/pdf-labels';

describe('formatGradeDisplay', () => {
  const grade = '1.5';
  const upperLimit = '1.0';
  const lowerLimit = '4.0';
  let translate: TranslateService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideTranslateMock()],
    });
    translate = TestBed.inject(TranslateService);
  });

  it.each([
    ['', undefined, undefined, '-'],
    [grade, undefined, lowerLimit, grade],
    [grade, upperLimit, undefined, grade],
  ])('should return %s for grade=%s upper=%s lower=%s', (g, u, l, expected) => {
    expect(formatGradeDisplay(translate, g, u, l)).toBe(expected);
  });

  it('should append the translated grading scale when both limits are known', () => {
    const instantSpy = vi.spyOn(translate, 'instant');

    const result = formatGradeDisplay(translate, grade, upperLimit, lowerLimit);

    expect(result).toBe(`${grade} (entity.applicationPage2.helperText.gradingScale)`);
    expect(instantSpy).toHaveBeenCalledExactlyOnceWith('entity.applicationPage2.helperText.gradingScale', { upperLimit, lowerLimit });
  });
});
