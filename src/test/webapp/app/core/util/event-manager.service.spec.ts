import { TestBed } from '@angular/core/testing';

import { EventManager, EventWithContent } from 'app/core/util/event-manager.service';

describe('EventManager', () => {
  it('should notify subscribers only about the events they subscribed to', () => {
    TestBed.configureTestingModule({ providers: [EventManager] });
    const eventManager = TestBed.inject(EventManager);
    let receivedEvent: EventWithContent<unknown> | string | undefined;
    eventManager.subscribe(['modifier', 'modifier2'], (event: EventWithContent<unknown> | string) => (receivedEvent = event));

    eventManager.broadcast('unrelatedModifier');
    expect(receivedEvent).toBeUndefined();

    eventManager.broadcast({ name: 'modifier', content: 'modified something' });
    expect(receivedEvent).toEqual({ name: 'modifier', content: 'modified something' });

    eventManager.broadcast('modifier2');
    expect(receivedEvent).toBe('modifier2');
  });
});
