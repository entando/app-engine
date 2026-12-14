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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import com.agiletec.plugins.jacms.aps.system.JacmsSystemConstants;
import com.agiletec.plugins.jacms.aps.system.services.cache.CmsCacheWrapperManager;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Nested;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.agiletec.aps.system.services.authorization.IAuthorizationManager;
import com.agiletec.aps.system.services.group.Group;
import com.agiletec.aps.system.services.lang.ILangManager;
import com.agiletec.plugins.jacms.aps.system.services.content.IContentManager;
import com.agiletec.plugins.jacms.aps.system.services.content.model.Content;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.entando.entando.aps.system.services.cache.CacheInfoManager;
import org.entando.entando.aps.system.services.cache.ICacheInfoManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

class ContentAuthorizationHelperTest {

    private static final String CONTENT_ID = "ART1";
    private static final String KEY = JacmsSystemConstants.CONTENT_AUTH_INFO_CACHE_PREFIX + CONTENT_ID;

    private static final AtomicReference<Content> PUBLIC_CONTENT = new AtomicReference<>();

    private AnnotationConfigApplicationContext context;

    @BeforeEach
    void setUp() {
        PUBLIC_CONTENT.set(null);
        this.context = new AnnotationConfigApplicationContext(CacheConfig.class);
    }

    @AfterEach
    void tearDown() {
        this.context.close();
    }

    @Test
    void aContentRequestedBeforeItsPublicationIsFoundOnceItIsPublic() {
        IContentAuthorizationHelper helper = this.context.getBean(IContentAuthorizationHelper.class);
        assertNull(helper.getAuthorizationInfo(CONTENT_ID));

        Content content = new Content();
        content.setId(CONTENT_ID);
        content.setTypeCode("ART");
        content.setMainGroup(Group.FREE_GROUP_NAME);
        PUBLIC_CONTENT.set(content);

        assertNotNull(helper.getAuthorizationInfo(CONTENT_ID));
        assertNotNull(helper.getAuthorizationInfo(CONTENT_ID, true));
    }

    @Configuration
    @EnableCaching
    static class CacheConfig {

        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager(ICacheInfoManager.DEFAULT_CACHE_NAME,
                    ICacheInfoManager.CACHE_INFO_MANAGER_CACHE_NAME);
        }

        @Bean
        CacheInfoManager cacheInfoManager(CacheManager cacheManager) {
            CacheInfoManager manager = new CacheInfoManager();
            manager.setSpringCacheManager(cacheManager);
            return manager;
        }

