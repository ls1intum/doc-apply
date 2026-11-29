import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { TabItem, TabViewComponent } from 'app/shared/components/molecules/tab-view/tab-view.component';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { provideTranslateMock } from 'util/translate.mock';

const DEFAULT_TABS: TabItem[] = [
  { id: 'general', translationKey: 'settings.tabs.general' },
  { id: 'qualifications', translationKey: 'settings.tabs.qualifications', icon: ['fas', 'file'] },
];

describe('TabViewComponent', () => {
  let fixture: ComponentFixture<TabViewComponent>;
  let component: TabViewComponent;

  const createComponent = (tabs: TabItem[], activeTabId?: string): void => {
    fixture = TestBed.createComponent(TabViewComponent);
    component = fixture.componentInstance;
    fixture.componentRef.setInput('tabs', tabs);

    if (activeTabId !== undefined) {
      fixture.componentRef.setInput('activeTabId', activeTabId);
    }

    fixture.detectChanges();
  };

  beforeEach(async () => {
    class ResizeObserverMock {
      observe = vi.fn();
      unobserve = vi.fn();
      disconnect = vi.fn();
    }

    global.ResizeObserver = ResizeObserverMock;

    await TestBed.configureTestingModule({
      imports: [TabViewComponent],
      providers: [provideTranslateMock(), provideFontAwesomeTesting()],
    }).compileComponents();
  });

  it.each<[TabItem[], string | undefined, string | undefined]>([
    [DEFAULT_TABS, 'qualifications', 'qualifications'],
    [DEFAULT_TABS, undefined, 'general'],
  ])('should resolve currentTabValue for tabs=%o activeTabId=%s', (tabs, activeTabId, expected) => {
    createComponent(tabs, activeTabId);

    expect(component.currentTabValue()).toBe(expected);
  });

  it('should emit tabChange for string ids and ignore non-string values', () => {
    createComponent(DEFAULT_TABS);

    const emitSpy = vi.spyOn(component.tabChange, 'emit');
    component.onTabChange('qualifications');
    component.onTabChange(1);
    component.onTabChange(undefined);

    expect(emitSpy).toHaveBeenCalledOnce();
    expect(emitSpy).toHaveBeenCalledWith('qualifications');
  });
});
