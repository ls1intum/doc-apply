import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { EditorComponent } from 'app/shared/components/atoms/editor/editor.component';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { provideTranslateMock } from 'util/translate.mock';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { extractTextFromHtml } from 'app/shared/util/text.util';
import { provideHttpClientMock } from 'util/http-client.mock';
import { BiasedIssueDTO as BiasedIssue } from 'app/generated/model/biased-issue-dto';
import { ContentChange, QuillEditorComponent } from 'ngx-quill';
import Quill from 'quill';
import Delta from 'quill-delta';

function makeEditorEvent(html: string, source: ContentChange['source'] = 'user'): ContentChange {
  const plainText = extractTextFromHtml(html);
  const editor = new Quill(document.createElement('div'));
  editor.root.innerHTML = html;
  vi.spyOn(editor, 'setContents').mockImplementation(() => new Delta());
  vi.spyOn(editor, 'setSelection').mockImplementation(() => undefined);
  vi.spyOn(editor, 'getSelection').mockReturnValue({ index: 0, length: 0 });
  return {
    source,
    content: new Delta(),
    delta: new Delta(),
    oldDelta: new Delta(),
    html: html,
    text: plainText,
    editor,
  };
}

describe('EditorComponent', () => {
  function createFixture() {
    const fixture = TestBed.createComponent(EditorComponent);
    fixture.componentRef.setInput('label', 'Description');
    fixture.componentRef.setInput('required', true);
    fixture.componentRef.setInput('characterLimit', 100);
    fixture.componentRef.setInput('helperText', 'editor.helper.text');
    fixture.detectChanges();
    return fixture;
  }

  function setBiasedAnalysis(fixture: ComponentFixture<EditorComponent>, biasedAnalysis: BiasedIssue[] | undefined): void {
    fixture.componentRef.setInput('biasedAnalysis', biasedAnalysis);
    fixture.detectChanges();
  }

  function setEditorValue(fixture: ComponentFixture<EditorComponent>, value: string): void {
    fixture.componentRef.setInput('model', value);
    fixture.detectChanges();
  }

  function emitContentChange(fixture: ComponentFixture<EditorComponent>, event: ContentChange): void {
    fixture.debugElement.query(By.directive(QuillEditorComponent)).triggerEventHandler('onContentChanged', event);
    fixture.detectChanges();
  }

  function blurEditor(fixture: ComponentFixture<EditorComponent>): void {
    fixture.debugElement.query(By.css('.input-wrapper')).triggerEventHandler('focusout', new FocusEvent('focusout'));
    fixture.detectChanges();
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [EditorComponent, ReactiveFormsModule],
      providers: [provideFontAwesomeTesting(), provideTranslateMock(), provideHttpClientMock()],
    }).compileComponents();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('Basic functionality', () => {
    it.each([
      ['<p>' + 'x'.repeat(500) + '</p>', 500, 'text-negative', true],
      ['<p>' + 'x'.repeat(120) + '</p>', 120, 'text-warning', false],
    ])('should compute character count, color and over-limit state for %s', async (html, count, color, over) => {
      const fixture = createFixture();
      const comp = fixture.componentInstance;
      setEditorValue(fixture, html);
      await fixture.whenStable();

      expect(comp.characterCount()).toBe(count);
      expect(comp.charCounterColor()).toBe(color);
      expect(comp.isOverCharLimit()).toBe(over);
    });
  });

  describe('Error handling', () => {
    it('should not flag empty content as an error while loading (AI streaming)', () => {
      const fixture = createFixture();
      const comp = fixture.componentInstance;

      setEditorValue(fixture, '<p></p>');
      blurEditor(fixture);

      fixture.componentRef.setInput('loading', false);
      expect(comp.isEmpty()).toBe(true);

      fixture.componentRef.setInput('loading', true);
      expect(comp.isEmpty()).toBe(false);
    });
  });

  describe('Form control integration', () => {
    it('should patch form control when formControl exists', () => {
      const fixture = createFixture();
      const ctrl = new FormControl('');
      fixture.componentRef.setInput('control', ctrl);
      fixture.detectChanges();

      emitContentChange(fixture, makeEditorEvent('<p>Updated</p>'));
      expect(ctrl.value).toBe('<p>Updated</p>');
      expect(ctrl.dirty).toBe(true);
    });

    it('should keep highlight markup out of the form control when the editor content changes', () => {
      const fixture = createFixture();
      const control = new FormControl('<p>a young team</p>');
      fixture.componentRef.setInput('control', control);
      fixture.detectChanges();
      const highlighted =
        '<p>a <span class="compliance-highlight" data-category="CRITICAL_AGG">young</span>, ' +
        '<span class="gender-bias-highlight" data-gender-bias-highlight="non-inclusive">dominant</span> candidate</p>';
      const editor = fixture.debugElement.query(By.css('quill-editor'));

      expect(editor).not.toBeNull();
      editor.triggerEventHandler('onContentChanged', makeEditorEvent(highlighted));

      expect(control.value).toBe('<p>a young, dominant candidate</p>');
    });

    it('should fall back to model() and emit modelChange when no formControl is present', () => {
      const fixture = TestBed.createComponent(EditorComponent);
      const comp = fixture.componentInstance;

      setEditorValue(fixture, '<p>Model content</p>');
      const emitSpy = vi.spyOn(comp.modelChange, 'emit');

      expect(comp.editorValue()).toBe('<p>Model content</p>');

      emitContentChange(fixture, makeEditorEvent('<p>Standalone test</p>'));
      expect(emitSpy).toHaveBeenCalledWith('<p>Standalone test</p>');
    });
  });

  describe('Text change handling', () => {
    it('should not react when source is not user', () => {
      const fixture = createFixture();
      const comp = fixture.componentInstance;
      const emitSpy = vi.spyOn(comp.modelChange, 'emit');

      emitContentChange(fixture, makeEditorEvent('<p>Ignored</p>', 'api'));

      expect(emitSpy).not.toHaveBeenCalled();
    });

    it('should truncate when the text exceeds the buffer above the character limit', () => {
      const fixture = createFixture();
      const event = makeEditorEvent('<p>' + 'x'.repeat(1000) + '</p>');

      emitContentChange(fixture, event);

      expect(event.editor.setContents).toHaveBeenCalledOnce();
      expect(event.editor.setSelection).toHaveBeenCalledOnce();
    });
  });

  describe('Character limit edge cases', () => {
    it('should not truncate text when characterLimit is undefined', async () => {
      const fixture = TestBed.createComponent(EditorComponent);

      fixture.componentRef.setInput('characterLimit', undefined);
      fixture.detectChanges();
      await fixture.whenStable();

      const event = makeEditorEvent('<p>' + 'x'.repeat(560) + '</p>');

      emitContentChange(fixture, event);

      expect(event.editor.setContents).not.toHaveBeenCalled();
      expect(event.editor.setSelection).not.toHaveBeenCalled();
    });
  });

  describe('codingDisplay computed', () => {
    it.each([
      [
        'more non-inclusive than inclusive issues',
        [{ type: 'NON_INCLUSIVE' }, { type: 'NON_INCLUSIVE' }, { type: 'INCLUSIVE' }],
        'genderDecoder.formulationTexts.nonInclusive',
      ],
      [
        'more inclusive than non-inclusive issues',
        [{ type: 'INCLUSIVE' }, { type: 'INCLUSIVE' }, { type: 'NON_INCLUSIVE' }],
        'genderDecoder.formulationTexts.inclusive',
      ],
      ['balanced issues', [{ type: 'INCLUSIVE' }, { type: 'NON_INCLUSIVE' }], 'genderDecoder.formulationTexts.neutral'],
    ] as [string, BiasedIssue[] | undefined, string | undefined][])(
      'should return expected text for %s',
      (_label, biasedAnalysis, expected) => {
        const fixture = createFixture();
        const comp = fixture.componentInstance;

        setBiasedAnalysis(fixture, biasedAnalysis);

        expect(comp.codingDisplay()).toBe(expected);
      },
    );
  });

  describe('applyPendingHighlights', () => {
    /**
     * Replaces the Quill instance with a stub that records formatting calls for the given text.
     *
     * @param comp the editor under test
     * @param text the plain text the stub reports
     * @returns the recorded formatText mock and a function that restores the real editor
     */
    function stubQuill(comp: EditorComponent, text: string): { formatText: ReturnType<typeof vi.fn>; restore: () => void } {
      const formatText = vi.fn();
      const quillComponent = comp.quillEditorComponent();
      if (quillComponent === undefined) {
        throw new Error('Quill editor not rendered');
      }
      const originalEditor = quillComponent.quillEditor;
      Object.defineProperty(quillComponent, 'quillEditor', {
        configurable: true,
        value: { formatText, getLength: () => text.length, getText: () => text },
      });
      return {
        formatText,
        restore: () => Object.defineProperty(quillComponent, 'quillEditor', { configurable: true, value: originalEditor }),
      };
    }

    it.each([
      ['führung', 'Führung Personalführung\n'],
      ['lead', 'lead misleading\n'],
    ])('should highlight the gender-bias word %s only as a complete word', (word, text) => {
      const comp = createFixture().componentInstance;
      const { formatText, restore } = stubQuill(comp, text);
      comp.highlightTexts([{ kind: 'genderBias', text: word }]);

      comp.applyPendingHighlights();
      restore();

      const applied = formatText.mock.calls.filter(([, , format, value]) => format === 'genderBiasHighlight' && value === true);
      expect(applied).toEqual([[0, word.length, 'genderBiasHighlight', true]]);
    });

    it('should mark every occurrence of a compliance snippet with its category and issue key', () => {
      const comp = createFixture().componentInstance;
      const { formatText, restore } = stubQuill(comp, 'young team, young people\n');
      comp.highlightTexts([{ kind: 'compliance', text: 'Young', category: 'CRITICAL_AGG', key: 'issue-1' }]);

      comp.applyPendingHighlights();
      restore();

      const applied = formatText.mock.calls.filter(([, , format, value]) => format === 'customHighlight' && value !== false);
      expect(applied).toEqual([
        [0, 5, 'customHighlight', { category: 'CRITICAL_AGG', key: 'issue-1' }],
        [12, 5, 'customHighlight', { category: 'CRITICAL_AGG', key: 'issue-1' }],
      ]);
    });
  });

  describe('Clipboard Text Styling', () => {
    it.each([
      {
        name: 'filter attributes to the allowed list',
        input: {
          ops: [
            { insert: 'x', attributes: { bold: true, italic: false, color: 'red', unknown: 1, align: 'center', background: '#fff' } },
            { insert: 'Click Me', attributes: { link: 'https://vitest.dev', header: 1, bad: 'style' } },
          ],
        },
        expected: [
          { insert: 'x', attributes: { bold: true, italic: false, align: 'center' } },
          { insert: 'Click Me', attributes: { link: 'https://vitest.dev', header: 1 } },
        ],
      },
      {
        name: 'remove attributes when none are allowed',
        input: { ops: [{ insert: 'x', attributes: { color: 'red', style: 'foo' } }] },
        expected: [{ insert: 'x', attributes: undefined }],
      },
    ])('should $name', ({ input, expected }) => {
      const fixture = createFixture();
      const comp = fixture.componentInstance;

      const matcherFn = comp.quillModules.clipboard.matchers[0][1];
      if (typeof matcherFn !== 'function') {
        throw new Error('Expected clipboard matcher to be a function');
      }
      const result = matcherFn(document.createElement('div'), input);

      expect(result.ops).toEqual(expected);
    });
  });
});