        @Bean
        ContentAuthorizationHelper contentAuthorizationHelper(CacheInfoManager cacheInfoManager) throws Throwable {
            IContentManager contentManager = mock(IContentManager.class);
            when(contentManager.loadContent(anyString(), anyBoolean())).thenAnswer(i -> PUBLIC_CONTENT.get());
            ILangManager langManager = mock(ILangManager.class);
            when(langManager.getLangs()).thenReturn(new ArrayList<>());
            ContentAuthorizationHelper helper = new ContentAuthorizationHelper();
            helper.setCacheInfoManager(cacheInfoManager);
            helper.setContentManager(contentManager);
            helper.setLangManager(langManager);
            helper.setAuthorizationManager(mock(IAuthorizationManager.class));
            return helper;
        }
    }

    @Nested
    class CachedInfoExpiry {

        private static final String KEY = JacmsSystemConstants.CONTENT_AUTH_INFO_CACHE_PREFIX + CONTENT_ID;

        private Map<String, Object> store;
        private ICacheInfoManager cache;
        private IContentManager contentManager;
        private ContentAuthorizationHelper helper;
        private AtomicLong clock;
        private AtomicInteger loads;
        private Content content;

        @BeforeEach
        void setUpUnit() throws Throwable {
            this.store = new HashMap<>();
            this.cache = mock(ICacheInfoManager.class);
            when(this.cache.getFromCache(anyString(), anyString())).thenAnswer(i -> this.store.get(i.getArgument(1)));
            doAnswer(i -> this.store.put(i.getArgument(1), i.getArgument(2))).when(this.cache)
                    .putInCache(anyString(), anyString(), any(), any(String[].class));

            this.content = new Content();
            this.content.setId(CONTENT_ID);
            this.content.setTypeCode("ART");
            this.content.setMainGroup(Group.FREE_GROUP_NAME);

            this.loads = new AtomicInteger();
            this.contentManager = mock(IContentManager.class);
            when(this.contentManager.loadContent(anyString(), anyBoolean())).thenAnswer(i -> {
                this.loads.incrementAndGet();
                return this.content;
            });
            ILangManager langManager = mock(ILangManager.class);
            when(langManager.getLangs()).thenReturn(new ArrayList<>());

            this.helper = new ContentAuthorizationHelper();
            this.helper.setCacheInfoManager(this.cache);
            this.helper.setContentManager(this.contentManager);
            this.helper.setLangManager(langManager);
            this.helper.setAuthorizationManager(mock(IAuthorizationManager.class));
            this.helper.setAuthInfoCacheTtlSeconds(60L);
            this.clock = new AtomicLong(1_000_000L);
        }

        private PublicContentAuthorizationInfo get(boolean cacheable) {
            return this.helper.getAuthorizationInfo(CONTENT_ID, cacheable, this.clock::get);
        }

        @Test
        void u14_anInfoWithinTheTimeToLiveIsServedWithoutLoading() {
            PublicContentAuthorizationInfo first = this.get(true);
            this.content.setMainGroup(Group.ADMINS_GROUP_NAME);
            this.clock.addAndGet(59_000L);

            PublicContentAuthorizationInfo second = this.get(true);

            assertSame(first, second);
            assertEquals(1, this.loads.get());
            assertEquals(1_060_000L, first.getExpiresAt());
            assertTrue(second.isUserAllowed(new ArrayList<String>()), "still the free info");
        }

        @Test
        void u15_anElapsedInfoIsLoadedAndStoredAgainWithTheSameGroups() {
            this.get(true);
            this.content.setMainGroup(Group.ADMINS_GROUP_NAME);
            this.clock.addAndGet(60_000L);

            PublicContentAuthorizationInfo second = this.get(true);

            assertEquals(2, this.loads.get());
            assertFalse(second.isUserAllowed(new ArrayList<String>()), "the new info restricts the guest");
            assertEquals(1_120_000L, second.getExpiresAt());
            assertSame(second, this.store.get(KEY));
            verify(this.cache, org.mockito.Mockito.times(2)).putInCache(
                    org.mockito.ArgumentMatchers.eq(ICacheInfoManager.DEFAULT_CACHE_NAME),
                    org.mockito.ArgumentMatchers.eq(KEY), any(PublicContentAuthorizationInfo.class),
                    org.mockito.ArgumentMatchers.eq(CmsCacheWrapperManager.getContentCacheGroups(CONTENT_ID)));
        }

        @Test
        void u16_aNonCacheableRequestOrATimeToLiveOfZeroOrLessNeverTouchesTheCache() {
            this.get(false);
            this.helper.setAuthInfoCacheTtlSeconds(0L);
            this.get(true);
            this.helper.setAuthInfoCacheTtlSeconds(-3L);
            this.get(true);

            assertEquals(3, this.loads.get());
            verify(this.cache, never()).getFromCache(anyString(), anyString());
            verify(this.cache, never()).putInCache(anyString(), anyString(), any(), any(String[].class));
            assertTrue(this.store.isEmpty());
        }

        @Test
        void u17_aContentThatDoesNotExistYieldsNothingAndIsNotStored() throws Throwable {
            when(this.contentManager.loadContent(anyString(), anyBoolean())).thenReturn(null);

            assertNull(this.get(true));
            assertTrue(this.store.isEmpty());
        }

        @Test
        void u18_aForeignValueUnderTheKeyIsAMiss() {
            this.store.put(KEY, "not an authorization info");

            PublicContentAuthorizationInfo info = this.get(true);

            assertEquals(CONTENT_ID, info.getContentId());
            assertEquals(1, this.loads.get());
        }

        @Test
        void u19_theOneArgumentOverloadIsCacheable() {
            this.helper.getAuthorizationInfo(CONTENT_ID);

            assertTrue(this.store.get(KEY) instanceof PublicContentAuthorizationInfo);
        }
    }
}
