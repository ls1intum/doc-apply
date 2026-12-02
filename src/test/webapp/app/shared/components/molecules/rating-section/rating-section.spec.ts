import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { of, throwError } from 'rxjs';

import { RatingSection } from 'app/shared/components/molecules/rating-section/rating-section';
import { RatingResourceApi } from 'app/generated/api/rating-resource-api';
import { RatingOverviewDTO } from 'app/generated/model/rating-overview-dto';
import { RatingDTO } from 'app/generated/model/rating-dto';
import { RecommendationDecision } from 'app/generated/model/recommendation-decision';
import { createToastServiceMock, provideToastServiceMock, ToastServiceMock } from '../../../../../util/toast-service.mock';
import { provideAccountServiceMock } from '../../../../../util/account.service.mock';
import { provideTranslateMock } from '../../../../../util/translate.mock';
import { provideFontAwesomeTesting } from '../../../../../util/fontawesome.testing';

describe('RatingSection', () => {
  let fixture: ComponentFixture<RatingSection>;
  let component: RatingSection;
  let emitted: RatingOverviewDTO[];

  let mockRatingApi: {
    getRatings: ReturnType<typeof vi.fn>;
    updateRating: ReturnType<typeof vi.fn>;
  };
  let mockToast: ToastServiceMock;
  const otherRating: RatingDTO = { fromUserId: 'reviewer-2', from: 'Bob Reviewer', rating: RecommendationDecision.SoftPass };

  /**
   * Loads the given overview for the application and waits until the component has synced it.
   *
   * @param applicationId the application whose ratings are loaded
   * @param overview the overview the server returns
   */
  async function loadOverview(applicationId: string, overview: RatingOverviewDTO): Promise<void> {
    mockRatingApi.getRatings.mockReturnValueOnce(of(overview));
    fixture.componentRef.setInput('applicationId', applicationId);
    fixture.detectChanges();
    await fixture.whenStable();
  }

  beforeEach(async () => {
    mockRatingApi = {
      getRatings: vi.fn(),
      updateRating: vi.fn(),
    };
    mockToast = createToastServiceMock();

    await TestBed.configureTestingModule({
      imports: [RatingSection],
      providers: [
        { provide: RatingResourceApi, useValue: mockRatingApi },
        provideToastServiceMock(mockToast),
        provideAccountServiceMock(),
        provideTranslateMock(),
        provideFontAwesomeTesting(),
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(RatingSection);
    component = fixture.componentInstance;
    emitted = [];
    component.ratingsLoaded.subscribe(value => emitted.push(value));
  });

  it('should load the ratings for the application and emit the overview for siblings', async () => {
    const response: RatingOverviewDTO = { currentUserRating: RecommendationDecision.StrongPass, otherRatings: [otherRating] };

    await loadOverview('app-1', response);

    expect(mockRatingApi.getRatings).toHaveBeenCalledExactlyOnceWith('app-1');
    expect(component.myRating()).toBe(RecommendationDecision.StrongPass);
    expect(component.otherRatings()).toEqual([otherRating]);
    expect(emitted).toEqual([response]);
    expect(mockRatingApi.updateRating).not.toHaveBeenCalled();
  });

  it('should show an error toast and emit nothing when loading fails', async () => {
    mockRatingApi.getRatings.mockReturnValueOnce(throwError(() => new Error('fail')));

    fixture.componentRef.setInput('applicationId', 'app-2');
    fixture.detectChanges();
    await fixture.whenStable();

    expect(mockToast.showError).toHaveBeenCalledExactlyOnceWith({ summary: 'Error', detail: 'Failed to load ratings' });
    expect(emitted).toEqual([]);
  });

  it('should save a changed rating, refresh the overview and emit it', async () => {
    await loadOverview('app-4', { currentUserRating: RecommendationDecision.StrongPass, otherRatings: [] });
    const refreshed: RatingOverviewDTO = { currentUserRating: RecommendationDecision.SoftFail, otherRatings: [otherRating] };
    mockRatingApi.updateRating.mockReturnValueOnce(of(undefined));
    mockRatingApi.getRatings.mockReturnValueOnce(of(refreshed));

    component.myRating.set(RecommendationDecision.SoftFail);
    fixture.detectChanges();
    await new Promise(resolve => setTimeout(resolve, 0));

    expect(mockRatingApi.updateRating).toHaveBeenCalledExactlyOnceWith('app-4', RecommendationDecision.SoftFail);
    expect(component.ratings()).toEqual(refreshed);
    expect(emitted.at(-1)).toEqual(refreshed);
  });

  it('should not save when the rating equals the one stored on the server', async () => {
    await loadOverview('app-7', { currentUserRating: RecommendationDecision.SoftPass, otherRatings: [] });

    component.myRating.set(RecommendationDecision.SoftPass);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(mockRatingApi.updateRating).not.toHaveBeenCalled();
  });

  it('should show an error toast and revert the rating when saving fails', async () => {
    await loadOverview('app-5', { currentUserRating: RecommendationDecision.SoftPass, otherRatings: [] });
    mockRatingApi.updateRating.mockReturnValueOnce(throwError(() => new Error('fail')));

    component.myRating.set(RecommendationDecision.StrongPass);
    fixture.detectChanges();
    await fixture.whenStable();

    expect(mockToast.showError).toHaveBeenCalledExactlyOnceWith({ summary: 'Error', detail: 'Failed to save rating' });
    expect(component.myRating()).toBe(RecommendationDecision.SoftPass);
  });
});
