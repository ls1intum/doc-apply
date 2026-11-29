import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { of } from 'rxjs';
import { BreakpointObserver } from '@angular/cdk/layout';
import { provideTranslateMock } from 'util/translate.mock';
import { provideFontAwesomeTesting } from 'util/fontawesome.testing';

import { ApplicationCarouselComponent } from 'app/shared/components/organisms/application-carousel/application-carousel.component';
import { ApplicationEvaluationDetailDTO } from 'app/generated/model/application-evaluation-detail-dto';
import { ApplicationDetailDTO, ApplicationDetailDTOApplicationStateEnum } from 'app/generated/model/application-detail-dto';
import { ProfessorDTO } from 'app/generated/model/professor-dto';

describe('ApplicationCarouselComponent', () => {
  let fixture: ComponentFixture<ApplicationCarouselComponent>;
  let component: ApplicationCarouselComponent;

  const mockApplicationDetail = (id: string): ApplicationDetailDTO => ({
    applicationId: id,
    jobId: `job-${id}`,
    researchGroup: `Group ${id}`,
    supervisingProfessorName: `Prof. ${id}`,
    applicationState: ApplicationDetailDTOApplicationStateEnum.Sent,
  });

  const mockProfessor = (id: string): ProfessorDTO => ({
    firstName: `ProfFirst${id}`,
    lastName: `ProfLast${id}`,
    email: `prof${id}@example.com`,
    researchGroupName: `Group ${id}`,
  });

  const mockApplication = (id: string): ApplicationEvaluationDetailDTO => ({
    applicationDetailDTO: mockApplicationDetail(id),
    jobId: `job-${id}`,
    professor: mockProfessor(id),
    appliedAt: new Date().toISOString(),
  });

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ApplicationCarouselComponent],
      providers: [
        provideTranslateMock(),
        provideFontAwesomeTesting(),
        {
          provide: BreakpointObserver,
          useValue: {
            observe: vi.fn().mockReturnValue(of({ breakpoints: {} })),
          },
        },
      ],
    });

    fixture = TestBed.createComponent(ApplicationCarouselComponent);
    component = fixture.componentInstance;

    fixture.componentRef.setInput('carouselSize', 3);
    fixture.detectChanges();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('breakpoint effect', () => {
    beforeEach(() => {
      vi.restoreAllMocks();

      const fakeContainer = document.createElement('div');
      fakeContainer.classList.add('page-container');
      document.body.appendChild(fakeContainer);
    });

    afterEach(() => {
      document.body.innerHTML = '';
    });

    function setup(width: number) {
      vi.spyOn(window, 'innerWidth', 'get').mockReturnValue(width);

      const container = document.querySelector('.page-container') as HTMLElement;
      Object.defineProperty(container, 'clientWidth', { configurable: true, value: width });

      fixture = TestBed.createComponent(ApplicationCarouselComponent);
      component = fixture.componentInstance;

      fixture.componentRef.setInput('carouselSize', 3);
      fixture.detectChanges();

      component['updateVisibleCards']();
    }

    it.each<[number, number]>([
      [600, 1],
      [1000, 3],
      [2100, 6],
    ])('should set cardsVisible based on width: width=%i -> %i cards', (width, expected) => {
      setup(width);
      expect(component.cardsVisible()).toBe(expected);
    });
  });
  describe('visible applications', () => {
    it('should compute visible apps with no fillers when in bounds', () => {
      const a1 = mockApplication('a1');
      const a2 = mockApplication('a2');
      const a3 = mockApplication('a3');

      fixture.componentRef.setInput('applications', [a1, a2, a3]);
      fixture.componentRef.setInput('carouselIndex', 1);
      component.cardsVisible.set(3);
      fixture.detectChanges();

      const result = component.visibleApplications();
      expect(result.length).toBe(3);
      expect(result[0]).toBe(a1);
      expect(result[1]).toBe(a2);
      expect(result[2]).toBe(a3);
    });

    it('should fill undefined when index out of bounds', () => {
      const a1 = mockApplication('a1');

      fixture.componentRef.setInput('applications', [a1]);
      fixture.componentRef.setInput('carouselIndex', 0);
      component.cardsVisible.set(3);
      fixture.detectChanges();

      const result = component.visibleApplications();
      expect(result.length).toBe(3);
      expect(result[0]).toBeUndefined();
      expect(result[1]).toBe(a1);
      expect(result[2]).toBeUndefined();
    });
  });

  describe('keyboard handling', () => {
    it.each<['ArrowRight' | 'ArrowLeft', 'next' | 'prev']>([
      ['ArrowRight', 'next'],
      ['ArrowLeft', 'prev'],
    ])('should emit the %s navigation when %s is pressed', (key, event) => {
      const spy = vi.fn();
      component[event].subscribe(spy);

      component.handleGlobalKeyDown(new KeyboardEvent('keydown', { key }));

      expect(spy).toHaveBeenCalledOnce();
    });

    it.each<['textarea' | 'div', boolean]>([
      ['textarea', false],
      ['div', true],
    ])('should not navigate when focus is inside %s', (tag, contenteditable) => {
      const el = document.createElement(tag);
      if (contenteditable) {
        el.setAttribute('contenteditable', 'true');
      }
      document.body.appendChild(el);
      el.focus();

      const spyNext = vi.spyOn(component, 'loadNext');
      component.handleGlobalKeyDown(new KeyboardEvent('keydown', { key: 'ArrowRight' }));

      expect(spyNext).not.toHaveBeenCalled();

      document.body.removeChild(el);
    });

    it.each([['ctrlKey', { ctrlKey: true }]])('should not navigate when %s modifier is pressed', (_desc, modifiers) => {
      const spyNext = vi.spyOn(component, 'loadNext');
      component.handleGlobalKeyDown(new KeyboardEvent('keydown', Object.assign({ key: 'ArrowRight' }, modifiers)));

      expect(spyNext).not.toHaveBeenCalled();
    });
  });
});
