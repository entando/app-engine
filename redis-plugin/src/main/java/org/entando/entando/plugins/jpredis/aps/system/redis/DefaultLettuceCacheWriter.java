/*
 * Copyright 2020-Present Entando Inc. (http://www.entando.com) All rights reserved.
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

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;

import org.entando.entando.aps.system.services.cache.IFCacheWithPipeline;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.redis.cache.CacheStatistics;
import org.springframework.data.redis.cache.CacheStatisticsCollector;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisStringCommands.SetOption;
import org.springframework.data.redis.connection.ReturnType;
import org.springframework.data.redis.core.types.Expiration;
import org.springframework.lang.Nullable;
import org.springframework.util.Assert;

/**
 * {@link RedisCacheWriter} Copy (for custom redis connector) of implementation capable of reading/writing binary data 
 * from/to Redis in {@literal standalone} and {@literal cluster} environments. 
 * This copy is necessary to create a custom redis manager {@link LettuceCacheManager} that allows to create 
 * a custom Cache (LettuceCache) with Client-side caching support (provided by CacheFrontend instance).
 * Works upon a given {@link RedisConnectionFactory} to obtain the actual {@link RedisConnection}. <br />
 * {@link RedisCacheWriter} can be used in
 * {@link RedisCacheWriter#lockingRedisCacheWriter(RedisConnectionFactory) locking} or
 * {@link RedisCacheWriter#nonLockingRedisCacheWriter(RedisConnectionFactory) non-locking} mode. While
 * {@literal non-locking} aims for maximum performance it may result in overlapping, non atomic, command execution for
 * operations spanning multiple Redis interactions like {@code putIfAbsent}. The {@literal locking} counterpart prevents
 * command overlap by setting an explicit lock key and checking against presence of this key which leads to additional
 * requests and potential command wait times.
 *
 * @author Christoph Strobl
 * @author Mark Paluch
 * @author André Prata
 * @since 2.0
 */
class DefaultLettuceCacheWriter implements RedisCacheWriter, IFCacheWithPipeline {

    private static final Logger logger = LoggerFactory.getLogger(DefaultLettuceCacheWriter.class);

    private static final String VALUE_NOT_NULL = "Value must not be null!";

    /** Number of keys removed with a single UNLINK when a group is flushed. */
    static final int FLUSH_BATCH_SIZE = 500;

    /** Time to live of the set a group is renamed to while it is flushed. */
    static final Duration FLUSH_TEMP_SET_TTL = Duration.ofHours(1);

    // KEYS[1] = key; ARGV[1] = expected value, ARGV[2] = '1' when the key is expected to be absent,
    // ARGV[3] = new value, ARGV[4] = TTL in ms, '0' for none
    static final byte[] COMPARE_AND_SET_SCRIPT = String.join("\n",
            "local cur = redis.call('GET', KEYS[1])",
            "if ARGV[2] == '1' then",
            "  if cur then return 0 end",
            "elseif cur ~= ARGV[1] then",
            "  return 0",
            "end",
            "if ARGV[4] == '0' then",
            "  redis.call('SET', KEYS[1], ARGV[3])",
            "else",
            "  redis.call('SET', KEYS[1], ARGV[3], 'PX', ARGV[4])",
            "end",
            "return 1").getBytes(StandardCharsets.UTF_8);

	private final RedisConnectionFactory connectionFactory;
	private final Duration sleepTime;
    private RedisConnection pipelineConnection;
    //private final RedisCacheWriter delegate;

	/**
	 * @param connectionFactory must not be {@literal null}.
	 */
	DefaultLettuceCacheWriter(RedisConnectionFactory connectionFactory) {
		this(connectionFactory, Duration.ZERO);
	}

	/**
	 * @param connectionFactory must not be {@literal null}.
	 * @param sleepTime sleep time between lock request attempts. Must not be {@literal null}. Use {@link Duration#ZERO}
	 *          to disable locking.
	 */
	DefaultLettuceCacheWriter(RedisConnectionFactory connectionFactory, Duration sleepTime) {
		Assert.notNull(connectionFactory, "ConnectionFactory must not be null!");
		Assert.notNull(sleepTime, "SleepTime must not be null!");
		this.connectionFactory = connectionFactory;
		this.sleepTime = sleepTime;
        //this.delegate = RedisCacheWriter.lockingRedisCacheWriter(connectionFactory);
	}

