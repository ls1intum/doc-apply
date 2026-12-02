import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';
import { Prose } from 'app/shared/components/atoms/prose/prose';

describe('Prose', () => {
  it.each<[string, string | undefined, string]>([
    ['no text is given', undefined, '—'],
    ['the text contains a script', '<b>ok</b><script>alert(1)</script>', '<b>ok</b>'],
  ])('should render safe HTML when %s', async (_case, text, expected) => {
    await TestBed.configureTestingModule({ imports: [Prose] }).compileComponents();
    const fixture = TestBed.createComponent(Prose);
    fixture.componentRef.setInput('text', text);
    fixture.detectChanges();

    expect(fixture.componentInstance.safeHtml()).toBe(expected);
  });
});
