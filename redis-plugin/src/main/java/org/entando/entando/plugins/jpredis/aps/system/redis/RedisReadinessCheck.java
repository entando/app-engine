package org.entando.entando.plugins.jpredis.aps.system.redis;

import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.slf4j.Slf4j;
import org.entando.entando.aps.system.services.health.IReadinessCheck;
import org.entando.entando.plugins.jpredis.aps.system.redis.conditions.RedisActive;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RedisActive(true)
public class RedisReadinessCheck implements IReadinessCheck {

    static final Duration PING_TIMEOUT = Duration.ofSeconds(2);

    private final RedisClient redisClient;
    private final Object lock = new Object();
    private final AtomicReference<StatefulRedisConnection<String, String>> connection = new AtomicReference<>();
    private volatile boolean closed;

    @Autowired
    public RedisReadinessCheck(RedisClient redisClient) {
        this.redisClient = redisClient;
    }

    @Override
    public String getName() {
        return "redis";
    }

    @Override
    public boolean isReady() {
        try {
            String reply = this.getConnection().async().ping().get(PING_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            return "PONG".equals(reply);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            log.debug("Redis readiness check failed", e);
            return false;
        }
    }

    @PreDestroy
    public void close() {
        synchronized (this.lock) {
            this.closed = true;
            StatefulRedisConnection<String, String> current = this.connection.getAndSet(null);
            if (current != null) {
                current.close();
            }
        }
    }

    private StatefulRedisConnection<String, String> getConnection() {
        StatefulRedisConnection<String, String> current = this.connection.get();
        if (current != null) {
            return current;
        }
        synchronized (this.lock) {
            if (this.closed) {
                throw new IllegalStateException("Redis readiness check closed");
            }
            if (this.connection.get() == null) {
                this.connection.set(this.redisClient.connect());
            }
            return this.connection.get();
        }
    }
}
