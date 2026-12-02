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
    it('should derive a non-inclusive formulation when non-inclusive issues dominate', () => {
      const { component } = createComponentWithInputs(true, [
        { word: 'leader', type: 'NON_INCLUSIVE' },
        { word: 'decisive', type: 'NON_INCLUSIVE' },
        { word: 'supportive', type: 'INCLUSIVE' },
      ]);

      expect(component.codingStatus()).toBe('NON_INCLUSIVE');
      expect(component.codingTranslationKey()).toBe('genderDecoder.formulationTexts.nonInclusive');
      expect(component.explanationTranslationKey()).toBe('genderDecoder.explanations.nonInclusive');
      expect(component.codingTagColor()).toBe('warn');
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
