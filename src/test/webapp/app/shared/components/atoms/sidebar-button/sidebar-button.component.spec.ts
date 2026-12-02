import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { SidebarButtonComponent } from 'app/shared/components/atoms/sidebar-button/sidebar-button.component';
import { provideFontAwesomeTesting } from '../../../../../util/fontawesome.testing';
import { provideTranslateMock } from '../../../../../util/translate.mock';
import { createRouterMock, provideRouterMock, RouterMock } from '../../../../../util/router.mock';

describe('SidebarButtonComponent', () => {
  let fixture: ComponentFixture<SidebarButtonComponent>;
  let router: RouterMock;

  beforeEach(async () => {
    router = createRouterMock();

    TestBed.configureTestingModule({
      imports: [SidebarButtonComponent],
      providers: [provideFontAwesomeTesting(), provideTranslateMock(), provideRouterMock(router)],
    });

    fixture = TestBed.createComponent(SidebarButtonComponent);

    fixture.componentRef.setInput('icon', 'user');
    fixture.componentRef.setInput('label', 'Test Label');
    fixture.componentRef.setInput('link', '/');
    fixture.componentRef.setInput('isCollapsed', false);
    fixture.componentRef.setInput('isActive', false);

    fixture.detectChanges();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('should call router.navigate on click and log an error if navigation fails', async () => {
    const error = new Error('Test Navigation Error');
    const navigateSpy = vi.spyOn(router, 'navigate').mockRejectedValue(error);
    const consoleErrorSpy = vi.spyOn(console, 'error').mockImplementation(() => {});

    const buttonEl = fixture.debugElement.query(de => de.nativeElement?.tagName === 'BUTTON');
    buttonEl.triggerEventHandler('click', null);

    await fixture.whenStable();

    expect(navigateSpy).toHaveBeenCalledWith(['/']);
    expect(consoleErrorSpy).toHaveBeenCalledWith('Navigation error:', error);
  });
});
