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
package org.entando.entando.plugins.jacms.aps.system.services.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.entando.entando.aps.system.services.cache.CacheInfoManager;
import org.entando.entando.plugins.jacms.aps.system.services.MockContentListBean;

import com.agiletec.aps.BaseTestCase;
import com.agiletec.aps.system.RequestContext;
import com.agiletec.aps.system.SystemConstants;
import com.agiletec.aps.system.common.entity.model.attribute.ITextAttribute;
import com.agiletec.aps.system.services.user.UserDetails;
import com.agiletec.plugins.jacms.aps.system.JacmsSystemConstants;
import com.agiletec.plugins.jacms.aps.system.services.content.IContentManager;
import com.agiletec.plugins.jacms.aps.system.services.content.helper.BaseContentListHelper;
import com.agiletec.plugins.jacms.aps.system.services.content.helper.ExpiringContentListCache;
import com.agiletec.plugins.jacms.aps.system.services.content.helper.IContentListHelper;
import com.agiletec.plugins.jacms.aps.system.services.content.model.Content;
import com.agiletec.plugins.jacms.aps.system.services.contentmodel.ContentModel;
import com.agiletec.plugins.jacms.aps.system.services.contentmodel.IContentModelManager;
import com.agiletec.plugins.jacms.aps.system.services.dispenser.BaseContentDispenser;
import com.agiletec.plugins.jacms.aps.system.services.dispenser.ContentRenderizationInfo;
import com.agiletec.plugins.jacms.aps.system.services.dispenser.IContentDispenser;
import org.entando.entando.aps.system.services.cache.ICacheInfoManager;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.cache.CacheManager;
import org.junit.jupiter.api.Test;

/**
 * @author E.Santoboni
 */
class TestCacheInfoManager extends BaseTestCase {

    @Test
    void testGetRenderedContent_1() throws Throwable {
        RequestContext reqCtx = this.getRequestContext();
        String contentId = null;
        String langCode = "en";
        long modelId = -1;
        try {
            modelId = this.createMockContentModel();
            contentId = this.createMockContent();
            String renderInfoCacheKey = BaseContentDispenser.getRenderizationInfoCacheKey(contentId, modelId, langCode, reqCtx);
            assertNull(this._cacheInfoManager.getFromCache(ICacheInfoManager.DEFAULT_CACHE_NAME, renderInfoCacheKey));
            ContentRenderizationInfo outputInfo = this._contentDispenser.getRenderizationInfo(contentId, modelId, langCode, reqCtx);
            ContentRenderizationInfo cachedOutputInfo = (ContentRenderizationInfo) this._cacheInfoManager.getFromCache(ICacheInfoManager.DEFAULT_CACHE_NAME, renderInfoCacheKey);
            assertNotNull(cachedOutputInfo);
            assertEquals(outputInfo.hashCode(), cachedOutputInfo.hashCode());
            assertEquals(outputInfo.getContentId(), cachedOutputInfo.getContentId());
            assertEquals(outputInfo.getModelId(), cachedOutputInfo.getModelId());
            assertEquals(outputInfo.getCachedRenderedContent(), cachedOutputInfo.getCachedRenderedContent());
        } catch (Throwable t) {
            throw t;
        } finally {
            this.deleteMockContentObject(contentId, modelId);
        }
    }

    @Test
    void testGetRenderedContent_2() throws Throwable {
        RequestContext reqCtx = this.getRequestContext();
        String contentId = null;
        String langCode = "en";
        long modelId = -1;
        try {
            modelId = this.createMockContentModel();
            contentId = this.createMockContent();
            String renderInfoCacheKey = BaseContentDispenser.getRenderizationInfoCacheKey(contentId, modelId, langCode, reqCtx);
            ContentRenderizationInfo outputInfo = this._contentDispenser.getRenderizationInfo(contentId, modelId, langCode, reqCtx);
            assertNotNull(outputInfo);
            assertNotNull(this._cacheInfoManager.getFromCache(ICacheInfoManager.DEFAULT_CACHE_NAME, renderInfoCacheKey));
            //-----------
            Content content = this._contentManager.loadContent(contentId, true);
            content.setDescription("Modified content description");
            this._contentManager.insertOnLineContent(content);
            super.waitNotifyingThread();
            assertNull(this._cacheInfoManager.getFromCache(ICacheInfoManager.DEFAULT_CACHE_NAME, renderInfoCacheKey));
            //-----------
            outputInfo = this._contentDispenser.getRenderizationInfo(contentId, modelId, langCode, reqCtx);
            assertNotNull(outputInfo);
            assertNotNull(this._cacheInfoManager.getFromCache(ICacheInfoManager.DEFAULT_CACHE_NAME, renderInfoCacheKey));
        } catch (Throwable t) {
            throw t;
        } finally {
            this.deleteMockContentObject(contentId, modelId);
        }
    }

