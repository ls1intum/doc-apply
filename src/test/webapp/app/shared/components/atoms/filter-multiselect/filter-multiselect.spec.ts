import { TestBed } from '@angular/core/testing';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { FilterMultiselect } from 'app/shared/components/atoms/filter-multiselect/filter-multiselect';
import { provideTranslateMock } from 'util/translate.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';

describe('FilterMultiselect', () => {
  const mockFilterOptions = ['Option A', 'Option B', 'Option C', 'Option D'];

  function createFilterMultiselectFixture(
    overrideInputs?: Partial<{
      filterId: string;
      filterLabel: string;
      filterSearchPlaceholder: string;
      filterOptions: string[];
      shouldTranslateOptions: boolean;
    }>,
  ) {
    const fixture = TestBed.createComponent(FilterMultiselect);

    fixture.componentRef.setInput('filterId', overrideInputs?.filterId ?? 'test-filter-id');
    fixture.componentRef.setInput('filterLabel', overrideInputs?.filterLabel ?? 'Test Filter');
    fixture.componentRef.setInput('filterSearchPlaceholder', overrideInputs?.filterSearchPlaceholder ?? 'Search...');
    fixture.componentRef.setInput('filterOptions', overrideInputs?.filterOptions ?? mockFilterOptions);
    fixture.componentRef.setInput('shouldTranslateOptions', overrideInputs?.shouldTranslateOptions ?? false);

    fixture.detectChanges();
    return fixture;
  }

  beforeEach(async () => {
    // jsdom does not implement scrollIntoView, which the highlight effect calls.
    Element.prototype.scrollIntoView = vi.fn();

    await TestBed.configureTestingModule({
      imports: [FilterMultiselect],
      providers: [provideFontAwesomeTesting(), provideTranslateMock()],
    }).compileComponents();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it.each<[string, string[]]>([
    ['Option A', ['Option A']],
    ['option b', ['Option B']],
  ])('should filter options for search term "%s"', (searchTerm, expected) => {
    const filterFixture = createFilterMultiselectFixture();
    filterFixture.componentInstance.searchTerm.set(searchTerm);

    expect(filterFixture.componentInstance.filteredOptions()).toEqual(expected);
  });

  it('should toggle option selection and emit change with filterId in correct order', () => {
    const filterFixture = createFilterMultiselectFixture({ filterId: 'custom-filter-id' });

    const filterChangeSpy = vi.spyOn(filterFixture.componentInstance.filterChange, 'emit');

    filterFixture.componentInstance.toggleOption('Option A');
    expect(filterFixture.componentInstance.selectedValues()).toEqual(['Option A']);
    expect(filterChangeSpy).toHaveBeenNthCalledWith(1, {
      filterId: 'custom-filter-id',
      selectedValues: ['Option A'],
    });

    filterFixture.componentInstance.toggleOption('Option B');
    expect(filterFixture.componentInstance.selectedValues()).toEqual(['Option A', 'Option B']);
    expect(filterChangeSpy).toHaveBeenNthCalledWith(2, {
      filterId: 'custom-filter-id',
      selectedValues: ['Option A', 'Option B'],
    });

    filterFixture.componentInstance.toggleOption('Option A');
    expect(filterFixture.componentInstance.selectedValues()).toEqual(['Option B']);
    expect(filterChangeSpy).toHaveBeenNthCalledWith(3, {
      filterId: 'custom-filter-id',
      selectedValues: ['Option B'],
    });

    expect(filterChangeSpy).toHaveBeenCalledTimes(3);
  });

  it('should close dropdown on outside click but keep open on inside click', () => {
    const fx = createFilterMultiselectFixture();
    fx.componentInstance.isOpen.set(true);

    const insideEl = fx.nativeElement.querySelector('.filter-multiselect') ?? fx.nativeElement;
    fx.componentInstance.onDocumentClick({ target: insideEl } as unknown as Event);
    expect(fx.componentInstance.isOpen()).toBe(true);

    fx.componentInstance.onDocumentClick({ target: document.createElement('div') } as unknown as Event);
    expect(fx.componentInstance.isOpen()).toBe(false);
  });

  it('should keep the dropdown open on a click inside the list, which renders outside the component', () => {
    const fx = createFilterMultiselectFixture();
    fx.componentInstance.toggleDropdown();
    fx.detectChanges();

    const option = document.querySelector<HTMLElement>('[data-testid="filter-option"]');
    expect(fx.nativeElement.contains(option)).toBe(false);
    option?.click();
    fx.detectChanges();

    expect(fx.componentInstance.isOpen()).toBe(true);
  });

  it('should select the highlighted option when Enter is pressed while the search field has focus', () => {
    const fx = createFilterMultiselectFixture();
    const comp = fx.componentInstance;
    comp.toggleDropdown();
    fx.detectChanges();

    const searchInput = document.querySelector('input[type="text"]') as HTMLInputElement;
    searchInput.focus();

    searchInput.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true }));
    searchInput.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
    fx.detectChanges();

    expect(comp.selectedValues()).toEqual(['Option A']);
  });

  it('should not reorder rendered options while the dropdown is open after a toggle', () => {
    const fx = createFilterMultiselectFixture();
    const comp = fx.componentInstance;
    comp.toggleDropdown();
    fx.detectChanges();

    const orderBefore = comp.visibleOptions().map(o => o.value);
    expect(orderBefore).toEqual(['Option A', 'Option B', 'Option C', 'Option D']);

    comp.toggleOption('Option C');
    fx.detectChanges();

    const orderAfter = comp.visibleOptions().map(o => o.value);
    expect(orderAfter).toEqual(orderBefore);
  });

  it('should re-snapshot the rendered order on the next open', () => {
    const fx = createFilterMultiselectFixture();
    const comp = fx.componentInstance;
    comp.selectedValues.set(['Option C']);
    comp.toggleDropdown();
    expect(comp.visibleOptions().map(o => o.value)).toEqual(['Option C', 'Option A', 'Option B', 'Option D']);
    comp.toggleDropdown();
    comp.toggleDropdown();
    expect(comp.visibleOptions().map(o => o.value)).toEqual(['Option C', 'Option A', 'Option B', 'Option D']);
  });

  it('should close the dropdown when focus moves to an element outside the component', () => {
    const fx = createFilterMultiselectFixture();
    const comp = fx.componentInstance;
    comp.isOpen.set(true);

    const outside = document.createElement('button');
    comp.onFocusOut({ relatedTarget: outside } as unknown as FocusEvent);

    expect(comp.isOpen()).toBe(false);
  });

  it('should keep the dropdown open when focus moves between elements inside the component', () => {
    const fx = createFilterMultiselectFixture();
    const comp = fx.componentInstance;
    comp.isOpen.set(true);

    const inside = fx.nativeElement.querySelector('.filter-multiselect') as HTMLElement;
    comp.onFocusOut({ relatedTarget: inside } as unknown as FocusEvent);

    expect(comp.isOpen()).toBe(true);
  });
});
