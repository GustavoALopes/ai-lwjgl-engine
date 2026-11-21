package dev.aether.scene;

import dev.aether.ecs.Component;
import dev.aether.ecs.Entity;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Immutable configuration with a read-only snapshot of the last proximity pass. No UI dependencies. */
public final class ProximitySensor implements Component {
    private final EntitySelector observer;
    private final EntitySelector candidates;
    private final double radius;
    private final double exitRadius;
    private transient Entity source;
    private transient List<Match> matches = List.of();

    public record Match(Entity entity, double distance) {
        public Match {
            Objects.requireNonNull(entity, "entity");
            if (!Double.isFinite(distance) || distance < 0) throw new IllegalArgumentException("Invalid distance");
        }
    }

    public ProximitySensor(EntitySelector observer, EntitySelector candidates, double radius, double exitRadius) {
        this.observer = Objects.requireNonNull(observer, "observer");
        this.candidates = Objects.requireNonNull(candidates, "candidates");
        if (!Double.isFinite(radius) || radius < 0 || !Double.isFinite(exitRadius) || exitRadius < radius)
            throw new IllegalArgumentException("Radii must be finite, non-negative and exitRadius >= radius");
        this.radius = radius;
        this.exitRadius = exitRadius;
    }

    public EntitySelector observer() { return observer; }
    public EntitySelector candidates() { return candidates; }
    public double radius() { return radius; }
    public double exitRadius() { return exitRadius; }
    public Optional<Entity> source() { return Optional.ofNullable(source); }
    /** Creation order, deliberately not ranked by gameplay relevance. */
    public List<Match> matches() { return matches; }
    public boolean isNear() { return !matches.isEmpty(); }

    void publish(Entity source, List<Match> matches) {
        this.source = source;
        this.matches = List.copyOf(matches);
    }
}
