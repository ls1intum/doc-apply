import { Dialog } from '@angular/cdk/dialog';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { describe, it, expect, beforeEach, vi, afterEach } from 'vitest';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';
import { provideTranslateMock } from 'util/translate.mock';
import { ConfirmDialog } from 'app/shared/components/atoms/confirm-dialog/confirm-dialog';

describe('ConfirmDialog', () => {
  async function createFixture(): Promise<ComponentFixture<ConfirmDialog>> {
    const fixture = TestBed.createComponent(ConfirmDialog);
    fixture.componentRef.setInput('label', 'Delete');
    fixture.componentRef.setInput('header', 'Confirm Deletion');
    fixture.componentRef.setInput('message', 'Are you sure you want to delete this item?');
    fixture.componentRef.setInput('confirmIcon', 'trash');
    fixture.componentRef.setInput('severity', 'danger');
    await fixture.whenStable();
    return fixture;
  }

  function dialog(): HTMLElement | null {
    return document.body.querySelector<HTMLElement>('[role="alertdialog"]');
  }

  function dialogButton(label: string): HTMLButtonElement | undefined {
    return Array.from(dialog()?.querySelectorAll('button') ?? []).find(button => button.textContent?.trim() === label);
  }

  async function openDialog(fixture: ComponentFixture<ConfirmDialog>): Promise<void> {
    fixture.componentInstance.confirm();
    await fixture.whenStable();
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ConfirmDialog],
      providers: [provideFontAwesomeTesting(), provideTranslateMock()],
    }).compileComponents();
  });

  afterEach(() => {
    TestBed.inject(Dialog).closeAll();
    vi.restoreAllMocks();
  });

  describe('Dialog Content', () => {
    it('should open when visible becomes true', async () => {
      const fixture = await createFixture();

      fixture.componentRef.setInput('visible', true);
      await fixture.whenStable();

      expect(dialog()).not.toBeNull();
    });
  });

  describe('Accept and Reject Behaviour', () => {
    it('should emit confirmed with its data and close when confirmed', async () => {
      const data = 'test-data-123';
      const fixture = await createFixture();
      fixture.componentRef.setInput('data', data);
      const confirmedSpy = vi.spyOn(fixture.componentInstance.confirmed, 'emit');
      const closedSpy = vi.spyOn(fixture.componentInstance.closed, 'emit');
      await openDialog(fixture);

      dialogButton('Delete')?.click();
      await fixture.whenStable();

      expect(confirmedSpy).toHaveBeenCalledExactlyOnceWith(data);
      expect(closedSpy).toHaveBeenCalledOnce();
      expect(dialog()).toBeNull();
    });

    it('should close without confirming when cancelled', async () => {
      const fixture = await createFixture();
      const confirmedSpy = vi.spyOn(fixture.componentInstance.confirmed, 'emit');
      const closedSpy = vi.spyOn(fixture.componentInstance.closed, 'emit');
      await openDialog(fixture);

      dialogButton('entity.action.cancel')?.click();
      await fixture.whenStable();

      expect(confirmedSpy).not.toHaveBeenCalled();
      expect(closedSpy).toHaveBeenCalledOnce();
      expect(dialog()).toBeNull();
    });
  });
});
