package de.tum.cit.aet.core.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import de.tum.cit.aet.core.constants.RateLimit;
import de.tum.cit.aet.core.exception.TooManyRequestsException;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;

/**
 * Counts requests per limit and key (client address, user id or email address) in fixed time windows. The counters
 * live in memory, so they start again after a restart and are kept per server instance.
 */
@Component
public class RequestRateLimiter {

    private static final long MAX_TRACKED_KEYS = 100_000;

    private final Cache<CounterKey, AtomicInteger> counters = Caffeine.newBuilder()
        .maximumSize(MAX_TRACKED_KEYS)
        .expireAfter(Expiry.<CounterKey, AtomicInteger>creating((key, count) -> key.limit().getWindow()))
        .build();

    /**
     * Counts one request and refuses it once the limit of the current window is used up.
     *
     * @param limit the limit to apply
     * @param key   what the requests are counted by, for example a client address or a user id
     * @throws TooManyRequestsException if the limit is exceeded
     */
    public void acquire(RateLimit limit, Object key) {
        if (count(limit, key) > limit.getMaxRequests()) {
            throw limitExceeded();
        }
    }

    /**
     * Counts one event without refusing it, for limits that only count failures.
     *
     * @param limit the limit to count for
     * @param key   what the events are counted by
     * @return the number of events in the current window, including this one
     */
    public int count(RateLimit limit, Object key) {
        return counters.get(new CounterKey(limit, String.valueOf(key)), ignored -> new AtomicInteger()).incrementAndGet();
    }

    /**
     * Refuses the request when the limit is already used up, without counting it.
     *
     * @param limit the limit to check
     * @param key   what the events are counted by
     * @throws TooManyRequestsException if the limit is used up
     */
    public void assertNotExhausted(RateLimit limit, Object key) {
        AtomicInteger count = counters.getIfPresent(new CounterKey(limit, String.valueOf(key)));
        if (count != null && count.get() >= limit.getMaxRequests()) {
            throw limitExceeded();
        }
    }

    private static TooManyRequestsException limitExceeded() {
        return new TooManyRequestsException("Too many requests, please try again later");
    }

    private record CounterKey(RateLimit limit, String key) {}
}
