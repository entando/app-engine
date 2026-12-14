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
package com.agiletec.plugins.jacms.aps.system.services.dispenser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.agiletec.aps.system.services.authorization.IAuthorizationManager;
import com.agiletec.aps.system.services.group.Group;
import com.agiletec.plugins.jacms.aps.system.services.content.IContentManager;
import com.agiletec.plugins.jacms.aps.system.services.content.helper.PublicContentAuthorizationInfo;
import com.agiletec.plugins.jacms.aps.system.services.content.model.Content;
import com.agiletec.plugins.jacms.aps.system.services.renderer.IContentRenderer;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.entando.entando.aps.system.services.cache.ICacheInfoManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Unit tests of the expiry stored inside the cached {@link ContentRenderizationInfo}.
 */
class BaseContentDispenserTest {

    private static final String CONTENT_ID = "ART1";
    private static final long MODEL_ID = 2L;
    private static final String LANG = "en";

    private Map<String, Object> store;
    private ICacheInfoManager cache;
    private IContentRenderer renderer;
    private BaseContentDispenser dispenser;
    private PublicContentAuthorizationInfo authInfo;
    private AtomicLong clock;
    private AtomicInteger renders;
    private String rendering;

    @BeforeEach
    void setUp() throws Throwable {
        this.store = new HashMap<>();
        this.cache = mock(ICacheInfoManager.class);
        when(this.cache.getFromCache(anyString(), anyString())).thenAnswer(i -> this.store.get(i.getArgument(1)));
        doAnswer(i -> this.store.put(i.getArgument(1), i.getArgument(2))).when(this.cache)
                .putInCache(anyString(), anyString(), any(), any(String[].class));

        Content content = new Content();
        content.setId(CONTENT_ID);
        content.setTypeCode("ART");
        content.setMainGroup(Group.FREE_GROUP_NAME);
        this.authInfo = new PublicContentAuthorizationInfo(content);

        this.rendering = "<p>v1</p>";
        this.renders = new AtomicInteger();
        this.renderer = mock(IContentRenderer.class);
        when(this.renderer.render(any(Content.class), anyLong(), anyString(), any())).thenAnswer(i -> {
            this.renders.incrementAndGet();
            return this.rendering;
        });
        IContentManager contentManager = mock(IContentManager.class);
        when(contentManager.loadContent(anyString(), org.mockito.ArgumentMatchers.anyBoolean())).thenReturn(content);

        this.dispenser = new BaseContentDispenser();
        this.dispenser.setCacheInfoManager(this.cache);
        this.dispenser.setContentManager(contentManager);
        this.dispenser.setContentRenderer(this.renderer);
        this.dispenser.setAuthorizationManager(mock(IAuthorizationManager.class));
        this.dispenser.setRenderCacheTtlSeconds(60L);
        this.clock = new AtomicLong(1_000_000L);
    }

    private ContentRenderizationInfo get(boolean cacheable) {
        return this.dispenser.getRenderizationInfo(this.authInfo, CONTENT_ID, MODEL_ID, LANG, null, null, cacheable,
                this.clock::get);
    }

    private String key() {
        return BaseContentDispenser.getRenderizationInfoCacheKey(CONTENT_ID, MODEL_ID, LANG,
                (com.agiletec.aps.system.services.user.UserDetails) null);
    }

    @Test
    void u8_anEntryWithinTheTimeToLiveIsServedWithoutRendering() {
        ContentRenderizationInfo first = this.get(true);
        this.rendering = "<p>v2</p>";
        this.clock.addAndGet(59_000L);

        ContentRenderizationInfo second = this.get(true);

        assertSame(first, second);
        assertEquals("<p>v1</p>", second.getCachedRenderedContent());
        assertEquals(1, this.renders.get());
        assertEquals(1_060_000L, first.getExpiresAt());
    }

    @Test
    void u9_anElapsedEntryIsRenderedAndStoredAgainWithANewExpiry() {
        this.get(true);
        this.rendering = "<p>v2</p>";
        this.clock.addAndGet(60_000L);

        ContentRenderizationInfo second = this.get(true);

        assertEquals("<p>v2</p>", second.getCachedRenderedContent());
        assertEquals(2, this.renders.get());
        assertEquals(1_120_000L, second.getExpiresAt());
        assertSame(second, this.store.get(this.key()));
        verify(this.cache, org.mockito.Mockito.times(2)).putInCache(
                org.mockito.ArgumentMatchers.eq(ICacheInfoManager.DEFAULT_CACHE_NAME),
                org.mockito.ArgumentMatchers.eq(this.key()), any(ContentRenderizationInfo.class),
                org.mockito.ArgumentMatchers.eq(BaseContentDispenser
                        .getRenderizationInfoCacheGroupsCsv(CONTENT_ID, MODEL_ID).split(",")));
    }

    @Test
    void u10_anEntryWithoutExpiryIsAMiss() throws Throwable {
        // an entry written by a pod that does not know the expiry carries expiresAt = 0
        Content stored = new Content();
        stored.setId(CONTENT_ID);
        stored.setTypeCode("ART");
        this.store.put(this.key(), new ContentRenderizationInfo(stored, "<p>no expiry</p>", MODEL_ID, LANG, null));
        assertEquals(0L, ((ContentRenderizationInfo) this.store.get(this.key())).getExpiresAt());

        ContentRenderizationInfo info = this.get(true);

        assertEquals("<p>v1</p>", info.getCachedRenderedContent());
        assertEquals(1, this.renders.get());
        assertTrue(info.getExpiresAt() > this.clock.get());
    }

    @Test
    void u11_aTimeToLiveOfZeroOrLessOrANonCacheableRequestNeverTouchesTheCache() {
        this.dispenser.setRenderCacheTtlSeconds(0L);
        this.get(true);
        this.dispenser.setRenderCacheTtlSeconds(-5L);
        this.get(true);
        this.dispenser.setRenderCacheTtlSeconds(60L);
        this.get(false);

        assertEquals(3, this.renders.get());
        verify(this.cache, never()).getFromCache(anyString(), anyString());
        verify(this.cache, never()).putInCache(anyString(), anyString(), any(), any(String[].class));
        assertTrue(this.store.isEmpty());
    }

    @Test
    void u12_aMissingRenderInfoIsNotStored() {
        this.rendering = "   ";

        assertNull(this.get(true));
        assertTrue(this.store.isEmpty());

        this.rendering = "<p>ok</p>";
        assertNotNull(this.get(true));
        assertEquals(2, this.renders.get());
    }

    @Test
    void u12b_aForeignValueUnderTheKeyIsAMiss() {
        this.store.put(this.key(), "not a render-info");

        ContentRenderizationInfo info = this.get(true);

        assertEquals("<p>v1</p>", info.getCachedRenderedContent());
        assertEquals(1, this.renders.get());
    }

}
