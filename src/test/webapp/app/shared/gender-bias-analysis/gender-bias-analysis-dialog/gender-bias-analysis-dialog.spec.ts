import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ComponentRef } from '@angular/core';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { createTranslateServiceMock, provideTranslateMock, TranslateServiceMock } from 'util/translate.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { BiasedIssueDTO as BiasedIssue } from 'app/generated/model/biased-issue-dto';
import { GenderBiasAnalysisDialogComponent } from 'app/shared/gender-bias-analysis/gender-bias-analysis-dialog/gender-bias-analysis-dialog';

describe('GenderBiasAnalysisDialogComponent', () => {
  let translateService: TranslateServiceMock;

  beforeEach(async () => {
    translateService = createTranslateServiceMock();
    await TestBed.configureTestingModule({
      imports: [GenderBiasAnalysisDialogComponent],
      providers: [provideTranslateMock(translateService), provideFontAwesomeTesting()],
    }).compileComponents();
  });

  function createComponentWithInputs(
    visible: boolean,
    result: BiasedIssue[] | undefined = undefined,
  ): {
    fixture: ComponentFixture<GenderBiasAnalysisDialogComponent>;
    component: GenderBiasAnalysisDialogComponent;
  } {
    const fixture = TestBed.createComponent(GenderBiasAnalysisDialogComponent);
    const componentRef = fixture.componentRef as ComponentRef<GenderBiasAnalysisDialogComponent>;
    componentRef.setInput('visible', visible);
    if (result !== undefined) {
      componentRef.setInput('result', result);
    }
    fixture.detectChanges();
    return { fixture, component: fixture.componentInstance };
  }

  describe('onVisibleChange', () => {
    it('should emit visibleChange and closeDialog when visibility is set to false', () => {
      const { component } = createComponentWithInputs(true);
      const visibleChangeSpy = vi.fn();
      const closeDialogSpy = vi.fn();
      component.visibleChange.subscribe(visibleChangeSpy);
      component.closeDialog.subscribe(closeDialogSpy);

      component.onVisibleChange(false);

      expect(visibleChangeSpy).toHaveBeenCalledWith(false);
      expect(closeDialogSpy).toHaveBeenCalledOnce();
    });
  });

  describe('formulation status', () => {
    it.each([
      [
        'non-inclusive',
        [
          { word: 'leader', type: 'NON_INCLUSIVE' },
          { word: 'decisive', type: 'NON_INCLUSIVE' },
          { word: 'supportive', type: 'INCLUSIVE' },
        ],
        'NON_INCLUSIVE',
        'genderDecoder.formulationTexts.nonInclusive',
        'genderDecoder.explanations.nonInclusive',
        'warn',
      ],
      ['empty', [], 'NEUTRAL', 'genderDecoder.formulationTexts.neutral', 'genderDecoder.explanations.empty', 'info'],
    ])('should derive %s formulation from issue types', (_label, result, status, formulationKey, explanationKey, tagColor) => {
      const { component } = createComponentWithInputs(true, result as BiasedIssue[]);

      expect(component.codingStatus()).toBe(status);
      expect(component.codingTranslationKey()).toBe(formulationKey);
      expect(component.explanationTranslationKey()).toBe(explanationKey);
      expect(component.codingTagColor()).toBe(tagColor);
    });
  });

  describe('word filters and counts', () => {
    it('should return word counts for each type, treating words that differ only in case as one', () => {
      const { component } = createComponentWithInputs(true, [
        { word: 'leader', type: 'NON_INCLUSIVE' },
        { word: 'supportive', type: 'INCLUSIVE' },
        { word: 'Leader', type: 'NON_INCLUSIVE' },
        { word: 'supportive', type: 'INCLUSIVE' },
        { word: 'caring', type: 'INCLUSIVE' },
      ]);

      expect(component.nonInclusiveWordCounts().get('leader')).toBe(2);
      expect(component.inclusiveWordCounts().get('supportive')).toBe(2);
      expect(component.inclusiveWordCounts().get('caring')).toBe(1);
      expect(component.wordPanels()[1].words).toEqual([
        { word: 'caring', count: 1 },
        { word: 'supportive', count: 2 },
      ]);
    });
  });
});
