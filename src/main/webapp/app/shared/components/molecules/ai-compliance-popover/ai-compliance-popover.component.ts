import { CommonModule } from '@angular/common';
import { ComplianceIssueDTO } from 'app/generated/model/compliance-issue-dto';
import { Component, ElementRef, computed, effect, inject, input, output } from '@angular/core';
import { ComplianceIssueDTOActionEnum } from 'app/generated/model/compliance-issue-dto';
import { SuggestionSystemComponent } from 'app/shared/components/molecules/suggestion-system/suggestion-system.component';

@Component({
  selector: 'jhi-compliance-popover',
  standalone: true,
  imports: [CommonModule, SuggestionSystemComponent],
  templateUrl: './ai-compliance-popover.component.html',
})
/**
 * Floating popover for a single compliance issue.
 *
 * Shows the issue's article, explanation and AI suggestion, and lets the user either
 * apply the suggestion or dismiss the issue. The parent owns the issue list and the
 * popover position; this component only reports what the user chose.
 */
export class CompliancePopoverComponent {
  /** Issue to display. While undefined the popover stays hidden. */
  issue = input<ComplianceIssueDTO | undefined>(undefined);

  /** Viewport X coordinate. Positions the popover horizontally near the hovered word. */
  x = input<number>(0);

  /** Viewport Y coordinate. Positions the popover just below the highlighted span. */
  y = input<number>(0);

  /** Emits the displayed issue when the user applies its suggestion. */
  readonly accept = output<ComplianceIssueDTO>();

  /** Emits the displayed issue when the user dismisses it without applying the suggestion. */
  readonly dismiss = output<ComplianceIssueDTO>();

  /** Emits when the pointer leaves the popover, a click lands outside it or Escape is pressed, so the parent can hide it. */
  readonly closed = output();

  /** Translation key for the action button, chosen from the issue's action so the label matches what applying it does. */
  readonly actionButtonLabel = computed(() => {
    switch (this.issue()?.action) {
      case ComplianceIssueDTOActionEnum.Replace:
        return 'jobCreationForm.positionDetailsSection.jobDescription.popover.replaceButton';
      case ComplianceIssueDTOActionEnum.Add:
        return 'jobCreationForm.positionDetailsSection.jobDescription.popover.addButton';
      case ComplianceIssueDTOActionEnum.Remove:
        return 'jobCreationForm.positionDetailsSection.jobDescription.popover.removeButton';
      default:
        return 'jobCreationForm.positionDetailsSection.jobDescription.popover.applyButton';
    }
  });

  private readonly elementRef: ElementRef<HTMLElement> = inject(ElementRef);

  /** While an issue is shown, a click outside the popover or the Escape key asks the parent to hide it. */
  private readonly closeOnOutsideInteractionEffect = effect(onCleanup => {
    if (this.issue() === undefined) return;

    const closeOnOutsidePointer = (event: PointerEvent): void => {
      const target = event.target;
      if (!(target instanceof Node) || !this.elementRef.nativeElement.contains(target)) {
        this.closed.emit();
      }
    };
    const closeOnEscape = (event: KeyboardEvent): void => {
      if (event.key === 'Escape') {
        this.closed.emit();
      }
    };
    document.addEventListener('pointerdown', closeOnOutsidePointer);
    document.addEventListener('keydown', closeOnEscape);
    onCleanup(() => {
      document.removeEventListener('pointerdown', closeOnOutsidePointer);
      document.removeEventListener('keydown', closeOnEscape);
    });
  });

  /**
   * Forwards the accept action for the currently displayed issue.
   */
  onAccept(): void {
    const issue = this.issue();
    if (issue) this.accept.emit(issue);
  }

  /**
   * Forwards the dismiss action for the currently displayed issue.
   */
  onDismiss(): void {
    const issue = this.issue();
    if (issue) this.dismiss.emit(issue);
  }
}
