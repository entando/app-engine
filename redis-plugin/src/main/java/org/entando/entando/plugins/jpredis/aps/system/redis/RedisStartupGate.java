/*
 * Copyright 2026-Present Entando Inc. (http://www.entando.com) All rights reserved.
 *
 * This library is free software; you can redistribute it and/or modify it under
 * the terms of the GNU Lesser General Public License as published by the Free
 * Software Foundation; either version 2.1 of the License, or (at your option)
 * any later version.
 *
 * This library is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU Lesser General Public License for more
 * details.
 */
package org.entando.entando.plugins.jpredis.aps.system.redis;

import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisException;
import io.lettuce.core.RedisURI;
import io.lettuce.core.api.StatefulRedisConnection;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Blocks until Redis answers PING or the startup wait expires.
 */
final class RedisStartupGate {

    private static final Logger logger = LoggerFactory.getLogger(RedisStartupGate.class);

    private static final long INITIAL_RETRY_DELAY_MILLIS = 1000;
    private static final long MAX_RETRY_DELAY_MILLIS = 10000;

    @FunctionalInterface
    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    private final LongSupplier clockMillis;
    private final Sleeper sleeper;

    RedisStartupGate() {
        this(() -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()), Thread::sleep);
    }

    RedisStartupGate(LongSupplier clockMillis, Sleeper sleeper) {
        this.clockMillis = clockMillis;
        this.sleeper = sleeper;
    }

    /**
     * Returns the client once Redis answers PING; otherwise shuts the client down and throws
     * {@link IllegalStateException}.
     */
    RedisClient await(RedisClient client, RedisURI redisURI, int maxWaitSeconds) {
        try {
            this.awaitPing(client, describe(redisURI), Math.max(0, maxWaitSeconds));
            return client;
        } catch (RuntimeException e) {
            client.shutdown();
            throw e;
        }
    }

    private void awaitPing(RedisClient client, String target, int maxWaitSeconds) {
        long maxWaitMillis = TimeUnit.SECONDS.toMillis(maxWaitSeconds);
        long start = this.clockMillis.getAsLong();
        long delay = INITIAL_RETRY_DELAY_MILLIS;
        while (true) {
            try (StatefulRedisConnection<String, String> connection = client.connect()) {
                connection.sync().ping();
                return;
            } catch (RedisException e) {
                long elapsed = this.clockMillis.getAsLong() - start;
                long remaining = maxWaitMillis - elapsed;
                if (remaining <= 0) {
                    String message = String.format("Redis not reachable at '%s' after %d s (REDIS_STARTUP_WAIT_SEC)",
                            target, maxWaitSeconds);
                    logger.error(message);
                    throw new IllegalStateException(message, e);
                }
                long wait = Math.min(delay, remaining);
                logger.warn("Redis not reachable at '{}': {}, retrying in {} ms ({}/{} s)", target, e.getMessage(),
                        wait, TimeUnit.MILLISECONDS.toSeconds(elapsed), maxWaitSeconds);
                this.sleep(wait, target);
                delay = Math.min(delay * 2, MAX_RETRY_DELAY_MILLIS);
            }
        }
    }

    private void sleep(long millis, String target) {
        try {
            this.sleeper.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(String.format("Interrupted while waiting for Redis at '%s'", target), e);
        }
    }

    static String describe(RedisURI redisURI) {
        if (redisURI.getSentinels().isEmpty()) {
            return redisURI.getHost() + ":" + redisURI.getPort();
        }
        return redisURI.getSentinelMasterId() + " via Sentinel " + redisURI.getSentinels().stream()
                .map(sentinel -> sentinel.getHost() + ":" + sentinel.getPort())
                .collect(Collectors.joining(","));
    }
}
