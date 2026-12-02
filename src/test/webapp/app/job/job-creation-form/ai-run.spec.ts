import { describe, expect, it } from 'vitest';

import { AiRun } from 'app/job/job-creation-form/ai-run';

describe('AiRun', () => {
  it('should become stale and abort its signal only once it is cancelled', () => {
    const run = new AiRun();
    expect(run.isStale()).toBe(false);
    expect(run.signal.aborted).toBe(false);

    run.cancel();

    expect(run.isStale()).toBe(true);
    expect(run.signal.aborted).toBe(true);
  });
});
