import { FilterField, FilterOption } from 'app/shared/filter/filter.model';

describe('FilterField', () => {
  const option1 = new FilterOption('Option 1', 'opt1', 'key1');
  const option2 = new FilterOption('Option 2', 'opt2', 'key2');
  const options = [option1, option2];

  it('should clone itself and its options', () => {
    const field = new FilterField('transKey', 'field1', options, [option1]);
    const clone = field.clone();
    expect(clone).not.toBe(field);
    expect(clone.options[0]).not.toBe(field.options[0]);
    expect(clone.selected[0]).not.toBe(field.selected[0]);
    expect(clone.field).toBe(field.field);
  });

  it.each([
    { scenario: 'no entry when nothing is selected', selected: [], expected: null },
    { scenario: 'the comma-separated selection', selected: [option1, option2], expected: ['field1', 'opt1,opt2'] },
  ])('should return $scenario as query param entry', ({ selected, expected }) => {
    const field = new FilterField('transKey', 'field1', options, selected);
    expect(field.getQueryParamEntry()).toEqual(expected);
  });
});
