import { TranslateService } from '@ngx-translate/core';
import { describe, expect, it } from 'vitest';

import { getLocale, parseLocalDateString, toLocalDateString } from 'app/shared/util/date-time.util';

describe('getLocale', () => {
  it.each([
    ['de', 'de-DE'],
    ['fr', 'en-US'],
  ])('should return %s locale mapping as %s', (currentLang, expectedLocale) => {
    const translateService: TranslateService = Object.assign(Object.create(TranslateService.prototype), {
      getCurrentLang: () => currentLang,
    });

    expect(getLocale(translateService)).toBe(expectedLocale);
  });
});

describe('toLocalDateString', () => {
  it('should convert a date to YYYY-MM-DD using local date values', () => {
    expect(toLocalDateString(new Date(2025, 1, 3, 14, 30, 0, 0))).toBe('2025-02-03');
  });
});

describe('parseLocalDateString', () => {
  it('should parse a valid date as a local midnight date', () => {
    expect(parseLocalDateString('2025-02-28')).toEqual(new Date(2025, 1, 28));
  });

  it.each(['', '2025-02', '2025-02-30', '2025-13-01', '1900-01-01'])('should return undefined for invalid input %s', invalidValue => {
    expect(parseLocalDateString(invalidValue)).toBeUndefined();
  });
});
