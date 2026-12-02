import { Component, ViewEncapsulation, computed, effect, input, model, output, untracked } from '@angular/core';
import { FormControl } from '@angular/forms';
import { TimeAgoPipe } from 'app/shared/pipes';
import { RecommendationDecision } from 'app/generated/model/recommendation-decision';
import { TextAreaComponent } from 'app/shared/components/atoms/text-area/text-area.component';
import { formSignal } from 'app/shared/util/form-signal.util';

import { ButtonComponent } from '../../atoms/button/button.component';
import { ConfirmDialog } from '../../atoms/confirm-dialog/confirm-dialog';
import { RatingComponent } from '../../atoms/rating/rating.component';

@Component({
  selector: 'jhi-comment',
  imports: [ButtonComponent, TextAreaComponent, TimeAgoPipe, ConfirmDialog, RatingComponent],
  templateUrl: './comment.html',
  encapsulation: ViewEncapsulation.None,
})
export class Comment {
  commentId = input<string | undefined>(undefined);
  editingId = input<string | undefined>(undefined);

  text = model<string>('');
  author = input<string>('');
  createdAt = input<string>('');
  canEdit = input<boolean>(false);
  isCreate = input<boolean>(false);
  rating = input<RecommendationDecision | undefined>(undefined);

  saved = output<string>();
  deleted = output();
  enterEdit = output();
  exitEdit = output();

  protected readonly draftControl = new FormControl('', { nonNullable: true });
  protected readonly draft = formSignal(this.draftControl, control => control.value);

  protected canSave = computed<boolean>(() => {
    if (this.isCreate()) return this.draft().length > 0;
    if (!this.isEdit()) return false;
    return this.draft() !== this.text() && this.draft().length > 0;
  });

  protected saveDisabledReason = computed<string>(() =>
    this.draft().length === 0 ? 'entity.comment.disabledReason.empty' : 'entity.comment.disabledReason.unchanged',
  );

  protected isEdit = computed<boolean>(() => {
    return !this.isCreate() && this.commentId() !== undefined && this.editingId() === this.commentId();
  });

  protected _updateDraftEffect = effect(() => {
    const incoming = this.text();
    const editing = this.isEdit();
    const creating = this.isCreate();

    if ((creating || !editing) && this.draftControl.value !== incoming) {
      this.draftControl.setValue(incoming);
    }
  });

  private readonly syncCreateDraftEffect = effect(() => {
    const value = this.draft();
    if (untracked(() => this.isCreate())) {
      this.text.set(value);
    }
  });

  startEdit(): void {
    this.draftControl.setValue(this.text());
    this.enterEdit.emit();
  }

  onCancel(): void {
    this.exitEdit.emit();
  }

  onSave(): void {
    this.saved.emit(this.draftControl.value);
    this.exitEdit.emit();
  }
}
