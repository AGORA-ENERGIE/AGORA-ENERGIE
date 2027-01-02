package fr.ensta.agoraenergie.market.core;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Horloge de test réglable manuellement (pour tester l'expiration sans attendre).
 */
public final class MutableClock extends Clock {

    private Instant now;

    /**
     * @param start instant initial
     */
    public MutableClock(Instant start) {
        this.now = start;
    }

    /**
     * @param duration durée à ajouter
     */
    public synchronized void advance(Duration duration) {
        now = now.plus(duration);
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public synchronized Instant instant() {
        return now;
    }
}
