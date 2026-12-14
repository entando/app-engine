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

import io.lettuce.core.RedisCommandInterruptedException;
import io.lettuce.core.RedisException;
import io.lettuce.core.support.caching.CacheFrontend;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import org.entando.entando.aps.system.services.cache.IAtomicUpdateCache;
import org.entando.entando.aps.system.services.cache.IFCacheWithGroups;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.cache.RedisCache;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.lang.Nullable;

/**
 * Extension of default RedisCache with Client-side caching support
 * @author E.Santoboni
 */
public class LettuceCache extends RedisCache implements IAtomicUpdateCache, IFCacheWithGroups {
    
    private static final Logger logger = LoggerFactory.getLogger(LettuceCache.class);

    static final int MAX_ATTEMPTS = 50;

    /** Marks the keys of the sets that index the groups: {@code <cache>::~group~<group>}. */
    static final String GROUP_SET_MARK = "~group~";

    /** The set of a group lives this multiple of the time to live of the cache. */
    static final int GROUP_SET_TTL_FACTOR = 2;

    private final Map<Object, Object> updateLocks = new ConcurrentHashMap<>();
    
    private final AtomicReference<Supplier<CacheFrontend<String, Object>>> cacheFrontendSupplier = new AtomicReference<>();

    protected LettuceCache(String name, RedisCacheWriter cacheWriter, RedisCacheConfiguration cacheConfig,
            Supplier<CacheFrontend<String, Object>> cacheFrontendSupplier) {
        super(name, cacheWriter, cacheConfig);
        this.cacheFrontendSupplier.set(cacheFrontendSupplier);
    }

    /**
     * @deprecated use {@link #LettuceCache(String, RedisCacheWriter, RedisCacheConfiguration, Supplier)} instead.
     * A fixed frontend fails once {@link CacheFrontendManager} replaces and closes it.
     */
    @Deprecated(since = "7.5.4")
	protected LettuceCache(String name, RedisCacheWriter cacheWriter, RedisCacheConfiguration cacheConfig, CacheFrontend<String, Object> cacheFrontend) {
        this(name, cacheWriter, cacheConfig, () -> cacheFrontend);
    }

    /**
     * @deprecated use {@link #LettuceCache(String, RedisCacheWriter, RedisCacheConfiguration, Supplier)} instead.
     * A fixed frontend fails once {@link CacheFrontendManager} replaces and closes it.
     */
    @Deprecated(since = "7.5.4")
    protected void setFrontendCache(CacheFrontend<String, Object> cacheFrontend) {
        this.cacheFrontendSupplier.set(() -> cacheFrontend);
    }
    
    @Override
    @SuppressWarnings("unchecked")
    public <T> T get(Object key, @Nullable Class<T> type) {
        Object value = super.fromStoreValue(this.getFromLocalCache(key));
        if (value != null && type != null && !type.isInstance(value)) {
			throw new IllegalStateException(
					"Cached value is not of required type [" + type.getName() + "]: " + value);
		}
		return (T) value;
    }
    
    @Override
    public ValueWrapper get(Object key) {
        Object localCacheValue = this.getFromLocalCache(key);
        return toValueWrapper(localCacheValue);
    }

    private Object getFromLocalCache(Object key) {
        String cacheKey = super.getName() + "::" + key.toString();
        CacheFrontend<String, Object> frontend = this.cacheFrontendSupplier.get().get();
        try {
            return frontend.get(cacheKey);
        } catch (RedisException e) {
            CacheFrontend<String, Object> current = this.cacheFrontendSupplier.get().get();
            if (e instanceof RedisCommandInterruptedException || current == frontend) {
                throw e;
            }
            logger.debug("Read of '{}' repeated on the front-end cache that replaced a closed one", cacheKey, e);
            try {
                return current.get(cacheKey);
            } catch (RuntimeException retryFailure) {
                retryFailure.addSuppressed(e);
                throw retryFailure;
            }
        }
    }
    
    @Override
    public synchronized <T> T get(Object key, Callable<T> valueLoader) {
        logger.warn("Calling remote cache for key {}", key);
        return super.get(key, valueLoader);
    }

