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

import java.util.List;
import java.util.Set;

import org.entando.entando.aps.system.services.cache.ICacheInfoManager;
import org.entando.entando.ent.util.EntLogging.EntLogger;
import org.entando.entando.ent.util.EntLogging.EntLogFactory;

import org.entando.entando.ent.exception.EntException;
import com.agiletec.aps.system.ApsSystemUtils.ApsDeepDebug;
import com.agiletec.aps.system.services.authorization.IAuthorizationManager;
import com.agiletec.aps.system.services.group.Group;
import com.agiletec.aps.system.services.lang.ILangManager;
import com.agiletec.aps.system.services.user.UserDetails;
import com.agiletec.plugins.jacms.aps.system.JacmsSystemConstants;
import com.agiletec.plugins.jacms.aps.system.services.cache.CacheTtlResolver;
import com.agiletec.plugins.jacms.aps.system.services.cache.CmsCacheWrapperManager;
import com.agiletec.plugins.jacms.aps.system.services.content.IContentManager;
import com.agiletec.plugins.jacms.aps.system.services.content.model.Content;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.function.LongSupplier;
import org.apache.commons.codec.digest.DigestUtils;

/**
 * Return informations of content authorization
 *
 * @author E.Santoboni
 */
public class ContentAuthorizationHelper implements IContentAuthorizationHelper {

    public static final String AUTH_INFO_CACHE_TTL_PROPERTY = "CMS_AUTH_INFO_CACHE_TTL_SECONDS";
    public static final long DEFAULT_AUTH_INFO_CACHE_TTL_SECONDS = 60L;
    public static final String DEBUG_TAG = "auth-info-cache";

    private static final EntLogger _logger = EntLogFactory.getSanitizedLogger(ContentAuthorizationHelper.class);

    @Override
    public boolean isAuth(UserDetails user, Content content) throws EntException {
        if (null == content) {
            _logger.error("Null content");
            return false;
        } else if (Content.STATUS_NEW.equals(content.getStatus()) && null == content.getMainGroup()) {
            return true;
        }
        return this.getAuthorizationManager().isAuth(user, content);
    }

    @Override
    public boolean isAuth(UserDetails user, PublicContentAuthorizationInfo info) throws EntException {
        List<Group> userGroups = this.getAuthorizationManager().getUserGroups(user);
        return info.isUserAllowed(userGroups);
    }

    @Override
    public boolean isAuth(UserDetails user, String contentId, boolean publicVersion) throws EntException {
        if (publicVersion) {
            PublicContentAuthorizationInfo authorizationInfo = this.getAuthorizationInfo(contentId);
            return this.isAuth(user, authorizationInfo);
        }
        Content content = this.getContentManager().loadContent(contentId, publicVersion);
        return this.isAuth(user, content);
    }

    protected boolean isAuth(UserDetails user, Set<String> groupCodes) throws EntException {
        if (null == user) {
            _logger.error("Null user");
            return false;
        }
        return this.getAuthorizationManager().isAuth(user, groupCodes);
    }

    @Override
    public boolean isAuthToEdit(UserDetails user, Content content) throws EntException {
        if (null == content) {
            _logger.error("Null content");
            return false;
        } else if (Content.STATUS_NEW.equals(content.getStatus()) && null == content.getMainGroup()) {
            return true;
        }
        String mainGroupName = content.getMainGroup();
        return this.isAuthToEdit(user, mainGroupName);
    }

    @Override
    public boolean isAuthToEdit(UserDetails user, PublicContentAuthorizationInfo info) throws EntException {
        String mainGroupName = info.getMainGroup();
        return this.isAuthToEdit(user, mainGroupName);
    }

    private boolean isAuthToEdit(UserDetails user, String mainGroupName) throws EntException {
        if (null == user) {
            _logger.error("Null user");
            return false;
        }
        return (this.getAuthorizationManager().isAuthOnPermission(user, JacmsSystemConstants.PERMISSION_EDIT_CONTENTS)
                && this.getAuthorizationManager().isAuthOnGroup(user, mainGroupName));
    }

    @Override
    public boolean isAuthToEdit(UserDetails user, String contentId, boolean publicVersion) throws EntException {
        Content content = this.getContentManager().loadContent(contentId, publicVersion);
        return this.isAuth(user, content);
    }

