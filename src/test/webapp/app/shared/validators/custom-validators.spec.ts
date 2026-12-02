import { htmlTextRequiredValidator, htmlTextMaxLengthValidator } from 'app/shared/validators/custom-validators';
import { FormControl } from '@angular/forms';
import { describe, it, expect } from 'vitest';

describe('HTML text validators', () => {
  it.each([
    ['<p></p>', { required: true }],
    ['<p><strong>Text</strong></p>', undefined],
  ])('should judge %s by its visible text when required', (html, expected) => {
    expect(htmlTextRequiredValidator(new FormControl(html))).toEqual(expected);
  });

  it('should count only the trimmed visible text towards the maximum length', () => {
    const validator = htmlTextMaxLengthValidator(5);

    expect(validator(new FormControl('<p><em>12345</em> </p>'))).toBeNull();
    expect(validator(new FormControl('<p>123<b>456</b></p>'))).toEqual({ maxlength: { requiredLength: 5, actualLength: 6 } });
  });
});
