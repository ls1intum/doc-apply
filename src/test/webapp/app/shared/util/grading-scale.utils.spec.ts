import { describe, it, expect, beforeEach } from 'vitest';
import { FormControl } from '@angular/forms';
import {
  getGradeType,
  getLetterValue,
  isNumericInRange,
  detectLetterGrade,
  detectNumericGrade,
  detectFractionGrade,
  detectGradingScale,
  normalizeLimitsForGrade,
  shouldShowGradeWarning,
  setControlError,
  GradingScaleLimitsData,
} from 'app/shared/util/grading-scale.utils';

describe('getGradeType', () => {
  it.each([
    ['', 'invalid'],
    ['AB', 'invalid'],
    ['A++', 'invalid'],
    ['85%%', 'invalid'],
    ['85.', 'invalid'],
    ['A', 'letter'],
    ['B-', 'letter'],
    ['85,5%', 'percentage'],
    ['2,3', 'numeric'],
    ['1.7/4.0', 'numericFraction'],
    ['105/', 'invalid'],
    ['A/B', 'invalid'],
  ])('should classify %s as %s', (input, expected) => {
    expect(getGradeType(input)).toBe(expected);
  });
});

describe('detectFractionGrade', () => {
  it.each([
    ['105/110', { upperLimit: '110', lowerLimit: '66' }],
    ['1/3', { upperLimit: '3', lowerLimit: '2' }],
    ['105', null],
  ])('should map %s to %j', (input, expected) => {
    expect(detectFractionGrade(input)).toEqual(expected);
  });
});

describe('detectGradingScale', () => {
  it.each([
    ['105/110', { upperLimit: '110', lowerLimit: '66' }],
    ['AB', null],
    ['b', { upperLimit: 'A', lowerLimit: 'E' }],
    ['3.0', { upperLimit: '1.0', lowerLimit: '4.0', isPercentage: false }],
  ])('should detect the scale of %s as %j', (input, expected) => {
    expect(detectGradingScale(input)).toEqual(expected);
  });
});

describe('shouldShowGradeWarning', () => {
  it.each([
    ['105/110', false],
    ['105//110', true],
    ['A', false],
    ['', false],
    ['12345', true],
    ['A++', true],
    ['%85', true],
    ['1.2.3', true],
  ])('should return %s for %s', (input, expected) => {
    expect(shouldShowGradeWarning(input)).toBe(expected);
  });
});

describe('getLetterValue', () => {
  it('should order letters and their modifiers from best to worst', () => {
    expect(getLetterValue('A+')).toBeLessThan(getLetterValue('A'));
    expect(getLetterValue('A-')).toBeGreaterThan(getLetterValue('A'));
    expect(getLetterValue('A*')).toBe(getLetterValue('A+'));
    expect(getLetterValue('B')).toBeGreaterThan(getLetterValue('A'));
  });
});

describe('isNumericInRange', () => {
  it.each([
    ['2.5', '1.0', '4.0', true],
    ['5.0', '1.0', '4.0', false],
    ['2,5', '1.0', '4.0', true],
    ['30', '100', '50', false],
    ['110%', '100%', '50%', false],
    ['abc', '1.0', '4.0', false],
  ])('should return %s for grade=%s upper=%s lower=%s', (grade, upper, lower, expected) => {
    expect(isNumericInRange(grade, upper, lower)).toBe(expected);
  });
});

describe('detectLetterGrade', () => {
  it('should return null for non-letter or multi-letter input', () => {
    expect(detectLetterGrade('3.5')).toBeNull();
    expect(detectLetterGrade('AB')).toBeNull();
  });

  it('should set upperLimit to A+ when letter has a modifier', () => {
    expect(detectLetterGrade('B+')?.upperLimit).toBe('A+');
  });

  it('should return A to itself for a letter outside A-E range', () => {
    expect(detectLetterGrade('Z')).toEqual({ upperLimit: 'A', lowerLimit: 'Z' });
  });
});

describe('detectNumericGrade', () => {
  it.each([
    ['0.5', null],
    ['2.5', { upperLimit: '1.0', lowerLimit: '4.0', isPercentage: false }],
    ['5.0', { upperLimit: '6.0', lowerLimit: '4.0', isPercentage: false }],
    ['21.0', { upperLimit: '40', lowerLimit: '20', isPercentage: false }],
    ['60.0', { upperLimit: '100', lowerLimit: '50', isPercentage: false }],
    ['200', { upperLimit: '200', lowerLimit: '100', isPercentage: false }],
    ['75%', { upperLimit: '100%', lowerLimit: '50%', isPercentage: true }],
  ])('should detect the scale of %s as %j', (input, expected) => {
    expect(detectNumericGrade(input)).toEqual(expected);
  });
});

describe('normalizeLimitsForGrade', () => {
  const baseLimits: GradingScaleLimitsData = { upperLimit: '100', lowerLimit: '50' };

  it('should strip % from limits when grade is not a percentage', () => {
    const result = normalizeLimitsForGrade('3', { upperLimit: '100%', lowerLimit: '50%' });
    expect(result).toEqual({ upperLimit: '100', lowerLimit: '50', isPercentage: false });
  });

  it('should add % to limits when grade is a percentage', () => {
    const result = normalizeLimitsForGrade('75%', baseLimits);
    expect(result).toEqual({ upperLimit: '100%', lowerLimit: '50%', isPercentage: true });
  });

  it('should not double-add % if limits already have it', () => {
    const result = normalizeLimitsForGrade('75%', { upperLimit: '100%', lowerLimit: '50%' });
    expect(result.upperLimit).toBe('100%');
    expect(result.lowerLimit).toBe('50%');
  });
});

describe('setControlError', () => {
  let control: FormControl;

  beforeEach(() => {
    control = new FormControl('');
  });

  it('should preserve existing errors when adding a new one', () => {
    control.setErrors({ existingError: true });
    setControlError(control, 'customError', true);
    expect(control.errors).toEqual({ existingError: true, customError: true });
  });

  it('should remove only the specified error when hasError is false', () => {
    control.setErrors({ customError: true, otherError: true });
    setControlError(control, 'customError', false);
    expect(control.errors).toEqual({ otherError: true });
  });

  it('should set errors to null when the last error is removed', () => {
    control.setErrors({ onlyError: true });
    setControlError(control, 'onlyError', false);
    expect(control.errors).toBeNull();
  });
});
