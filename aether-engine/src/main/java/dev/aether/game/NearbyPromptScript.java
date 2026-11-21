package dev.aether.game;

import dev.aether.ecs.Entity;
import dev.aether.ecs.World;
import dev.aether.scene.ProximitySensor;
import dev.aether.script.Script;
import java.util.Comparator;
import java.util.Optional;

/** Optional default UI policy. Replace this script for world-state-dependent text and visibility. */
public final class NearbyPromptScript implements Script {
    public static Optional<Entity> nearest(World world, Entity entity) {
        return world.get(entity, ProximitySensor.class).stream().flatMap(sensor -> sensor.matches().stream())
                .filter(match -> world.exists(match.entity()))
                .min(Comparator.comparingDouble(ProximitySensor.Match::distance).thenComparingLong(match -> match.entity().id()))
                .map(ProximitySensor.Match::entity);
    }

    @Override public void onUpdate(World world, Entity entity, double dt) {
        world.get(entity, Prompt.class).ifPresent(prompt -> {
            boolean visible = nearest(world, entity).isPresent();
            var sensor = world.get(entity, ProximitySensor.class).orElse(null);
            if (sensor != null) {
                var observer = sensor.observer().firstPositioned(world).orElse(null);
                if (observer != null) {
                    var machine = world.get(observer, dev.aether.state.StateMachine.class).orElse(null);
                    if (machine != null) visible &= machine.accepts(prompt.text());
                }
            }
            if (visible != prompt.visible()) world.add(entity, prompt.withVisible(visible));
        });
    }
}
