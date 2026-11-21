package dev.aether.scene;

import dev.aether.ecs.Entity;
import dev.aether.ecs.World;
import dev.aether.ecs.WorldSystem;
import java.util.ArrayList;
import java.util.HashSet;

/** Senses committed transforms at the start of a tick, before scripts. Never changes scene structure. */
public final class ProximitySystem implements WorldSystem {
    @Override public void update(World world, double deltaSeconds) {
        for (var sensor : world.view(ProximitySensor.class).values()) {
            var source = sensor.observer().firstPositioned(world).orElse(null);
            var previous = new HashSet<Entity>();
            if (sensor.source().filter(entity -> entity.equals(source)).isPresent())
                sensor.matches().forEach(match -> previous.add(match.entity()));
            var matches = new ArrayList<ProximitySensor.Match>();
            if (source != null) {
                var origin = world.get(source, Transform.class).orElseThrow().position();
                for (var candidate : sensor.candidates().resolve(world)) {
                    if (source.equals(candidate)) continue;
                    var transform = world.get(candidate, Transform.class).orElse(null);
                    if (transform == null) continue;
                    var p = transform.position();
                    double distance = Math.hypot(Math.hypot(p.x() - origin.x(), p.y() - origin.y()), p.z() - origin.z());
                    if (Double.isFinite(distance) && distance <= (previous.contains(candidate) ? sensor.exitRadius() : sensor.radius()))
                        matches.add(new ProximitySensor.Match(candidate, distance));
                }
            }
            sensor.publish(source, matches);
        }
    }
}
