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

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import uk.org.webcompere.systemstubs.environment.EnvironmentVariables;
import uk.org.webcompere.systemstubs.jupiter.SystemStub;
import uk.org.webcompere.systemstubs.jupiter.SystemStubsExtension;

@ExtendWith(SystemStubsExtension.class)
class RedisEnvironmentVariablesTest {

    @SystemStub
    private EnvironmentVariables environmentVariables;

    @Test
    void testActive() {
        Assertions.assertTrue(RedisEnvironmentVariables.active());
    }

    @Test
    void testSessionActive() {
        Assertions.assertFalse(RedisEnvironmentVariables.redisSessionActive());
    }

    @Test
    void testSentinelActive() {
        Assertions.assertFalse(RedisEnvironmentVariables.sentinelActive());
    }

    @Test
    void testIoThreadPoolSize() {
        Assertions.assertEquals(8, RedisEnvironmentVariables.ioThreadPoolSize());
    }

    @Test
    void testRedisAddress() {
        Assertions.assertEquals("redis://localhost:6380", RedisEnvironmentVariables.redisAddress());
    }

    @Test
    void testRedisAddresses() {
        Assertions.assertEquals("", RedisEnvironmentVariables.redisAddresses());
    }

    @Test
    void testRedisPassword() {
        Assertions.assertEquals("", RedisEnvironmentVariables.redisPassword());
    }

    @Test
    void testRedisMasterName() {
        Assertions.assertEquals("mymaster", RedisEnvironmentVariables.redisMasterName());
    }

    @Test
    void testFrontEndCacheCheckDelay() {
        Assertions.assertEquals(30, RedisEnvironmentVariables.frontEndCacheCheckDelay());
    }

    @Test
    void testUseSentinelEvents() {
        Assertions.assertTrue(RedisEnvironmentVariables.useSentinelEvents());
    }

    @Test
    void testStartupWaitSecondsDefault() {
        Assertions.assertEquals(0, RedisEnvironmentVariables.startupWaitSeconds());
    }

    @Test
    void testStartupWaitSeconds() {
        environmentVariables.set("REDIS_STARTUP_WAIT_SEC", "120");
        Assertions.assertEquals(120, RedisEnvironmentVariables.startupWaitSeconds());
    }

    @Test
    void testStartupWaitSecondsNotNumeric() {
        environmentVariables.set("REDIS_STARTUP_WAIT_SEC", "two minutes");
        Assertions.assertEquals(0, RedisEnvironmentVariables.startupWaitSeconds());
    }

    @Test
    void testCommandTimeoutSecondsDefault() {
        Assertions.assertEquals(60, RedisEnvironmentVariables.commandTimeoutSeconds());
    }

    @Test
    void testCommandTimeoutSeconds() {
        environmentVariables.set("REDIS_COMMAND_TIMEOUT_SEC", "10");
        Assertions.assertEquals(10, RedisEnvironmentVariables.commandTimeoutSeconds());
    }

    @Test
    void testCommandTimeoutSecondsNotPositive() {
        environmentVariables.set("REDIS_COMMAND_TIMEOUT_SEC", "0");
        Assertions.assertEquals(60, RedisEnvironmentVariables.commandTimeoutSeconds());
    }

    @Test
    void testCommandTimeoutSecondsNotNumeric() {
        environmentVariables.set("REDIS_COMMAND_TIMEOUT_SEC", "");
        Assertions.assertEquals(60, RedisEnvironmentVariables.commandTimeoutSeconds());
    }
}
