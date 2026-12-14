/*
 * Copyright 2023-Present Entando Inc. (http://www.entando.com) All rights reserved.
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
package org.entando.entando.aps.system.services.cache;

import org.apache.commons.lang3.StringUtils;

public final class RedisEnvironmentVariables {

    private static final String REDIS_ACTIVE = "REDIS_ACTIVE";
    private static final String REDIS_SESSION_ACTIVE = "REDIS_SESSION_ACTIVE";
    private static final String REDIS_ADDRESS = "REDIS_ADDRESS";
    private static final String REDIS_ADDRESSES = "REDIS_ADDRESSES";
    private static final String REDIS_MASTER_NAME = "REDIS_MASTER_NAME";
    private static final String REDIS_PASSWORD = "REDIS_PASSWORD";
    private static final String REDIS_FEC_CHECK_DELAY_SEC = "REDIS_FEC_CHECK_DELAY_SEC";
    private static final String REDIS_FEC_TTL_SEC = "REDIS_FEC_TTL_SEC";
    private static final String REDIS_FEC_MAX_ENTRIES = "REDIS_FEC_MAX_ENTRIES";
    private static final String REDIS_USE_SENTINEL_EVENTS = "REDIS_USE_SENTINEL_EVENTS";
    private static final String REDIS_IO_THREAD_POOL_SIZE = "REDIS_IO_THREAD_POOL_SIZE";

    private RedisEnvironmentVariables() {
    }

    public static boolean active() {
        return Boolean.toString(true).equals(System.getenv(REDIS_ACTIVE));
    }

    public static boolean redisSessionActive() {
        return active() && Boolean.toString(true).equals(System.getenv(REDIS_SESSION_ACTIVE));
    }

    public static boolean sentinelActive() {
        return active() && !StringUtils.isBlank(redisAddresses());
    }

    public static String redisAddress() {
        return get(REDIS_ADDRESS, "redis://localhost:6379");
    }

    public static String redisAddresses() {
        return get(REDIS_ADDRESSES, "");
    }

    public static String redisPassword() {
        return get(REDIS_PASSWORD, "");
    }

    public static String redisMasterName() {
        return get(REDIS_MASTER_NAME, "mymaster");
    }

    public static boolean useSentinelEvents() {
        return Boolean.toString(true).equals(get(REDIS_USE_SENTINEL_EVENTS, "true"));
    }

    public static int ioThreadPoolSize() {
        try {
            return Integer.parseInt(System.getenv(REDIS_IO_THREAD_POOL_SIZE));
        } catch (NumberFormatException ex) {
            return 8;
        }
    }

    /**
     * @return the time to live, in seconds, of the entries of the local (client-side) cache; zero or less means no
     * expiry and no size limit (default 60)
     */
    public static long frontEndCacheTtlSeconds() {
        return getLong(REDIS_FEC_TTL_SEC, 60L);
    }

    /**
     * @return the maximum number of entries of the local (client-side) cache, applied only with a positive time to
     * live; zero or less means no limit (default 50000)
     */
    public static long frontEndCacheMaxEntries() {
        return getLong(REDIS_FEC_MAX_ENTRIES, 50_000L);
    }

    private static long getLong(String name, long defaultValue) {
        try {
            return Long.parseLong(System.getenv(name).trim());
        } catch (NumberFormatException | NullPointerException ex) {
            return defaultValue;
        }
    }

    public static int frontEndCacheCheckDelay() {
        try {
            return Integer.parseInt(System.getenv(REDIS_FEC_CHECK_DELAY_SEC));
        } catch (NumberFormatException ex) {
            return 30;
        }
    }

    private static String get(String name, String defaultValue) {
        String valueFromEnv = System.getenv(name);
        if (StringUtils.isBlank(valueFromEnv)) {
            return defaultValue;
        }
        return valueFromEnv;
    }
}