    @Test
    void testGetRenderedContent_3() throws Throwable {
        RequestContext reqCtx = this.getRequestContext();
        String contentId = null;
        String langCode = "en";
        long modelId = -1;
        try {
            modelId = this.createMockContentModel();
            contentId = this.createMockContent();
            String renderInfoCacheKey = BaseContentDispenser.getRenderizationInfoCacheKey(contentId, modelId, langCode, reqCtx);
            ContentRenderizationInfo outputInfo = this._contentDispenser.getRenderizationInfo(contentId, modelId, langCode, reqCtx);
            assertNotNull(outputInfo);
            assertNotNull(this._cacheInfoManager.getFromCache(ICacheInfoManager.DEFAULT_CACHE_NAME, renderInfoCacheKey));
            //-----------
            ContentModel contentModel = this._contentModelManager.getContentModel(modelId);
            contentModel.setDescription("Modified model description");
            this._contentModelManager.updateContentModel(contentModel);
            super.waitNotifyingThread();
            assertNull(this._cacheInfoManager.getFromCache(ICacheInfoManager.DEFAULT_CACHE_NAME, renderInfoCacheKey));
            //-----------
            outputInfo = this._contentDispenser.getRenderizationInfo(contentId, modelId, langCode, reqCtx);
            assertNotNull(outputInfo);
            assertNotNull(this._cacheInfoManager.getFromCache(ICacheInfoManager.DEFAULT_CACHE_NAME, renderInfoCacheKey));
        } catch (Throwable t) {
            throw t;
        } finally {
            this.deleteMockContentObject(contentId, modelId);
        }
    }

    @Test
    void testGetRenderedContentsGroup_1() throws Throwable {
        String contentId = null;
        long modelId = -1;
        try {
            modelId = this.createMockContentModel();
            contentId = this.createMockContent();
            String cacheGroupId = JacmsSystemConstants.CONTENT_CACHE_GROUP_PREFIX + contentId;
            this.testGetRenderedContentsGroup(contentId, modelId, cacheGroupId);
        } catch (Throwable t) {
            throw t;
        } finally {
            this.deleteMockContentObject(contentId, modelId);
        }
    }

    @Test
    void testGetRenderedContentsGroup_2() throws Throwable {
        String contentId = null;
        long modelId = -1;
        try {
            modelId = this.createMockContentModel();
            contentId = this.createMockContent();
            String cacheGroupId = JacmsSystemConstants.CONTENT_MODEL_CACHE_GROUP_PREFIX + modelId;
            this.testGetRenderedContentsGroup(contentId, modelId, cacheGroupId);
        } catch (Throwable t) {
            throw t;
        } finally {
            this.deleteMockContentObject(contentId, modelId);
        }
    }

    @Test
    void testGetRenderedContentsGroup_3() throws Throwable {
        String contentId = null;
        long modelId = -1;
        try {
            modelId = this.createMockContentModel();
            contentId = this.createMockContent();
            String cacheGroupId = JacmsSystemConstants.CONTENT_TYPE_CACHE_GROUP_PREFIX + contentId.substring(0, 3);
            this.testGetRenderedContentsGroup(contentId, modelId, cacheGroupId);
        } catch (Throwable t) {
            throw t;
        } finally {
            this.deleteMockContentObject(contentId, modelId);
        }
    }

