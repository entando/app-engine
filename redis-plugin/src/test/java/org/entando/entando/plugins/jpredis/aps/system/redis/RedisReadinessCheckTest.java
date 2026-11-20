package org.entando.entando.plugins.jpredis.aps.system.redis;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisConnectionException;
import io.lettuce.core.RedisFuture;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.async.RedisAsyncCommands;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RedisReadinessCheckTest {

    @Mock
    private RedisClient client;

    @Mock
    private StatefulRedisConnection<String, String> connection;

    @Mock
    private RedisAsyncCommands<String, String> commands;

    @Mock
    private RedisFuture<String> ping;

    private RedisReadinessCheck check;

    @BeforeEach
    void setUp() {
        check = new RedisReadinessCheck(client);
    }

    @Test
    void nameShouldBeRedis() {
        Assertions.assertEquals("redis", check.getName());
    }

    @Test
    void pongShouldBeReady() throws Exception {
        stubPing();
        when(ping.get(RedisReadinessCheck.PING_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).thenReturn("PONG");

        Assertions.assertTrue(check.isReady());
        Assertions.assertTrue(check.isReady());

        Mockito.verify(client, Mockito.times(1)).connect();
    }

    @Test
    void pingTimeoutShouldNotBeReady() throws Exception {
        stubPing();
        when(ping.get(anyLong(), eq(TimeUnit.MILLISECONDS))).thenThrow(new TimeoutException());

        Assertions.assertFalse(check.isReady());
    }

    @Test
    void failedConnectShouldBeRetriedOnNextCall() throws Exception {
        when(client.connect()).thenThrow(new RedisConnectionException("refused")).thenReturn(connection);
        when(connection.async()).thenReturn(commands);
        when(commands.ping()).thenReturn(ping);
        when(ping.get(anyLong(), eq(TimeUnit.MILLISECONDS))).thenReturn("PONG");

        Assertions.assertFalse(check.isReady());
        Assertions.assertTrue(check.isReady());

        Mockito.verify(client, Mockito.times(2)).connect();
    }

    @Test
    void closeShouldCloseTheConnectionAndStopChecks() throws Exception {
        stubPing();
        when(ping.get(anyLong(), eq(TimeUnit.MILLISECONDS))).thenReturn("PONG");
        Assertions.assertTrue(check.isReady());

        check.close();

        Mockito.verify(connection).close();
        Assertions.assertFalse(check.isReady());
        Mockito.verify(client, Mockito.times(1)).connect();
    }

    private void stubPing() {
        when(client.connect()).thenReturn(connection);
        when(connection.async()).thenReturn(commands);
        when(commands.ping()).thenReturn(ping);
    }
}
