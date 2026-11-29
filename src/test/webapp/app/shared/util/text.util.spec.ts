import { describe, it, expect } from 'vitest';
import { extractTextFromHtml, hasText } from 'app/shared/util/text.util';

describe('extractTextFromHtml', () => {
  it('should handle nested tags', () => {
    expect(extractTextFromHtml('<div><b>Test</b> Value</div>')).toBe('Test Value');
  });
});

describe('hasText', () => {
  it.each<[string, string | undefined, boolean]>([
    ['an empty string as absent', '', false],
    ['undefined as absent', undefined, false],
    ['whitespace as present', ' ', true],
  ])('should treat %s', (_description, value, expected) => {
    expect(hasText(value)).toBe(expected);
  });
});