    protected void testGetRenderedContentsGroup(String contentId, long modelId, String cacheGroupId) throws Throwable {
        RequestContext reqCtx = this.getRequestContext();
        String langCode = "en";
        try {
            String groupsCsv = BaseContentDispenser.getRenderizationInfoCacheGroupsCsv(contentId, modelId);
            String renderInfoCacheKey = BaseContentDispenser.getRenderizationInfoCacheKey(contentId, modelId, langCode, reqCtx);
            assertNull(this._cacheInfoManager.getFromCache(ICacheInfoManager.DEFAULT_CACHE_NAME, renderInfoCacheKey));
            ContentRenderizationInfo outputInfo = this._contentDispenser.getRenderizationInfo(contentId, modelId, langCode, reqCtx);
            assertNotNull(outputInfo);
            assertNotNull(this._cacheInfoManager.getFromCache(ICacheInfoManager.DEFAULT_CACHE_NAME, renderInfoCacheKey));
            //-----------
            assertTrue(groupsCsv.indexOf(cacheGroupId) > -1);
            this._cacheInfoManager.flushGroup(ICacheInfoManager.DEFAULT_CACHE_NAME, cacheGroupId);
            assertNull(this._cacheInfoManager.getFromCache(ICacheInfoManager.DEFAULT_CACHE_NAME, renderInfoCacheKey));

            outputInfo = this._contentDispenser.getRenderizationInfo(contentId, modelId, langCode, reqCtx);
            assertNotNull(outputInfo);
            assertNotNull(this._cacheInfoManager.getFromCache(ICacheInfoManager.DEFAULT_CACHE_NAME, renderInfoCacheKey));
            //-----------
            outputInfo = this._contentDispenser.getRenderizationInfo(contentId, modelId, langCode, reqCtx);
            assertNotNull(outputInfo);
            assertNotNull(this._cacheInfoManager.getFromCache(ICacheInfoManager.DEFAULT_CACHE_NAME, renderInfoCacheKey));
        } catch (Throwable t) {
            throw t;
        }
    }

    //---------------------------------------------- ContentList
    @Test
    void testGetContents_1() throws Throwable {
        try {
            UserDetails guestUser = super.getUser(SystemConstants.GUEST_USER_NAME);
            MockContentListBean bean = new MockContentListBean();
            bean.setContentType("ART");
            assertTrue(bean.isCacheable());
            String cacheKey = BaseContentListHelper.buildCacheKey(bean, guestUser) + ExpiringContentListCache.KEY_SUFFIX;
            assertNull(this.cachedList(cacheKey));
            List<String> contents = this._contentListHelper.getContentsId(bean, guestUser);
            assertTrue(contents.size() > 0);
            List<String> cachedContents = this.cachedList(cacheKey);
            assertNotNull(cachedContents);
            assertEquals(contents.size(), cachedContents.size());
            for (int i = 0; i < cachedContents.size(); i++) {
                assertEquals(contents.get(i), cachedContents.get(i));
            }
        } catch (Throwable t) {
            throw t;
        }
    }

    @Test
    void testGetContents_2() throws Throwable {
        String contentId = null;
        try {
            UserDetails guestUser = super.getUser(SystemConstants.GUEST_USER_NAME);
            MockContentListBean bean = new MockContentListBean();
            bean.setContentType("ART");
            assertTrue(bean.isCacheable());
            String cacheKey = BaseContentListHelper.buildCacheKey(bean, guestUser) + ExpiringContentListCache.KEY_SUFFIX;
            List<String> extractedContents = this._contentListHelper.getContentsId(bean, guestUser);
            List<String> cachedContents = this.cachedList(cacheKey);
            assertNotNull(cachedContents);
            assertEquals(extractedContents.size(), cachedContents.size());

            contentId = this.createMockContent();
            super.waitNotifyingThread();
            cachedContents = this.cachedList(cacheKey);
            assertNull(cachedContents);
            List<String> newExtractedContents = this._contentListHelper.getContentsId(bean, guestUser);
            cachedContents = this.cachedList(cacheKey);
            assertNotNull(cachedContents);
            assertEquals(newExtractedContents.size(), cachedContents.size());
            assertEquals(newExtractedContents.size(), extractedContents.size() + 1);
            for (int i = 0; i < cachedContents.size(); i++) {
                assertEquals(newExtractedContents.get(i), cachedContents.get(i));
            }
            assertTrue(newExtractedContents.contains(contentId));
        } catch (Throwable t) {
            throw t;
        } finally {
            this.deleteMockContent(contentId);
        }
    }

