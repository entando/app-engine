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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.entando.entando.aps.system.services.cache.ICacheInfoManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Unit tests of {@link ExpiringContentListCache} on a fake cache info manager backed by a map.
 */
class ExpiringContentListCacheTest {

    private static final String KEY = "TYPE_ART-GROUPS_free";
    private static final String[] GROUPS = {"PAGES_UNDEFINED", "CONTENTS_ID_ART"};

    private Map<String, Object> store;
    private ICacheInfoManager cache;
    private AtomicLong clock;
    private AtomicInteger loads;
    private List<String> loaded;

    @BeforeEach
    void setUp() {
        this.store = new HashMap<>();
        this.cache = mock(ICacheInfoManager.class);
        when(this.cache.getFromCache(anyString(), anyString())).thenAnswer(i -> this.store.get(i.getArgument(1)));
        doAnswer(i -> this.store.put(i.getArgument(1), i.getArgument(2))).when(this.cache)
                .putInCache(anyString(), anyString(), any(), any(String[].class));
        this.clock = new AtomicLong(1_000_000L);
        this.loads = new AtomicInteger();
        this.loaded = new ArrayList<>(Arrays.asList("ART1", "ART2"));
    }

    private List<String> call(long ttlSeconds) throws Throwable {
        return ExpiringContentListCache.getOrLoad(this.cache, ttlSeconds, KEY, () -> GROUPS, () -> {
            this.loads.incrementAndGet();
            return new ArrayList<>(this.loaded);
        }, this.clock::get);
    }

    @Test
    void u1_withinTheTimeToLiveTheListIsServedWithoutLoading() throws Throwable {
        assertEquals(Arrays.asList("ART1", "ART2"), this.call(60));
        this.loaded.add("ART3");
        this.clock.addAndGet(59_000L);

        assertEquals(Arrays.asList("ART1", "ART2"), this.call(60));
        assertEquals(1, this.loads.get());
    }

    @Test
    void u2_afterTheTimeToLiveTheListIsLoadedAndStoredAgainWithTheSameGroups() throws Throwable {
        this.call(60);
        this.loaded.add("ART3");
        this.clock.addAndGet(60_000L);

        assertEquals(Arrays.asList("ART1", "ART2", "ART3"), this.call(60));
        assertEquals(2, this.loads.get());
        verify(this.cache, org.mockito.Mockito.times(2)).putInCache(
                org.mockito.ArgumentMatchers.eq(ICacheInfoManager.DEFAULT_CACHE_NAME),
                org.mockito.ArgumentMatchers.eq(KEY + ExpiringContentListCache.KEY_SUFFIX),
                any(ExpiringContentListCache.Entry.class), org.mockito.ArgumentMatchers.eq(GROUPS));
    }

    @Test
    void u3_aRawListOrAnyOtherValueUnderTheKeyIsAMiss() throws Throwable {
        this.store.put(KEY + ExpiringContentListCache.KEY_SUFFIX, new ArrayList<>(Arrays.asList("OLD")));
        assertEquals(Arrays.asList("ART1", "ART2"), this.call(60));

        this.store.put(KEY + ExpiringContentListCache.KEY_SUFFIX, "not a list");
        assertEquals(Arrays.asList("ART1", "ART2"), this.call(60));
        assertEquals(2, this.loads.get());
    }

    @Test
    void u4_aTimeToLiveOfZeroOrLessDisablesTheCache() throws Throwable {
        this.call(0);
        this.call(-5);

        assertEquals(2, this.loads.get());
        verify(this.cache, never()).getFromCache(anyString(), anyString());
        verify(this.cache, never()).putInCache(anyString(), anyString(), any(), any(String[].class));
        verify(this.cache, never()).setExpirationTime(anyString(), anyString(), org.mockito.ArgumentMatchers.anyInt());
        assertTrue(this.store.isEmpty());
    }

    @Test
    void u5_theSharedExpiryMapOfTheCacheInfoManagerIsNeverUsed() throws Throwable {
        this.call(60);
        this.clock.addAndGet(61_000L);
        this.call(60);

        verify(this.cache, never()).setExpirationTime(anyString(), anyString(), org.mockito.ArgumentMatchers.anyInt());
        verify(this.cache, never()).setExpirationTime(anyString(), anyString(), org.mockito.ArgumentMatchers.anyLong());
        verify(this.cache, never()).setExpirationTime(anyString(), anyString(), any(java.util.Date.class));
        verify(this.cache, never()).isExpired(anyString(), anyString());
    }

    @Test
    void u6_theGroupsAreProvidedOnlyWhenAnEntryIsStored() throws Throwable {
        AtomicInteger groupCalls = new AtomicInteger();
        java.util.function.Supplier<String[]> groups = () -> {
            groupCalls.incrementAndGet();
            return GROUPS;
        };
        ExpiringContentListCache.ListLoader loader = () -> new ArrayList<>(this.loaded);

        ExpiringContentListCache.getOrLoad(this.cache, 60, KEY, groups, loader, this.clock::get);
        ExpiringContentListCache.getOrLoad(this.cache, 60, KEY, groups, loader, this.clock::get);

        assertEquals(1, groupCalls.get());
    }

    @Test
    void u7_theEntrySurvivesAJavaSerializationRoundTrip() throws Throwable {
        this.call(60);
        Object entry = this.store.get(KEY + ExpiringContentListCache.KEY_SUFFIX);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(entry);
        }
        Object copy;
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            copy = in.readObject();
        }
        this.store.put(KEY + ExpiringContentListCache.KEY_SUFFIX, copy);

        assertEquals(Arrays.asList("ART1", "ART2"), this.call(60));
        assertEquals(1, this.loads.get());
        assertEquals(1_060_000L, ((ExpiringContentListCache.Entry) copy).getExpiresAt());
    }

    @Test
    void ttlResolution_overrideWinsThenPropertyThenDefault() {
        String old = System.getProperty(ExpiringContentListCache.TTL_PROPERTY);
        try {
            System.clearProperty(ExpiringContentListCache.TTL_PROPERTY);
            assertEquals(7L, ExpiringContentListCache.resolveTtlSeconds(7L));
            System.setProperty(ExpiringContentListCache.TTL_PROPERTY, "15");
            assertEquals(15L, ExpiringContentListCache.resolveTtlSeconds(null));
            assertEquals(0L, ExpiringContentListCache.resolveTtlSeconds(0L));
            System.setProperty(ExpiringContentListCache.TTL_PROPERTY, "abc");
            assertEquals(ExpiringContentListCache.DEFAULT_TTL_SECONDS, ExpiringContentListCache.resolveTtlSeconds(null));
        } finally {
            if (null == old) {
                System.clearProperty(ExpiringContentListCache.TTL_PROPERTY);
            } else {
                System.setProperty(ExpiringContentListCache.TTL_PROPERTY, old);
            }
        }
    }

}
