/*
 * Copyright 2022-Present Entando Inc. (http://www.entando.com) All rights reserved.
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

import static org.entando.entando.plugins.jpredis.utils.RedisSentinelTestExtension.REDIS_SENTINEL_SERVICE;
import static org.entando.entando.plugins.jpredis.utils.RedisSentinelTestExtension.REDIS_SERVICE;
import static org.entando.entando.plugins.jpredis.utils.RedisSentinelTestExtension.REDIS_SLAVE_SERVICE;

import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.resource.DefaultClientResources;
import java.time.Duration;
import java.util.Collections;
import org.entando.entando.TestEntandoJndiUtils;
import org.entando.entando.plugins.jpredis.utils.RedisSentinelTestExtension;
import org.entando.entando.plugins.jpredis.utils.RedisSentinelTestExtension.ServicePort;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * @author E.Santoboni
 */
@ExtendWith(RedisSentinelTestExtension.class)
class RedisCacheConfigTest {

    @BeforeAll
    static void setUp() {
        TestEntandoJndiUtils.setupJndi();
    }

    @Test
    void testSingleNodeConfig(@ServicePort(REDIS_SERVICE) int redisPort) throws Exception {
        SingleNodeConfig config = new SingleNodeConfig();
        ReflectionTestUtils.setField(config, "redisAddress", "redis://localhost:" + redisPort);
        LettuceConnectionFactory factory = config.connectionFactory();
        Assertions.assertNotNull(factory);
        Assertions.assertEquals(Duration.ofSeconds(45), factory.getClientConfiguration().getCommandTimeout());
    }

    @Test
    void testSingleNodeRedisClient(@ServicePort(REDIS_SERVICE) int redisPort) throws Exception {
        SingleNodeConfig config = new SingleNodeConfig();
        ReflectionTestUtils.setField(config, "redisAddress", "redis://localhost:" + redisPort);
        DefaultClientResources resources = DefaultClientResources.builder().build();
        try {
            RedisClient client = config.getRedisClient(resources);
            Assertions.assertEquals("PONG", client.connect().sync().ping());
            client.shutdown();
        } finally {
            resources.shutdown();
        }
    }

    @Test
    void testSingleNodeRedisClientUnreachable() throws Exception {
        SingleNodeConfig config = new SingleNodeConfig();
        ReflectionTestUtils.setField(config, "redisAddress", "redis://localhost:1");
        DefaultClientResources resources = DefaultClientResources.builder().build();
        try {
            IllegalStateException e = Assertions.assertThrows(IllegalStateException.class,
                    () -> config.getRedisClient(resources));
            Assertions.assertEquals("Redis not reachable at 'localhost:1' after 0 s (REDIS_STARTUP_WAIT_SEC)",
                    e.getMessage());
        } finally {
            resources.shutdown();
        }
    }

    @Test
    void testSentinelConfigMasterSlavePorts(@ServicePort(REDIS_SERVICE) int redisPort,
            @ServicePort(REDIS_SLAVE_SERVICE) int redisSlavePort) throws Exception {
        SentinelConfig config = new SentinelConfig();
        ReflectionTestUtils.setField(config, "redisAddresses",
                "redis://localhost:" + redisPort + ",redis://localhost:" + redisSlavePort + ",redis://localhost:6382");
        LettuceConnectionFactory factory = config.connectionFactory();
        Assertions.assertNotNull(factory);
    }

    @Test
    void testSentinelConfigSentinelPort(@ServicePort(REDIS_SENTINEL_SERVICE) int redisSentinelPort) throws Exception {
        SentinelConfig config = new SentinelConfig();
        ReflectionTestUtils.setField(config, "redisAddresses",
                String.join(",", Collections.nCopies(3, "localhost:" + redisSentinelPort)));
        ReflectionTestUtils.setField(config, "redisMasterName", "mymaster");
        LettuceConnectionFactory factory = config.connectionFactory();
        Assertions.assertNotNull(factory);
        Assertions.assertEquals(Duration.ofSeconds(45), factory.getClientConfiguration().getCommandTimeout());
        RedisURI redisURI = config.redisURI();
        Assertions.assertEquals(Duration.ofSeconds(45), redisURI.getTimeout());
        RedisClient client = config.getRedisClient(DefaultClientResources.builder().build(), redisURI);
        Assertions.assertNotNull(client);
    }

    @Test
    void testSentinelConfigUnknownMaster(@ServicePort(REDIS_SENTINEL_SERVICE) int redisSentinelPort) throws Exception {
        SentinelConfig config = new SentinelConfig();
        ReflectionTestUtils.setField(config, "redisAddresses",
                String.join(",", Collections.nCopies(3, "localhost:" + redisSentinelPort)));
        ReflectionTestUtils.setField(config, "redisMasterName", "unknown");
        DefaultClientResources resources = DefaultClientResources.builder().build();
        try {
            RedisURI redisURI = config.redisURI();
            IllegalStateException e = Assertions.assertThrows(IllegalStateException.class,
                    () -> config.getRedisClient(resources, redisURI));
            Assertions.assertTrue(e.getMessage().startsWith("Redis not reachable at 'unknown via Sentinel "),
                    e.getMessage());
        } finally {
            resources.shutdown();
        }
    }
}
