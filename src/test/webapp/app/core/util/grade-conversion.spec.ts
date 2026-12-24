import { convertToGermanGrade, formatGradeWithTranslation } from 'app/core/util/grade-conversion';
import { TranslateService } from '@ngx-translate/core';
import { createTranslateServiceMock } from 'util/translate.mock';

describe('grade-conversion', () => {
  describe('convertToGermanGrade', () => {
    it.each([
      ['percentage grades', '100%', '50%', '75%', 2.5, 0],
      ['letter grades', 'A', 'C', 'B', 2.5, 1],
    ])('should convert %s', (_label, best, worst, achieved, expected, precision) => {
      expect(convertToGermanGrade(best, worst, achieved)).toBeCloseTo(expected, precision);
    });

    it.each([['invalid letter grade', 'A', 'C', 'Z']])('should return null for %s', (_label, best, worst, achieved) => {
      expect(convertToGermanGrade(best, worst, achieved)).toBeNull();
    });
  });

  describe('formatGradeWithTranslation', () => {
    const translateService = createTranslateServiceMock() as unknown as TranslateService;

    it.each([
      ['conversion differs', '75', '100%', '50%', '2.5 (evaluation.details.converted)', true, 'evaluation.details.converterTooltip'],
      ['missing limits', '2.0', undefined, undefined, '2.0', false, 'evaluation.details.conversionFailedTooltip'],
    ])('should handle case when %s', (_label, grade, upper, lower, expectedDisplay, expectedConverted, expectedTooltip) => {
      const result = formatGradeWithTranslation(grade, upper, lower, translateService);
      expect(result.displayValue).toBe(expectedDisplay);
      expect(result.wasConverted).toBe(expectedConverted);
      expect(result.tooltipText).toBe(expectedTooltip);
    });

    it('should escape the grade limits when the conversion tooltip is built', () => {
      formatGradeWithTranslation('75', '100<i>x</i>', '50', translateService);

      expect(translateService.instant).toHaveBeenCalledWith(
        'evaluation.details.converterTooltip',
        expect.objectContaining({ upperLimit: '100&lt;i&gt;x&lt;/i&gt;' }),
      );
    });
  });
});
