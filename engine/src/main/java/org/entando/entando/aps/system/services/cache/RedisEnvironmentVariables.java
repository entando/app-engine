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
    private static final String REDIS_USE_SENTINEL_EVENTS = "REDIS_USE_SENTINEL_EVENTS";
    private static final String REDIS_IO_THREAD_POOL_SIZE = "REDIS_IO_THREAD_POOL_SIZE";
    private static final String REDIS_STARTUP_WAIT_SEC = "REDIS_STARTUP_WAIT_SEC";
    private static final String REDIS_COMMAND_TIMEOUT_SEC = "REDIS_COMMAND_TIMEOUT_SEC";
    private static final int DEFAULT_COMMAND_TIMEOUT_SEC = 60;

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

    public static int frontEndCacheCheckDelay() {
        try {
            return Integer.parseInt(System.getenv(REDIS_FEC_CHECK_DELAY_SEC));
        } catch (NumberFormatException ex) {
            return 30;
        }
    }

    public static int startupWaitSeconds() {
        return getInt(REDIS_STARTUP_WAIT_SEC, 0);
    }

    public static int commandTimeoutSeconds() {
        int timeout = getInt(REDIS_COMMAND_TIMEOUT_SEC, DEFAULT_COMMAND_TIMEOUT_SEC);
        return timeout > 0 ? timeout : DEFAULT_COMMAND_TIMEOUT_SEC;
    }

    private static int getInt(String name, int defaultValue) {
        try {
            return Integer.parseInt(System.getenv(name));
        } catch (NumberFormatException ex) {
            return defaultValue;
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