    @Override
    public PublicContentAuthorizationInfo getAuthorizationInfo(String contentId) {
        return this.getAuthorizationInfo(contentId, true);
    }

    @Override
    public PublicContentAuthorizationInfo getAuthorizationInfo(String contentId, boolean cacheable) {
        return this.getAuthorizationInfo(contentId, cacheable, System::currentTimeMillis);
    }

    PublicContentAuthorizationInfo getAuthorizationInfo(String contentId, boolean cacheable, LongSupplier clock) {
        long ttlSeconds = cacheable ? this.resolveAuthInfoCacheTtlSeconds() : 0L;
        boolean useCache = ttlSeconds > 0;
        long now = clock.getAsLong();
        String cacheKey = JacmsSystemConstants.CONTENT_AUTH_INFO_CACHE_PREFIX + contentId;
        boolean expired = false;
        if (useCache) {
            Object cached = this.getCacheInfoManager().getFromCache(ICacheInfoManager.DEFAULT_CACHE_NAME, cacheKey);
            if (cached instanceof PublicContentAuthorizationInfo) {
                PublicContentAuthorizationInfo cachedInfo = (PublicContentAuthorizationInfo) cached;
                if (now < cachedInfo.getExpiresAt()) {
                    debug("hit", cacheKey, cachedInfo.getExpiresAt() - now);
                    return cachedInfo;
                }
                expired = true;
            }
        }
        PublicContentAuthorizationInfo authInfo = null;
        try {
            Content content = this.getContentManager().loadContent(contentId, true);
            if (null == content) {
                _logger.debug("public content {} doesn't exist", contentId);
                return null;
            }
            authInfo = new PublicContentAuthorizationInfo(content, this.getLangManager().getLangs());
            if (useCache) {
                authInfo.setExpiresAt(now + ttlSeconds * 1000L);
                String[] groups = CmsCacheWrapperManager.getContentCacheGroups(contentId);
                this.getCacheInfoManager().putInCache(ICacheInfoManager.DEFAULT_CACHE_NAME, cacheKey, authInfo, groups);
                debug(expired ? "expired-refresh" : "miss", cacheKey, ttlSeconds * 1000L);
            }
        } catch (Throwable t) {
            _logger.error("error in getAuthorizationInfo for content {}", contentId, t);
        }
        return authInfo;
    }

    protected long resolveAuthInfoCacheTtlSeconds() {
        return CacheTtlResolver.resolveTtlSeconds(this.authInfoCacheTtlSeconds, AUTH_INFO_CACHE_TTL_PROPERTY,
                DEFAULT_AUTH_INFO_CACHE_TTL_SECONDS);
    }

    /**
     * @param authInfoCacheTtlSeconds time to live of the cached info; null uses {@link #AUTH_INFO_CACHE_TTL_PROPERTY}
     */
    public void setAuthInfoCacheTtlSeconds(Long authInfoCacheTtlSeconds) {
        this.authInfoCacheTtlSeconds = authInfoCacheTtlSeconds;
    }

    private static void debug(String event, String key, long millis) {
        if (ApsDeepDebug.isTagEnabled(DEBUG_TAG)) {
            ApsDeepDebug.print(DEBUG_TAG, event + " key#" + DigestUtils.sha256Hex(key).substring(0, 12)
                    + " remainingOrTtlMillis=" + millis);
        }
    }

    protected IContentManager getContentManager() {
        return _contentManager;
    }

    public void setContentManager(IContentManager contentManager) {
        this._contentManager = contentManager;
    }

    protected ILangManager getLangManager() {
        return _langManager;
    }

    public void setLangManager(ILangManager langManager) {
        this._langManager = langManager;
    }

    protected IAuthorizationManager getAuthorizationManager() {
        return _authorizationManager;
    }

    public void setAuthorizationManager(IAuthorizationManager authorizationManager) {
        this._authorizationManager = authorizationManager;
    }

    public ICacheInfoManager getCacheInfoManager() {
        return cacheInfoManager;
    }
    @Autowired
    public void setCacheInfoManager(ICacheInfoManager cacheInfoManager) {
        this.cacheInfoManager = cacheInfoManager;
    }

    private IContentManager _contentManager;
    private ILangManager _langManager;
    private IAuthorizationManager _authorizationManager;
    private ICacheInfoManager cacheInfoManager;
    private Long authInfoCacheTtlSeconds;

}
