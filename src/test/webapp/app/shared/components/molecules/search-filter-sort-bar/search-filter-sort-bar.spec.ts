import { TestBed } from '@angular/core/testing';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { SearchFilterSortBar } from 'app/shared/components/molecules/search-filter-sort-bar/search-filter-sort-bar';
import { provideTranslateMock } from 'util/translate.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';

describe('SearchFilterSortBar', () => {
  function createSearchFilterSortBarFixture() {
    const fixture = TestBed.createComponent(SearchFilterSortBar);
    fixture.componentRef.setInput('singleEntity', 'item');
    fixture.componentRef.setInput('multipleEntities', 'items');
    fixture.componentRef.setInput('totalRecords', 0);
    fixture.componentRef.setInput('filters', []);
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(async () => {
    vi.useFakeTimers();

    await TestBed.configureTestingModule({
      imports: [SearchFilterSortBar],
      providers: [provideFontAwesomeTesting(), provideTranslateMock()],
    }).compileComponents();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('should emit only the latest search text once the debounce has passed', () => {
    const fixture = createSearchFilterSortBarFixture();
    const searchOutputSpy = vi.spyOn(fixture.componentInstance.searchOutput, 'emit');

    fixture.componentInstance.inputText.set('first search');
    fixture.componentInstance.onSearch();

    vi.advanceTimersByTime(100);
    fixture.componentInstance.inputText.set('second search');
    fixture.componentInstance.onSearch();

    vi.advanceTimersByTime(299);
    expect(searchOutputSpy).not.toHaveBeenCalled();

    vi.advanceTimersByTime(1);
    expect(searchOutputSpy).toHaveBeenCalledOnce();
    expect(searchOutputSpy).toHaveBeenCalledWith('second search');
  });
});
