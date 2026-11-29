import { TestBed } from '@angular/core/testing';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { Sorting, SortOption } from 'app/shared/components/atoms/sorting/sorting';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { provideTranslateMock } from 'util/translate.mock';

describe('Sorting', () => {
  const mockSortOptions: SortOption[] = [
    { displayName: 'Name', fieldName: 'name', type: 'TEXT' },
    { displayName: 'Age', fieldName: 'age', type: 'NUMBER' },
    { displayName: 'Date', fieldName: 'date', type: 'TEXT' },
  ];

  function createSortingFixture() {
    const fixture = TestBed.createComponent(Sorting);
    fixture.componentRef.setInput('sortableFields', mockSortOptions);
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [Sorting],
      providers: [provideFontAwesomeTesting(), provideTranslateMock()],
    }).compileComponents();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('should change selected option and emit sort change', () => {
    const sortingFixture = createSortingFixture();

    const sortChangeSpy = vi.spyOn(sortingFixture.componentInstance.sortChange, 'emit');

    sortingFixture.componentInstance.onSortFieldChange({ name: 'Age', value: 'age' });

    expect(sortingFixture.componentInstance.selectedOption()).toEqual(mockSortOptions[1]);
    expect(sortChangeSpy).toHaveBeenCalledWith({
      field: 'age',
      direction: 'DESC',
    });
  });

  it('should set undefined option when empty value is selected', () => {
    const sortingFixture = createSortingFixture();

    const sortChangeSpy = vi.spyOn(sortingFixture.componentInstance.sortChange, 'emit');

    sortingFixture.componentInstance.onSortFieldChange({ name: '', value: '' });

    expect(sortingFixture.componentInstance.selectedOption()).toBeUndefined();
    expect(sortChangeSpy).toHaveBeenCalledWith({
      field: 'name',
      direction: 'DESC',
    });
  });

  it('should toggle direction and emit sort change', () => {
    const sortingFixture = createSortingFixture();

    const sortChangeSpy = vi.spyOn(sortingFixture.componentInstance.sortChange, 'emit');

    expect(sortingFixture.componentInstance.isAsc()).toBe(false);

    sortingFixture.componentInstance.toggleDirection();

    expect(sortingFixture.componentInstance.isAsc()).toBe(true);
    expect(sortChangeSpy).toHaveBeenCalledWith({
      field: 'name',
      direction: 'ASC',
    });

    sortingFixture.componentInstance.toggleDirection();

    expect(sortingFixture.componentInstance.isAsc()).toBe(false);
    expect(sortChangeSpy).toHaveBeenCalledWith({
      field: 'name',
      direction: 'DESC',
    });
  });
});