	/*
	 * (non-Javadoc)
	 * @see org.springframework.data.redis.cache.RedisCacheWriter#put(java.lang.String, byte[], byte[], java.time.Duration)
	 */
	@Override
	public void put(String name, byte[] key, byte[] value, @Nullable Duration ttl) {
		Assert.notNull(name, "Name must not be null!");
		Assert.notNull(key, "Key must not be null!");
		Assert.notNull(value, VALUE_NOT_NULL);
		execute(name, connection -> {
			if (shouldExpireWithin(ttl)) {
				connection.set(key, value, Expiration.from(ttl.toMillis(), TimeUnit.MILLISECONDS), SetOption.upsert());
			} else {
				connection.set(key, value);
			}
			return "OK";
		});
	}

	/*
	 * (non-Javadoc)
	 * @see org.springframework.data.redis.cache.RedisCacheWriter#get(java.lang.String, byte[])
	 */
	@Override
	public byte[] get(String name, byte[] key) {
		Assert.notNull(name, "Name must not be null!");
		Assert.notNull(key, "Key must not be null!");
		return execute(name, connection -> connection.get(key));
	}

	/*
	 * (non-Javadoc)
	 * @see org.springframework.data.redis.cache.RedisCacheWriter#putIfAbsent(java.lang.String, byte[], byte[], java.time.Duration)
	 */
	@Override
	public byte[] putIfAbsent(String name, byte[] key, byte[] value, @Nullable Duration ttl) {
		Assert.notNull(name, "Name must not be null!");
		Assert.notNull(key, "Key must not be null!");
		Assert.notNull(value, VALUE_NOT_NULL);
		return execute(name, connection -> {
			if (isLockingCacheWriter()) {
				doLock(name, connection);
			}
			try {
				if (connection.setNX(key, value)) {
					if (shouldExpireWithin(ttl)) {
						connection.pExpire(key, ttl.toMillis());
					}
					return null;
				}
				return connection.get(key);
			} finally {
				if (isLockingCacheWriter()) {
					doUnlock(name, connection);
				}
			}
		});
	}

	/*
	 * (non-Javadoc)
	 * @see org.springframework.data.redis.cache.RedisCacheWriter#remove(java.lang.String, byte[])
	 */
	@Override
	public void remove(String name, byte[] key) {
		Assert.notNull(name, "Name must not be null!");
		Assert.notNull(key, "Key must not be null!");
		execute(name, connection -> connection.del(key));
	}

	/*
	 * (non-Javadoc)
	 * @see org.springframework.data.redis.cache.RedisCacheWriter#clean(java.lang.String, byte[])
	 */
	@Override
	public void clean(String name, byte[] pattern) {
		Assert.notNull(name, "Name must not be null!");
		Assert.notNull(pattern, "Pattern must not be null!");
		execute(name, connection -> {
			boolean wasLocked = false;
			try {
				if (isLockingCacheWriter()) {
					doLock(name, connection);
					wasLocked = true;
				}
				byte[][] keys = Optional.ofNullable(connection.keys(pattern)).orElse(Collections.emptySet())
						.toArray(new byte[0][]);
				if (keys.length > 0) {
					connection.del(keys);
				}
			} finally {
				if (wasLocked && isLockingCacheWriter()) {
					doUnlock(name, connection);
				}
			}
			return "OK";
		});
	}

	/**
	 * Explicitly set a write lock on a cache.
	 *
	 * @param name the name of the cache to lock.
	 */
	void lock(String name) {
		execute(name, connection -> doLock(name, connection));
	}

	/**
	 * Explicitly remove a write lock from a cache.
	 *
	 * @param name the name of the cache to unlock.
	 */
	void unlock(String name) {
		executeLockFree(connection -> doUnlock(name, connection));
	}

	private Boolean doLock(String name, RedisConnection connection) {
		return connection.setNX(createCacheLockKey(name), new byte[0]);
	}

