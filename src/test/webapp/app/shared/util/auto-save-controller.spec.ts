import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { AUTO_SAVE_DELAY_MS, SavingStates } from 'app/shared/constants/saving-states';
import { AutoSaveController } from 'app/shared/util/auto-save-controller';

describe('AutoSaveController', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('should flip to SAVING immediately when notifyChanged is called but defer the save callback', () => {
    const save = vi.fn().mockResolvedValue(true);
    const controller = new AutoSaveController({ save });

    controller.notifyChanged();

    expect(controller.state()).toBe(SavingStates.SAVING);
    expect(save).not.toHaveBeenCalled();
  });

  it('should restart the timer when notifyChanged fires inside the debounce window', () => {
    const save = vi.fn().mockResolvedValue(true);
    const controller = new AutoSaveController({ save });

    controller.notifyChanged();
    vi.advanceTimersByTime(AUTO_SAVE_DELAY_MS - 100);

    controller.notifyChanged();
    vi.advanceTimersByTime(AUTO_SAVE_DELAY_MS - 100);

    expect(save).not.toHaveBeenCalled();

    vi.advanceTimersByTime(100);
    expect(save).toHaveBeenCalledOnce();
  });

  it('should flip to SAVED and clear the pending flag when the debounced save succeeds', async () => {
    const save = vi.fn().mockResolvedValue(true);
    const controller = new AutoSaveController({ save });
    expect(controller.hasPending()).toBe(false);

    controller.notifyChanged();
    expect(controller.hasPending()).toBe(true);
    await vi.advanceTimersByTimeAsync(AUTO_SAVE_DELAY_MS);

    expect(controller.state()).toBe(SavingStates.SAVED);
    expect(controller.hasPending()).toBe(false);
  });

  it.each([
    { scenario: 'resolves false', save: () => vi.fn().mockResolvedValue(false) },
    { scenario: 'throws', save: () => vi.fn().mockRejectedValue(new Error('boom')) },
  ])('should flip to FAILED when the save callback $scenario', async ({ save }) => {
    const controller = new AutoSaveController({ save: save() });

    controller.notifyChanged();
    await vi.advanceTimersByTimeAsync(AUTO_SAVE_DELAY_MS);

    expect(controller.state()).toBe(SavingStates.FAILED);
  });

  it('should save immediately and only once when flush is called', async () => {
    const save = vi.fn().mockResolvedValue(true);
    const controller = new AutoSaveController({ save });

    controller.notifyChanged();
    await controller.flush();

    expect(save).toHaveBeenCalledOnce();
    expect(controller.state()).toBe(SavingStates.SAVED);
    expect(controller.hasPending()).toBe(false);

    vi.advanceTimersByTime(AUTO_SAVE_DELAY_MS * 2);
    expect(save).toHaveBeenCalledOnce();
  });

  it('should cancel the pending timer without saving when dispose is called', () => {
    const save = vi.fn().mockResolvedValue(true);
    const controller = new AutoSaveController({ save });

    controller.notifyChanged();
    controller.dispose();
    vi.advanceTimersByTime(AUTO_SAVE_DELAY_MS);

    expect(save).not.toHaveBeenCalled();
  });
});
