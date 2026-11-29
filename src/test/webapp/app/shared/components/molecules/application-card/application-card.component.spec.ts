import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';
import { ApplicationCardComponent } from 'app/shared/components/molecules/application-card/application-card.component';
import { ApplicationEvaluationDetailDTO } from 'app/generated/model/application-evaluation-detail-dto';
import { ApplicationDetailDTO } from 'app/generated/model/application-detail-dto';
import { RecommendationDecision } from 'app/generated/model/recommendation-decision';
import { provideTranslateMock } from '../../../../../util/translate.mock';
import { provideFontAwesomeTesting } from '../../../../../util/fontawesome.testing';
import { provideThemeServiceMock } from '../../../../../util/theme.service.mock';

describe('ApplicationCardComponent', () => {
  let fixture: ComponentFixture<ApplicationCardComponent>;
  let component: ApplicationCardComponent;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ApplicationCardComponent],
      providers: [provideTranslateMock(), provideFontAwesomeTesting(), provideThemeServiceMock()],
    }).compileComponents();

    fixture = TestBed.createComponent(ApplicationCardComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it.each<[number | undefined, RecommendationDecision | undefined]>([
    [undefined, undefined],
    [-1.5, RecommendationDecision.StrongFail],
    [-1.4, RecommendationDecision.SoftFail],
    [-0.5, RecommendationDecision.SoftFail],
    [-0.4, RecommendationDecision.Neutral],
    [0.4, RecommendationDecision.Neutral],
    [0.5, RecommendationDecision.SoftPass],
    [1.4, RecommendationDecision.SoftPass],
    [1.5, RecommendationDecision.StrongPass],
  ])('should show the decision closest to the average %s', (averageRating, expected) => {
    const detail: ApplicationDetailDTO = { applicationId: '123' } as ApplicationDetailDTO;
    const app: ApplicationEvaluationDetailDTO = { applicationDetailDTO: detail, averageRating };

    fixture.componentRef.setInput('application', app);
    fixture.detectChanges();

    expect(component.averageDecision()).toBe(expected);
  });

  it.each<[number, number | undefined]>([
    [0, undefined],
    [2, 2],
  ])('should show a rating count of %s as %s', (ratingCount, expected) => {
    const detail: ApplicationDetailDTO = { applicationId: '123' } as ApplicationDetailDTO;
    const app: ApplicationEvaluationDetailDTO = { applicationDetailDTO: detail, ratingCount };

    fixture.componentRef.setInput('application', app);
    fixture.detectChanges();

    expect(component.ratingCount()).toBe(expected);
  });
});