	private Long doUnlock(String name, RedisConnection connection) {
		return connection.del(createCacheLockKey(name));
	}

	boolean doCheckLock(String name, RedisConnection connection) {
		return connection.exists(createCacheLockKey(name));
	}

	/**
	 * @return {@literal true} if {@link RedisCacheWriter} uses locks.
	 */
	private boolean isLockingCacheWriter() {
		return !sleepTime.isZero() && !sleepTime.isNegative();
	}

	private <T> T execute(String name, Function<RedisConnection, T> callback) {
		RedisConnection connection = determineConnection();
		try {
			checkAndPotentiallyWaitUntilUnlocked(name, connection);
			return callback.apply(connection);
		} finally {
            if (!connection.isPipelined()) {
                connection.close();
            }
		}
	}

	private void executeLockFree(Consumer<RedisConnection> callback) {
		RedisConnection connection = determineConnection();
		try {
			callback.accept(connection);
		} finally {
            if (!connection.isPipelined()) {
                connection.close();
            }
		}
	}

	private void checkAndPotentiallyWaitUntilUnlocked(String name, RedisConnection connection) {
		if (!isLockingCacheWriter()) {
			return;
		}
		try {
			while (doCheckLock(name, connection)) {
				Thread.sleep(sleepTime.toMillis());
			}
		} catch (InterruptedException ex) {
			// Re-interrupt current thread, to allow other participants to react.
			Thread.currentThread().interrupt();
			throw new PessimisticLockingFailureException(String.format("Interrupted while waiting to unlock cache %s", name), ex);
		}
	}

	private static boolean shouldExpireWithin(@Nullable Duration ttl) {
		return ttl != null && !ttl.isZero() && !ttl.isNegative();
	}

	private static byte[] createCacheLockKey(String name) {
		return (name + "~lock").getBytes(StandardCharsets.UTF_8);
	}

    @Override
    public void openPipeline() {
        this.pipelineConnection = determineConnection();
        this.pipelineConnection.openPipeline();
    }

    @Override
    public void closePipeline() {
        RedisConnection closingPipelineConnection = this.pipelineConnection;
        this.pipelineConnection = null;
        closingPipelineConnection.closePipeline();
        closingPipelineConnection.close();
    }

    private RedisConnection determineConnection() {
        return (pipelineConnection != null) ? pipelineConnection : connectionFactory.getConnection();
    }

    /**
     * Reads the key from Redis on a connection of its own, never the pipeline connection.
     */
    byte[] getDirect(String name, byte[] key) {
        Assert.notNull(name, "Name must not be null!");
        Assert.notNull(key, "Key must not be null!");
        try (RedisConnection connection = connectionFactory.getConnection()) {
            checkAndPotentiallyWaitUntilUnlocked(name, connection);
            return connection.get(key);
        }
    }

    /**
     * Sets the key to {@code value} only if it still holds exactly {@code expected}, or is still absent when
     * {@code expected} is null. Runs on a connection of its own, never the pipeline connection.
     *
     * @return true if the value was written
     */
    boolean compareAndSet(String name, byte[] key, @Nullable byte[] expected, byte[] value, @Nullable Duration ttl) {
        Assert.notNull(name, "Name must not be null!");
        Assert.notNull(key, "Key must not be null!");
        Assert.notNull(value, VALUE_NOT_NULL);
        byte[] expectedArg = (expected == null) ? new byte[0] : expected;
        byte[] expectAbsentArg = ((expected == null) ? "1" : "0").getBytes(StandardCharsets.UTF_8);
        byte[] ttlArg = String.valueOf(shouldExpireWithin(ttl) ? ttl.toMillis() : 0).getBytes(StandardCharsets.UTF_8);
        try (RedisConnection connection = connectionFactory.getConnection()) {
            checkAndPotentiallyWaitUntilUnlocked(name, connection);
            Long applied = connection.eval(COMPARE_AND_SET_SCRIPT, ReturnType.INTEGER, 1,
                    key, expectedArg, expectAbsentArg, value, ttlArg);
            return applied != null && applied == 1L;
        }
    }

