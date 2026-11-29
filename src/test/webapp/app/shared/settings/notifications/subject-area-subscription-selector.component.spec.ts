import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi, afterEach } from 'vitest';
import { JobCardDTOSubjectAreaEnum as SubjectAreaEnum } from 'app/generated/model/job-card-dto';
import { SubjectAreaSubscriptionSelectorComponent } from 'app/shared/settings/notifications/subject-area-subscription-selector.component';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { provideTranslateMock } from 'util/translate.mock';
import { getRequiredButton } from 'util/utility-methods/dom-query.util';

describe('SubjectAreaSubscriptionSelectorComponent', () => {
  let fixture: ComponentFixture<SubjectAreaSubscriptionSelectorComponent>;
  let component: SubjectAreaSubscriptionSelectorComponent;

  const computerScienceOption = {
    name: 'subjectAreas.ComputerScience',
    value: SubjectAreaEnum.ComputerScience,
  };
  const mathematicsOption = {
    name: 'subjectAreas.Mathematics',
    value: SubjectAreaEnum.Mathematics,
  };

  const setInputs = (
    overrides: Partial<{
      saving: boolean;
      filterOptions: string[];
      selectedValues: string[];
      selectedOptions: Array<{ name: string; value: SubjectAreaEnum }>;
    }> = {},
  ) => {
    fixture.componentRef.setInput('saving', overrides.saving ?? false);
    fixture.componentRef.setInput('filterOptions', overrides.filterOptions ?? [computerScienceOption.name, mathematicsOption.name]);
    fixture.componentRef.setInput('selectedValues', overrides.selectedValues ?? []);
    fixture.componentRef.setInput('selectedOptions', overrides.selectedOptions ?? []);
    fixture.detectChanges();
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [SubjectAreaSubscriptionSelectorComponent],
      providers: [provideFontAwesomeTesting(), provideTranslateMock()],
    }).compileComponents();

    fixture = TestBed.createComponent(SubjectAreaSubscriptionSelectorComponent);
    component = fixture.componentInstance;
    setInputs();
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it('should emit the removed subject area after the remove animation finishes', () => {
    vi.useFakeTimers();
    setInputs({
      selectedValues: [computerScienceOption.name],
      selectedOptions: [computerScienceOption],
    });
    const emitSpy = vi.spyOn(component.removeSubjectArea, 'emit');

    const removeButton = getRequiredButton(fixture.nativeElement, 'button[aria-label]');
    removeButton.click();

    expect(component['removingSubjectArea']()).toBe(SubjectAreaEnum.ComputerScience);
    expect(emitSpy).not.toHaveBeenCalled();

    vi.advanceTimersByTime(150);

    expect(emitSpy).toHaveBeenCalledOnce();
    expect(emitSpy).toHaveBeenCalledWith(SubjectAreaEnum.ComputerScience);
    expect(component['removingSubjectArea']()).toBeUndefined();
  });

  it('should ignore additional remove requests while a removal animation is already running', () => {
    vi.useFakeTimers();
    const emitSpy = vi.spyOn(component.removeSubjectArea, 'emit');

    component.onRemoveSubjectArea(SubjectAreaEnum.ComputerScience);
    component.onRemoveSubjectArea(SubjectAreaEnum.Mathematics);

    vi.advanceTimersByTime(150);

    expect(emitSpy).toHaveBeenCalledOnce();
    expect(emitSpy).toHaveBeenCalledWith(SubjectAreaEnum.ComputerScience);
  });
});
