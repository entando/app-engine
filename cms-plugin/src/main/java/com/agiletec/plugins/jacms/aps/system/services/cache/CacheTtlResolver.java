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
package com.agiletec.plugins.jacms.aps.system.services.cache;

import org.entando.entando.ent.util.EntLogging.EntLogFactory;
import org.entando.entando.ent.util.EntLogging.EntLogger;

/**
 * Resolves the time to live, in seconds, of a CMS cache whose entries carry their own expiry: the value configured on
 * the bean, else the system property, else the environment variable of the same name, else the default. A value of
 * zero or less means "do not cache".
 */
public final class CacheTtlResolver {

    private static final EntLogger logger = EntLogFactory.getSanitizedLogger(CacheTtlResolver.class);

    private CacheTtlResolver() {
    }

    public static long resolveTtlSeconds(Long override, String propertyName, long defaultSeconds) {
        if (null != override) {
            return override;
        }
        String value = System.getProperty(propertyName);
        if (null == value || value.trim().isEmpty()) {
            value = System.getenv(propertyName);
        }
        if (null == value || value.trim().isEmpty()) {
            return defaultSeconds;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            logger.warn("Invalid value '{}' of {}: using {}", value, propertyName, defaultSeconds);
            return defaultSeconds;
        }
    }

}