    /**
     * Adds the member to each set (one SADD and, with a time to live, one PEXPIRE per set), following the pipeline of
     * this writer when one is open.
     */
    void addToSets(String name, byte[][] setKeys, byte[] member, @Nullable Duration ttl) {
        Assert.notNull(name, "Name must not be null!");
        Assert.notNull(setKeys, "SetKeys must not be null!");
        Assert.notNull(member, "Member must not be null!");
        if (setKeys.length == 0) {
            return;
        }
        execute(name, connection -> {
            for (byte[] setKey : setKeys) {
                connection.sAdd(setKey, member);
                if (shouldExpireWithin(ttl)) {
                    connection.pExpire(setKey, ttl.toMillis());
                }
            }
            return "OK";
        });
    }

    /**
     * Removes every key listed in a set, and the set. The set is renamed first (one atomic command): a member added
     * meanwhile goes to a new set and is kept for the next flush. Runs on a connection of its own, never the pipeline.
     *
     * @param toCacheKey converts a member of the set into the key of the entry to remove
     * @return the number of members found in the set
     */
    long flushSet(String name, byte[] setKey, Function<byte[], byte[]> toCacheKey) {
        Assert.notNull(name, "Name must not be null!");
        Assert.notNull(setKey, "SetKey must not be null!");
        Assert.notNull(toCacheKey, "ToCacheKey must not be null!");
        byte[] tempKey = createFlushTempKey(setKey);
        try (RedisConnection connection = connectionFactory.getConnection()) {
            try {
                connection.rename(setKey, tempKey);
            } catch (RuntimeException ex) {
                if (isNoSuchKey(ex)) {
                    return 0L;
                }
                throw ex;
            }
            try {
                connection.pExpire(tempKey, FLUSH_TEMP_SET_TTL.toMillis());
                Set<byte[]> members = Optional.ofNullable(connection.sMembers(tempKey)).orElse(Collections.emptySet());
                byte[][] batch = new byte[Math.min(FLUSH_BATCH_SIZE, Math.max(members.size(), 1))][];
                int filled = 0;
                for (byte[] member : members) {
                    batch[filled++] = toCacheKey.apply(member);
                    if (filled == batch.length) {
                        connection.unlink(batch);
                        filled = 0;
                    }
                }
                if (filled > 0) {
                    byte[][] last = new byte[filled][];
                    System.arraycopy(batch, 0, last, 0, filled);
                    connection.unlink(last);
                }
                connection.del(tempKey);
                return members.size();
            } catch (RuntimeException ex) {
                restoreFlushedSet(connection, setKey, tempKey);
                throw ex;
            }
        }
    }

    private static void restoreFlushedSet(RedisConnection connection, byte[] setKey, byte[] tempKey) {
        try {
            connection.sUnionStore(setKey, setKey, tempKey);
            connection.del(tempKey);
        } catch (RuntimeException restoreEx) {
            logger.warn("Could not give back to its group the keys of an interrupted flush: they stay in the temporary "
                    + "set {} until it expires", new String(tempKey, StandardCharsets.UTF_8), restoreEx);
        }
    }

    private static boolean isNoSuchKey(Throwable throwable) {
        for (Throwable current = throwable; current != null; current = current.getCause()) {
            String message = current.getMessage();
            if (message != null && message.toLowerCase().contains("no such key")) {
                return true;
            }
            if (current.getCause() == current) {
                break;
            }
        }
        return false;
    }

