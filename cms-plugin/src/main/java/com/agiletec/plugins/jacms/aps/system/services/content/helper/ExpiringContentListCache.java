/*
 * Copyright 2015-Present Entando Inc. (http://www.entando.com) All rights reserved.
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
package com.agiletec.plugins.jacms.aps.system.services.content.helper;

import com.agiletec.aps.system.ApsSystemUtils.ApsDeepDebug;
import com.agiletec.plugins.jacms.aps.system.services.cache.CacheTtlResolver;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.apache.commons.codec.digest.DigestUtils;
import org.entando.entando.aps.system.services.cache.ICacheInfoManager;

/**
 * Cache of the lists of content ids whose entries carry their own expiry instant: an entry is served only while the
 * current time is before it; an absent, expired or foreign value is a miss. Entries keep their group registration, so
 * the group flush at publication stays the fast path and the expiry is the safety net.
 * <p>
 * Entries are stored under the key of the list followed by {@link #KEY_SUFFIX}. The time to live (seconds) comes from
 * {@link #TTL_PROPERTY}; zero or less disables the cache.
 */
public final class ExpiringContentListCache {

    public static final String TTL_PROPERTY = "CMS_LIST_CACHE_TTL_SECONDS";
    public static final long DEFAULT_TTL_SECONDS = 60L;
    public static final String KEY_SUFFIX = "_EXPIRING";
    public static final String DEBUG_TAG = "list-cache";

    private ExpiringContentListCache() {
    }

    @FunctionalInterface
    public interface ListLoader {

        List<String> load() throws Throwable;
    }

    public static final class Entry implements Serializable {

        private static final long serialVersionUID = 6973020482311257392L;

        private final ArrayList<String> contentsId;
        private final long expiresAt;

        private Entry(List<String> contentsId, long expiresAt) {
            this.contentsId = new ArrayList<>(contentsId);
            this.expiresAt = expiresAt;
        }

        public List<String> getContentsId() {
            return contentsId;
        }

        public long getExpiresAt() {
            return expiresAt;
        }
    }

    /**
     * @param groups invoked only when an entry is stored
     */
    public static List<String> getOrLoad(ICacheInfoManager cacheInfoManager, long ttlSeconds, String listKey,
            Supplier<String[]> groups, ListLoader loader) throws Throwable {
        return getOrLoad(cacheInfoManager, ttlSeconds, listKey, groups, loader, System::currentTimeMillis);
    }

    static List<String> getOrLoad(ICacheInfoManager cacheInfoManager, long ttlSeconds, String listKey,
            Supplier<String[]> groups, ListLoader loader, LongSupplier clock) throws Throwable {
        if (ttlSeconds <= 0) {
            return loader.load();
        }
        String key = listKey + KEY_SUFFIX;
        long now = clock.getAsLong();
        Object cached = cacheInfoManager.getFromCache(ICacheInfoManager.DEFAULT_CACHE_NAME, key);
        boolean expired = false;
        if (cached instanceof Entry) {
            Entry entry = (Entry) cached;
            if (now < entry.expiresAt) {
                debug("hit", key, entry.expiresAt - now);
                return entry.contentsId;
            }
            expired = true;
        }
        List<String> contentsId = loader.load();
        Entry entry = new Entry(contentsId, now + ttlSeconds * 1000L);
        cacheInfoManager.putInCache(ICacheInfoManager.DEFAULT_CACHE_NAME, key, entry, groups.get());
        debug(expired ? "expired-refresh" : "miss", key, ttlSeconds * 1000L);
        return contentsId;
    }

    /**
     * @param override value configured on the helper; when not null it wins
     */
    public static long resolveTtlSeconds(Long override) {
        return CacheTtlResolver.resolveTtlSeconds(override, TTL_PROPERTY, DEFAULT_TTL_SECONDS);
    }

    private static void debug(String event, String key, long millis) {
        if (ApsDeepDebug.isTagEnabled(DEBUG_TAG)) {
            ApsDeepDebug.print(DEBUG_TAG, event + " key#" + DigestUtils.sha256Hex(key).substring(0, 12)
                    + " remainingOrTtlMillis=" + millis);
        }
    }

}
