import { describe, it, expect } from 'vitest';
import { MissingTranslationHandlerParams, TranslateService } from '@ngx-translate/core';
import { MissingTranslationHandlerImpl } from 'app/config/translation.config';

describe('MissingTranslationHandlerImpl', () => {
  it('should mark the missing key without interpolating its params', () => {
    const translateService: TranslateService = Object.create(TranslateService.prototype);
    const params: MissingTranslationHandlerParams = {
      key: 'user.greeting',
      translateService,
      interpolateParams: { username: 'Alice' },
    };

    expect(new MissingTranslationHandlerImpl().handle(params)).toBe('translation-not-found[user.greeting]');
  });
});
