import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { of, throwError } from 'rxjs';

import { CommentSection } from 'app/shared/components/molecules/comment-section/comment-section';
import { InternalCommentResourceApi } from 'app/generated/api/internal-comment-resource-api';
import { InternalCommentDTO } from 'app/generated/model/internal-comment-dto';
import { RecommendationDecision } from 'app/generated/model/recommendation-decision';
import { createToastServiceMock, provideToastServiceMock, ToastServiceMock } from '../../../../../util/toast-service.mock';
import { createAccountServiceMock, provideAccountServiceMock } from '../../../../../util/account.service.mock';
import { provideTranslateMock } from '../../../../../util/translate.mock';
import { provideFontAwesomeTesting } from '../../../../../util/fontawesome.testing';

describe('CommentSection', () => {
  let fixture: ComponentFixture<CommentSection>;
  let component: CommentSection;

  let mockCommentApi: {
    listComments: ReturnType<typeof vi.fn>;
    createComment: ReturnType<typeof vi.fn>;
    updateComment: ReturnType<typeof vi.fn>;
    deleteComment: ReturnType<typeof vi.fn>;
  };
  let mockToast: ToastServiceMock;

  /**
   * Shows the given comments for an application.
   *
   * @param comments the comments the server returns
   */
  async function showComments(comments: InternalCommentDTO[]): Promise<void> {
    mockCommentApi.listComments.mockReturnValueOnce(of(comments));
    fixture.componentRef.setInput('applicationId', 'app-1');
    fixture.detectChanges();
    await fixture.whenStable();
  }

  beforeEach(async () => {
    mockCommentApi = {
      listComments: vi.fn(),
      createComment: vi.fn(),
      updateComment: vi.fn(),
      deleteComment: vi.fn(),
    };
    mockToast = createToastServiceMock();
    const mockAccount = createAccountServiceMock();
    mockAccount.user.set({ id: 'reviewer-1', name: 'Alice Reviewer', email: 'alice@test.com' });

    await TestBed.configureTestingModule({
      imports: [CommentSection],
      providers: [
        { provide: InternalCommentResourceApi, useValue: mockCommentApi },
        provideToastServiceMock(mockToast),
        provideAccountServiceMock(mockAccount),
        provideTranslateMock(),
        provideFontAwesomeTesting(),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(CommentSection);
    component = fixture.componentInstance;
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('should load the comments of the application', async () => {
    const data: InternalCommentDTO[] = [{ commentId: 'c1', message: 'hello' }];

    await showComments(data);

    expect(mockCommentApi.listComments).toHaveBeenCalledExactlyOnceWith('app-1');
    expect(component['comments']()).toEqual(data);
  });

  it('should not create a comment with a blank message', async () => {
    await showComments([]);

    await component.createComment('   ');

    expect(mockCommentApi.createComment).not.toHaveBeenCalled();
  });

  it('should append the created comment and clear the draft', async () => {
    await showComments([{ commentId: 'a', message: 'A' }]);
    component['createDraft'].set('  B  ');
    mockCommentApi.createComment.mockReturnValueOnce(of({ commentId: 'b', message: 'B' }));

    await component.createComment('  B  ');

    expect(mockCommentApi.createComment).toHaveBeenCalledExactlyOnceWith('app-1', { message: 'B' });
    expect(component['comments']()).toEqual([
      { commentId: 'a', message: 'A' },
      { commentId: 'b', message: 'B' },
    ]);
    expect(component['createDraft']()).toBe('');
  });

  it('should replace an updated comment in place', async () => {
    await showComments([
      { commentId: 'c1', message: 'first' },
      { commentId: 'c2', message: 'second' },
      { commentId: 'c3', message: 'third' },
    ]);
    mockCommentApi.updateComment.mockReturnValueOnce(of({ commentId: 'c2', message: 'UPDATED' }));

    await component.updateComment('c2', 'UPDATED');

    expect(component['comments']()).toEqual([
      { commentId: 'c1', message: 'first' },
      { commentId: 'c2', message: 'UPDATED' },
      { commentId: 'c3', message: 'third' },
    ]);
  });

  it('should remove a deleted comment', async () => {
    await showComments([
      { commentId: 'c1', message: 'one' },
      { commentId: 'c2', message: 'two' },
    ]);
    mockCommentApi.deleteComment.mockReturnValueOnce(of(undefined));

    await component.deleteComment('c1');

    expect(mockCommentApi.deleteComment).toHaveBeenCalledExactlyOnceWith('c1');
    expect(component['comments']()).toEqual([{ commentId: 'c2', message: 'two' }]);
  });

  it.each([
    ['loading', 'Failed to load comments', (cmp: CommentSection) => cmp.loadComments()],
    ['creating', 'Failed to create comment', (cmp: CommentSection) => cmp.createComment('msg')],
    ['updating', 'Failed to update comment', (cmp: CommentSection) => cmp.updateComment('c1', 'msg')],
    ['deleting', 'Failed to delete comment', (cmp: CommentSection) => cmp.deleteComment('c1')],
  ])('should show an error toast when %s a comment fails', async (_action, detail, act) => {
    await showComments([{ commentId: 'c1', message: 'one' }]);
    const failure = throwError(() => new Error('fail'));
    mockCommentApi.listComments.mockReturnValueOnce(failure);
    mockCommentApi.createComment.mockReturnValueOnce(failure);
    mockCommentApi.updateComment.mockReturnValueOnce(failure);
    mockCommentApi.deleteComment.mockReturnValueOnce(failure);

    await act(component);

    expect(mockToast.showError).toHaveBeenCalledExactlyOnceWith({ summary: 'Error', detail });
  });

  it('should key ratings by reviewer id so reviewers sharing a display name stay apart', () => {
    fixture.componentRef.setInput('applicationId', undefined);
    fixture.componentRef.setInput('ratings', {
      currentUserRating: RecommendationDecision.StrongPass,
      otherRatings: [
        { fromUserId: 'reviewer-2', from: 'Max Mustermann', rating: RecommendationDecision.StrongFail },
        { fromUserId: 'reviewer-3', from: 'Max Mustermann', rating: RecommendationDecision.StrongPass },
      ],
    });
    fixture.detectChanges();

    expect(Object.fromEntries(component['ratingByAuthorId']())).toEqual({
      'reviewer-1': RecommendationDecision.StrongPass,
      'reviewer-2': RecommendationDecision.StrongFail,
      'reviewer-3': RecommendationDecision.StrongPass,
    });
  });

  it('should skip ratings without a reviewer id or a value and an unrated current user', () => {
    fixture.componentRef.setInput('applicationId', undefined);
    fixture.componentRef.setInput('ratings', {
      otherRatings: [
        { from: 'Bob Reviewer', rating: RecommendationDecision.SoftPass },
        { fromUserId: 'reviewer-2' },
        { fromUserId: 'reviewer-3', from: 'Carol Reviewer', rating: RecommendationDecision.SoftPass },
      ],
    });
    fixture.detectChanges();

    expect(Object.fromEntries(component['ratingByAuthorId']())).toEqual({ 'reviewer-3': RecommendationDecision.SoftPass });
  });
});