    private static byte[] createFlushTempKey(byte[] setKey) {
        byte[] suffixBytes = ("~flushing~" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
        byte[] tempKey = new byte[setKey.length + suffixBytes.length];
        System.arraycopy(setKey, 0, tempKey, 0, setKey.length);
        System.arraycopy(suffixBytes, 0, tempKey, setKey.length, suffixBytes.length);
        return tempKey;
    }

    // ESB-678: Added withStatisticsCollector method for Spring Data Redis compatibility
    // Spring Data Redis 2.5.12+ requires RedisCacheWriter implementations to support
    // cache statistics collection. This method returns 'this' to maintain the current
    // instance while indicating statistics collection capability is available.
    // References:
    // - https://docs.spring.io/spring-data/redis/docs/current/api/org/springframework/data/redis/cache/RedisCacheWriter.html
    // - Spring Data Redis 2.5.12 API documentation
    @Override
    public RedisCacheWriter withStatisticsCollector(CacheStatisticsCollector cacheStatisticsCollector) {
        return this;
    }

    // ESB-678: Added clearStatistics method for Spring Data Redis cache statistics support
    // This method provides a no-op implementation for clearing cache statistics as required
    // by the RedisCacheWriter interface in Spring Data Redis 2.5.12+. Custom implementations
    // can override this to provide actual statistics clearing functionality if needed.
    // References:
    // - org.springframework.data.redis.cache.RedisCacheWriter interface
    // - Spring Data Redis cache statistics documentation
    @Override
    public void clearStatistics(String name) {
        // No-op implementation for statistics clearing
    }

    // ESB-678: Added getCacheStatistics method for Spring Data Redis statistics interface
    // Required by CacheStatisticsProvider interface in Spring Data Redis 2.5.12+.
    // Returns null to indicate no statistics are currently collected by this implementation.
    // Can be enhanced to return actual CacheStatistics if monitoring is needed.
    // References:
    // - org.springframework.data.redis.cache.CacheStatisticsProvider interface
    // - https://docs.spring.io/spring-data/redis/docs/current/api/org/springframework/data/redis/cache/CacheStatistics.html
    @Override
    public CacheStatistics getCacheStatistics(String cacheName) {
        return null;
    }


    // --- Asynchronous methods: Implementing store and retrieve ---

    // ESB-771: Added retrieve method for Spring Data Redis AsyncCacheWriter interface
    // Required by AsyncCacheWriter interface in Spring Data Redis 3.2+.
    // Returns null to indicate reactive pattern is not supported by this implementation.
    // References:
    // - org.springframework.data.redis.cache.DefaultRedisCacheWriter.AsyncCacheWriter interface
    // - https://docs.spring.io/spring-data/redis/docs/current/api/org/springframework/data/redis/cache/RedisCacheWriter.html#store(java.lang.String,byte%5B%5D,byte%5B%5D,java.time.Duration)
    @Override
    public CompletableFuture<Void> store(String name, byte[] key, byte[] value, @Nullable Duration ttl) {
    //  Assert.notNull(name, "Name must not be null!");
    //  Assert.notNull(key, "Key must not be null!");
    //  Assert.notNull(value, "Value must not be null!");
    //
    //  // Delegate the asynchronous storage operation
    //  return  delegate.store(name, key, value, ttl);
        return null;
    }


    // ESB-771: Added retrieve method for Spring Data Redis AsyncCacheWriter interface
    // Required by AsyncCacheWriter interface in Spring Data Redis 3.2+.
    // Returns null to indicate reactive pattern is not supported by this implementation.
    // References:
    // - org.springframework.data.redis.cache.DefaultRedisCacheWriter.AsyncCacheWriter interface
    // - https://docs.spring.io/spring-data/redis/docs/current/api/org/springframework/data/redis/cache/RedisCacheWriter.html#retrieve(java.lang.String,byte%5B%5D,java.time.Duration)
    @Override
    public CompletableFuture<byte[]> retrieve(String name, byte[] key, @Nullable Duration ttl) {
        //  Assert.notNull(name, "Name must not be null!");
        //  Assert.notNull(key, "Key must not be null!");
        //
        //  // Delegate the asynchronous retrieval operation with TTL
        //  return  delegate.retrieve(name, key, ttl);
        return null;
    }
    /**
    * This method extends  {@link #retrieve(String, byte[], Duration)}
    * https://docs.spring.io/spring-data/redis/docs/current/api/org/springframework/data/redis/cache/RedisCacheWriter.html#retrieve(java.lang.String,byte%5B%5D)
    */
    @Override
    public CompletableFuture<byte[]> retrieve(String name, byte[] key) {
        //  Assert.notNull(name, "Name must not be null!");
        //  Assert.notNull(key, "Key must not be null!");
        //
        //  // Delegate the asynchronous retrieval operation
        //  return  delegate.retrieve(name, key);
        return null;
    }

    @Override
    public boolean supportsAsyncRetrieve() {
        return false;
    }
    
}
