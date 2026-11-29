import { describe, it, expect, beforeEach } from 'vitest';
import { FormControl } from '@angular/forms';
import {
  getGradeType,
  isNumericInRange,
  detectLetterGrade,
  detectNumericGrade,
  detectFractionGrade,
  detectGradingScale,
  normalizeLimitsForGrade,
  shouldShowGradeWarning,
  setControlError,
} from 'app/shared/util/grading-scale.utils';

describe('getGradeType', () => {
  it.each([
    ['', 'invalid'],
    ['A++', 'invalid'],
    ['B-', 'letter'],
    ['85,5%', 'percentage'],
    ['2,3', 'numeric'],
    ['1.7/4.0', 'numericFraction'],
  ])('should classify %s as %s', (input, expected) => {
    expect(getGradeType(input)).toBe(expected);
  });
});

describe('detectFractionGrade', () => {
  it.each([
    ['105/110', { upperLimit: '110', lowerLimit: '66' }],
    ['105', null],
  ])('should map %s to %j', (input, expected) => {
    expect(detectFractionGrade(input)).toEqual(expected);
  });
});

describe('detectGradingScale', () => {
  it.each([
    ['105/110', { upperLimit: '110', lowerLimit: '66' }],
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
    ['12345', true],
    ['A++', true],
  ])('should return %s for %s', (input, expected) => {
    expect(shouldShowGradeWarning(input)).toBe(expected);
  });
});

describe('isNumericInRange', () => {
  it.each([
    ['5.0', '1.0', '4.0', false],
    ['2,5', '1.0', '4.0', true],
    ['110%', '100%', '50%', false],
    ['abc', '1.0', '4.0', false],
  ])('should return %s for grade=%s upper=%s lower=%s', (grade, upper, lower, expected) => {
    expect(isNumericInRange(grade, upper, lower)).toBe(expected);
  });
});

describe('detectLetterGrade', () => {
  it.each([
    ['3.5', null],
    ['B+', { upperLimit: 'A+', lowerLimit: 'E' }],
    ['Z', { upperLimit: 'A', lowerLimit: 'Z' }],
  ])('should detect the scale of %s as %j', (input, expected) => {
    expect(detectLetterGrade(input)).toEqual(expected);
  });
});

describe('detectNumericGrade', () => {
  it.each([
    ['0.5', null],
    ['2.5', { upperLimit: '1.0', lowerLimit: '4.0', isPercentage: false }],
    ['21.0', { upperLimit: '40', lowerLimit: '20', isPercentage: false }],
    ['200', { upperLimit: '200', lowerLimit: '100', isPercentage: false }],
    ['75%', { upperLimit: '100%', lowerLimit: '50%', isPercentage: true }],
  ])('should detect the scale of %s as %j', (input, expected) => {
    expect(detectNumericGrade(input)).toEqual(expected);
  });
});

describe('normalizeLimitsForGrade', () => {
  it('should strip % from limits when grade is not a percentage', () => {
    const result = normalizeLimitsForGrade('3', { upperLimit: '100%', lowerLimit: '50%' });
    expect(result).toEqual({ upperLimit: '100', lowerLimit: '50', isPercentage: false });
  });

  it('should add % to limits once when grade is a percentage', () => {
    expect(normalizeLimitsForGrade('75%', { upperLimit: '100', lowerLimit: '50%' })).toEqual({
      upperLimit: '100%',
      lowerLimit: '50%',
      isPercentage: true,
    });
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

  it('should set errors to null when the last error is removed', () => {
    control.setErrors({ onlyError: true });
    setControlError(control, 'onlyError', false);
    expect(control.errors).toBeNull();
  });
});