    @Test
    void testGetContentsGroup() throws Throwable {
        try {
            UserDetails guestUser = super.getUser(SystemConstants.GUEST_USER_NAME);
            MockContentListBean bean = new MockContentListBean();
            bean.setContentType("ART");
            assertTrue(bean.isCacheable());
            String cacheKey = BaseContentListHelper.buildCacheKey(bean, guestUser) + ExpiringContentListCache.KEY_SUFFIX;
            List<String> extractedContents = this._contentListHelper.getContentsId(bean, guestUser);
            List<String> cachedContents = this.cachedList(cacheKey);
            assertNotNull(cachedContents);
            assertEquals(extractedContents.size(), cachedContents.size());

            String cacheGroupId = JacmsSystemConstants.CONTENTS_ID_CACHE_GROUP_PREFIX + "ART";
            this._cacheInfoManager.flushGroup(ICacheInfoManager.DEFAULT_CACHE_NAME, cacheGroupId);
            cachedContents = this.cachedList(cacheKey);
            assertNull(cachedContents);

            extractedContents = this._contentListHelper.getContentsId(bean, guestUser);
            cachedContents = this.cachedList(cacheKey);
            assertNotNull(cachedContents);
            assertEquals(extractedContents.size(), cachedContents.size());
        } catch (Throwable t) {
            throw t;
        }
    }

    @Test
    void testGetContentsRefreshedAfterTimeToLiveWhenGroupRegistrationIsLost() throws Throwable {
        BaseContentListHelper helper = (BaseContentListHelper) this._contentListHelper;
        helper.setListCacheTtlSeconds(1L);
        String contentId = null;
        try {
            UserDetails guestUser = super.getUser(SystemConstants.GUEST_USER_NAME);
            MockContentListBean bean = new MockContentListBean();
            bean.setContentType("ART");
            List<String> before = this._contentListHelper.getContentsId(bean, guestUser);

            CacheManager springCacheManager = this.getApplicationContext().getBean(CacheManager.class);
            springCacheManager.getCache(ICacheInfoManager.CACHE_INFO_MANAGER_CACHE_NAME)
                    .evict(ICacheInfoManager.GROUP_CACHE_NAME_PREFIX + ICacheInfoManager.DEFAULT_CACHE_NAME);
            contentId = this.createMockContent();
            super.waitNotifyingThread();

            assertEquals(before.size(), this._contentListHelper.getContentsId(bean, guestUser).size(),
                    "the flush at publication does not reach a list whose registration is lost");
            Thread.sleep(1200L);
            List<String> after = this._contentListHelper.getContentsId(bean, guestUser);
            assertEquals(before.size() + 1, after.size());
            assertTrue(after.contains(contentId));
        } finally {
            helper.setListCacheTtlSeconds(null);
            this.deleteMockContent(contentId);
            this._cacheInfoManager.flushAll(ICacheInfoManager.DEFAULT_CACHE_NAME);
        }
    }

