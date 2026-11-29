import { describe, expect, it } from 'vitest';
import { nextOptionIndex } from 'app/shared/util/listbox.util';

describe('nextOptionIndex', () => {
  it.each<[string, number, number]>([
    ['ArrowDown', 0, 1],
    ['Home', 3, 0],
    ['End', 1, 4],
  ])('should move from %s at %s', (key, current, expected) => {
    expect(nextOptionIndex(key, current, 5)).toBe(expected);
  });

  it('should stop at either end rather than wrapping around', () => {
    expect(nextOptionIndex('ArrowDown', 4, 5)).toBe(4);
    expect(nextOptionIndex('ArrowUp', 0, 5)).toBe(0);
  });

  it('should not move for a key that is not a navigation key', () => {
    expect(nextOptionIndex('Enter', 1, 5)).toBeUndefined();
  });

  it('should not move when the list is empty', () => {
    expect(nextOptionIndex('ArrowDown', 0, 0)).toBeUndefined();
  });

  it('should recover when the remembered option no longer exists', () => {
    expect(nextOptionIndex('ArrowDown', 9, 3)).toBe(2);
    expect(nextOptionIndex('ArrowUp', -4, 3)).toBe(0);
  });
});
