package org.entando.entando.plugins.jpredis.aps.system.redis;

import static org.mockito.Mockito.when;

import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisCommandExecutionException;
import io.lettuce.core.RedisConnectionException;
import io.lettuce.core.RedisURI;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.sync.RedisCommands;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RedisStartupGateTest {

    private static final RedisURI REDIS_URI = RedisURI.create("redis://redis-host:6379");

    @Mock
    private RedisClient client;

    @Mock
    private StatefulRedisConnection<String, String> connection;

    @Mock
    private RedisCommands<String, String> commands;

    private final AtomicLong clock = new AtomicLong();
    private final List<Long> sleeps = new ArrayList<>();
    private RedisStartupGate gate;

    @BeforeEach
    void setUp() {
        gate = new RedisStartupGate(clock::get, millis -> {
            sleeps.add(millis);
            clock.addAndGet(millis);
        });
    }

    @Test
    void reachableRedisShouldPassAtFirstAttempt() {
        stubPing();

        Assertions.assertSame(client, gate.await(client, REDIS_URI, 0));

        Assertions.assertTrue(sleeps.isEmpty());
        Mockito.verify(commands).ping();
        Mockito.verify(connection).close();
        Mockito.verify(client, Mockito.never()).shutdown();
    }

    @Test
    void connectFailuresShouldBeRetriedWithBackoff() {
        when(client.connect())
                .thenThrow(new RedisConnectionException("refused"))
                .thenThrow(new RedisConnectionException("refused"))
                .thenThrow(new RedisConnectionException("refused"))
                .thenReturn(connection);
        when(connection.sync()).thenReturn(commands);

        Assertions.assertSame(client, gate.await(client, REDIS_URI, 60));

        Assertions.assertEquals(List.of(1000L, 2000L, 4000L), sleeps);
        Mockito.verify(client, Mockito.never()).shutdown();
    }

    @Test
    void pingFailuresShouldBeRetried() {
        when(client.connect()).thenReturn(connection);
        when(connection.sync()).thenReturn(commands);
        when(commands.ping()).thenThrow(new RedisCommandExecutionException("LOADING")).thenReturn("PONG");

        Assertions.assertSame(client, gate.await(client, REDIS_URI, 60));

        Assertions.assertEquals(List.of(1000L), sleeps);
        Mockito.verify(connection, Mockito.times(2)).close();
    }

    @Test
    void expiredWaitShouldFailAndShutDownTheClient() {
        RedisConnectionException cause = new RedisConnectionException("refused");
        when(client.connect()).thenThrow(cause);

        IllegalStateException e = Assertions.assertThrows(IllegalStateException.class,
                () -> gate.await(client, REDIS_URI, 30));

        Assertions.assertEquals(List.of(1000L, 2000L, 4000L, 8000L, 10000L, 5000L), sleeps);
        Assertions.assertEquals("Redis not reachable at 'redis-host:6379' after 30 s (REDIS_STARTUP_WAIT_SEC)",
                e.getMessage());
        Assertions.assertSame(cause, e.getCause());
        Mockito.verify(client).shutdown();
    }

    @Test
    void zeroWaitShouldMakeOneAttempt() {
        when(client.connect()).thenThrow(new RedisConnectionException("refused"));

        Assertions.assertThrows(IllegalStateException.class, () -> gate.await(client, REDIS_URI, 0));

        Assertions.assertTrue(sleeps.isEmpty());
        Mockito.verify(client, Mockito.times(1)).connect();
        Mockito.verify(client).shutdown();
    }

    @Test
    void interruptShouldFailAndKeepTheInterruptFlag() {
        when(client.connect()).thenThrow(new RedisConnectionException("refused"));
        RedisStartupGate interruptedGate = new RedisStartupGate(clock::get, millis -> {
            throw new InterruptedException();
        });

        try {
            Assertions.assertThrows(IllegalStateException.class, () -> interruptedGate.await(client, REDIS_URI, 60));
            Assertions.assertTrue(Thread.currentThread().isInterrupted());
            Mockito.verify(client).shutdown();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void describeShouldNameHostOrSentinels() {
        Assertions.assertEquals("redis-host:6379", RedisStartupGate.describe(REDIS_URI));
        RedisURI sentinelUri = RedisURI.builder()
                .withSentinel("sentinel-1", 26379)
                .withSentinel("sentinel-2", 26380)
                .withSentinelMasterId("mymaster")
                .withPassword("secret".toCharArray())
                .build();
        Assertions.assertEquals("mymaster via Sentinel sentinel-1:26379,sentinel-2:26380",
                RedisStartupGate.describe(sentinelUri));
    }

    private void stubPing() {
        when(client.connect()).thenReturn(connection);
        when(connection.sync()).thenReturn(commands);
        when(commands.ping()).thenReturn("PONG");
    }
}
