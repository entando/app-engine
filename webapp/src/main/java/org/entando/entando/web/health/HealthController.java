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
package org.entando.entando.web.health;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.entando.entando.aps.system.services.health.IHealthService;
import org.entando.entando.aps.system.services.health.IReadinessCheck;
import org.entando.entando.aps.system.services.tenants.ITenantService;
import org.entando.entando.aps.system.services.tenants.TenantService;
import org.entando.entando.ent.util.EntLogging.EntLogFactory;
import org.entando.entando.ent.util.EntLogging.EntLogger;
import org.entando.entando.web.tenant.model.TenantStatsAndStatusesDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping(value = "/health")
public class HealthController {

    private final IHealthService healthService;
    private final ITenantService tenantService;
    private boolean isExtendedCheck;
    private List<IReadinessCheck> readinessChecks = new ArrayList<>();

    @Autowired
    public HealthController(IHealthService healthService, ITenantService tenantService, @Value("${entando.app.engine.health.check.type:standard}") String checkDb) {
        this.healthService = healthService;
        this.tenantService = tenantService;
        this.isExtendedCheck = StringUtils.equalsIgnoreCase(checkDb, "extended");
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> isHealthy(@RequestParam(required = false, name = "showTenantsStats") Optional<Boolean> showTenantsStats) {
        return showTenantsStats
                .filter(Boolean::booleanValue)
                .map(b -> {
                    TenantStatsAndStatusesDto d = tenantService.getTenantStatsAndStatuses();
                    return ResponseEntity.status(getStatus())
                        .body(HealthDto.builder().mandatory(d.getMandatoryStatuses())
                                .additionals(d.getAdditionalStatuses()).stats(d.getStats()).build());})
                .orElse(new ResponseEntity<>(getStatus()));
    }

    @Autowired(required = false)
    public void setReadinessChecks(List<IReadinessCheck> readinessChecks) {
        this.readinessChecks = new ArrayList<>(readinessChecks);
    }

    @GetMapping(value = "/readiness", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReadinessDto> isReady() {
        Map<String, Boolean> checks = new LinkedHashMap<>();
        checks.put("database", this.healthService.isHealthy());
        for (IReadinessCheck check : this.readinessChecks) {
            checks.put(check.getName(), check.isReady());
        }
        HttpStatus status = checks.containsValue(false) ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.OK;
        return ResponseEntity.status(status).body(new ReadinessDto(checks));
    }

    private HttpStatus getStatus(){
        if(isExtendedCheck) {
            log.debug("health check with db");
            return this.healthService.isHealthy() ? HttpStatus.OK : HttpStatus.INTERNAL_SERVER_ERROR;
        } else {
            log.debug("health check standard");
            return HttpStatus.OK;
        }
    }
}