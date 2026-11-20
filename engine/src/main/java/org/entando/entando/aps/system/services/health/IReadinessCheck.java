package org.entando.entando.aps.system.services.health;

/**
 * A dependency reported by the readiness endpoint.
 */
public interface IReadinessCheck {

    String getName();

    /**
     * @return true when the dependency can serve requests; never throws
     */
    boolean isReady();
}
