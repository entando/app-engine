/*
 * Copyright 2015-Present Entando S.r.l. (http://www.entando.com) All rights reserved.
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
package org.entando.entando.aps.system.services.cache;

import org.entando.entando.aps.system.services.IFeatureFlag;

/**
 * Activable Feature: a cache that keeps the index of its groups (group -> keys) by itself, safe when several
 * application instances share the cache.
 * <p>
 * Enabled with the tag {@code CACHE_GROUPS} in {@code ENTANDO_FEATURE_FLAGS}. The tag
 * {@code CACHE_GROUPS_LEGACY_FLUSH} also flushes the group registered in the legacy map of
 * {@link ICacheInfoManager#CACHE_INFO_MANAGER_CACHE_NAME}.
 */
public interface IFCacheWithGroups extends IFeatureFlag {

    boolean CACHE_GROUPS_ENABLED = IFeatureFlag.readEnablementStatus("CACHE_GROUPS");

    boolean CACHE_GROUPS_LEGACY_FLUSH_ENABLED = IFeatureFlag.readEnablementStatus("CACHE_GROUPS_LEGACY_FLUSH");

    /**
     * Registers an entry of this cache, already put, in each group; concurrent registrations are never lost.
     */
    void addToGroups(String key, String[] groups);

    /**
     * Removes every entry registered in the group and forgets the group; a key registered during the flush is either
     * removed by it or kept for the next one.
     */
    void flushGroup(String group);

    @Override
    default boolean isEnabled() {
        return CACHE_GROUPS_ENABLED;
    }
}