    @Test
    void testGetRenderedContentRefreshedAfterTimeToLiveWhenGroupRegistrationIsLost() throws Throwable {
        BaseContentDispenser dispenser = (BaseContentDispenser) this._contentDispenser;
        dispenser.setRenderCacheTtlSeconds(1L);
        RequestContext reqCtx = this.getRequestContext();
        String contentId = null;
        long modelId = 19731;
        try {
            ContentModel model = new ContentModel();
            model.setContentType("ART");
            model.setDescription("Test Content Model");
            model.setId((int) modelId);
            model.setContentShape("title=$content.Titolo.getText()");
            this._contentModelManager.addContentModel(model);
            contentId = this.publishCopyOfArt1("V1");
            assertTrue(this.render(contentId, modelId, reqCtx).contains("V1"));

            CacheManager springCacheManager = this.getApplicationContext().getBean(CacheManager.class);
            springCacheManager.getCache(ICacheInfoManager.CACHE_INFO_MANAGER_CACHE_NAME)
                    .evict(ICacheInfoManager.GROUP_CACHE_NAME_PREFIX + ICacheInfoManager.DEFAULT_CACHE_NAME);
            Content content = this._contentManager.loadContent(contentId, true);
            ((ITextAttribute) content.getAttribute("Titolo")).setText("V2", "en");
            this._contentManager.insertOnLineContent(content);
            super.waitNotifyingThread();

            assertTrue(this.render(contentId, modelId, reqCtx).contains("V1"),
                    "the flush at publication does not reach a render whose registration is lost");
            Thread.sleep(1200L);
            assertTrue(this.render(contentId, modelId, reqCtx).contains("V2"));
        } finally {
            dispenser.setRenderCacheTtlSeconds(null);
            this.deleteMockContentObject(contentId, modelId);
            this._cacheInfoManager.flushAll(ICacheInfoManager.DEFAULT_CACHE_NAME);
        }
    }

    //----------------------------------------------
    private String publishCopyOfArt1(String title) throws Throwable {
        Content content = this._contentManager.loadContent("ART1", false);
        content.setId(null);
        ((ITextAttribute) content.getAttribute("Titolo")).setText(title, "en");
        this._contentManager.insertOnLineContent(content);
        assertNotNull(content.getId());
        return content.getId();
    }

    private String render(String contentId, long modelId, RequestContext reqCtx) {
        ContentRenderizationInfo info = this._contentDispenser.getRenderizationInfo(contentId, modelId, "en", reqCtx);
        assertNotNull(info);
        return info.getCachedRenderedContent();
    }

    private List<String> cachedList(String cacheKey) {
        Object cached = this._cacheInfoManager.getFromCache(ICacheInfoManager.DEFAULT_CACHE_NAME, cacheKey);
        return (cached instanceof ExpiringContentListCache.Entry)
                ? ((ExpiringContentListCache.Entry) cached).getContentsId() : null;
    }

    protected String createMockContent() throws Throwable {
        Content content = this._contentManager.loadContent("ART1", false);
        content.setId(null);
        this._contentManager.insertOnLineContent(content);
        String id = content.getId();
        assertNotNull(id);
        return id;
    }

    protected void deleteMockContent(String contentId) throws Throwable {
        Content content = this._contentManager.loadContent(contentId, true);
        if (null != content) {
            this._contentManager.removeOnLineContent(content);
            this._contentManager.deleteContent(content);
            assertNull(this._contentManager.loadContent(contentId, false));
        }
    }

    protected long createMockContentModel() throws Throwable {
        ContentModel contentModel = this._contentModelManager.getContentModel(2);
        contentModel.setId(200);
        contentModel.setDescription("Test Content Model");
        this._contentModelManager.addContentModel(contentModel);
        return contentModel.getId();
    }

    protected void deleteMockContentObject(String contentId, long modelId) throws Throwable {
        this.deleteMockContent(contentId);
        ContentModel contentModel = this._contentModelManager.getContentModel(modelId);
        if (null != contentModel) {
            this._contentModelManager.removeContentModel(contentModel);
        }
    }

    @BeforeEach
    private void init() throws Exception {
        try {
            this._contentDispenser = (IContentDispenser) this.getService(JacmsSystemConstants.CONTENT_DISPENSER_MANAGER);
            this._contentManager = (IContentManager) this.getService(JacmsSystemConstants.CONTENT_MANAGER);
            this._contentModelManager = (IContentModelManager) this.getService(JacmsSystemConstants.CONTENT_MODEL_MANAGER);
            this._cacheInfoManager = (CacheInfoManager) this.getService(SystemConstants.CACHE_INFO_MANAGER);
            this._contentListHelper = (IContentListHelper) this.getApplicationContext().getBean(JacmsSystemConstants.BASE_CONTENT_LIST_HELPER);
        } catch (Throwable t) {
            throw new Exception(t);
        }
    }

    private IContentDispenser _contentDispenser;
    private IContentManager _contentManager;
    private IContentModelManager _contentModelManager;
    private CacheInfoManager _cacheInfoManager;
    private IContentListHelper _contentListHelper;

}