    /**
     * With a {@link DefaultLettuceCacheWriter}, reads the value from Redis and writes the result with a
     * compare-and-set on the bytes read, retrying up to {@link #MAX_ATTEMPTS} times; atomic across nodes.
     * With any other writer, reads and writes under a lock per key, atomic within this JVM only.
     */
    @Override
    @SuppressWarnings("unchecked")
    public <T> T updateAtomically(Object key, UnaryOperator<T> updater) {
        if (!(this.getCacheWriter() instanceof DefaultLettuceCacheWriter writer)) {
            return this.updateUnderLocalLock(key, updater);
        }
        byte[] cacheKey = this.serializeCacheKey(this.createCacheKey(key));
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            byte[] currentBytes = writer.getDirect(this.getName(), cacheKey);
            T current = (currentBytes == null) ? null : (T) this.fromStoreValue(this.deserializeCacheValue(currentBytes));
            T next = updater.apply(current);
            if (next == current) {
                return current;
            }
            byte[] nextBytes = this.serializeCacheValue(this.toStoreValue(next));
            Duration ttl = this.getCacheConfiguration().getTtlFunction().getTimeToLive(key, next);
            if (writer.compareAndSet(this.getName(), cacheKey, currentBytes, nextBytes, ttl)) {
                return next;
            }
            pauseBeforeRetry();
        }
        throw new IllegalStateException("Concurrent update of cache key '" + key + "' in cache '"
                + this.getName() + "' not applied after " + MAX_ATTEMPTS + " attempts");
    }

    @SuppressWarnings("unchecked")
    private <T> T updateUnderLocalLock(Object key, UnaryOperator<T> updater) {
        synchronized (this.updateLocks.computeIfAbsent(key, k -> new Object())) {
            T current = (T) this.fromStoreValue(this.lookup(key));
            T next = updater.apply(current);
            if (next != current) {
                this.put(key, next);
            }
            return next;
        }
    }

    private static void pauseBeforeRetry() {
        try {
            TimeUnit.MILLISECONDS.sleep(ThreadLocalRandom.current().nextLong(1, 11));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while retrying a concurrent cache update", e);
        }
    }

    @Override
    public void addToGroups(String key, String[] groups) {
        if (null == groups || groups.length == 0) {
            return;
        }
        if (logger.isDebugEnabled()) {
            logger.debug("Group index (Redis sets, atomic): registering key '{}' of cache '{}' in groups {}", key,
                    this.getName(), Arrays.toString(groups));
        }
        byte[][] setKeys = new byte[groups.length][];
        for (int i = 0; i < groups.length; i++) {
            setKeys[i] = this.groupSetKey(groups[i]);
        }
        this.groupsWriter().addToSets(this.getName(), setKeys, key.getBytes(StandardCharsets.UTF_8),
                this.groupSetTtl());
    }

    @Override
    public void flushGroup(String group) {
        logger.debug("Group index (Redis sets, atomic): flushing group '{}' of cache '{}'", group, this.getName());
        long flushed = this.groupsWriter().flushSet(this.getName(), this.groupSetKey(group),
                member -> this.serializeCacheKey(this.createCacheKey(new String(member, StandardCharsets.UTF_8))));
        logger.debug("Group index (Redis sets, atomic): group '{}' of cache '{}' flushed, {} keys removed", group,
                this.getName(), flushed);
    }

    private byte[] groupSetKey(String group) {
        return this.serializeCacheKey(this.createCacheKey(GROUP_SET_MARK + group));
    }

    private Duration groupSetTtl() {
        Duration ttl = this.getCacheConfiguration().getTtlFunction().getTimeToLive(GROUP_SET_MARK, null);
        if (null == ttl || ttl.isZero() || ttl.isNegative()) {
            return null;
        }
        return ttl.multipliedBy(GROUP_SET_TTL_FACTOR);
    }

    private DefaultLettuceCacheWriter groupsWriter() {
        RedisCacheWriter writer = this.getCacheWriter();
        if (!(writer instanceof DefaultLettuceCacheWriter)) {
            throw new IllegalStateException("The groups of the cache '" + this.getName() + "' need a "
                    + DefaultLettuceCacheWriter.class.getSimpleName() + " but the cache writer is "
                    + (null == writer ? "null" : writer.getClass().getName()));
        }
        return (DefaultLettuceCacheWriter) writer;
    }

}
