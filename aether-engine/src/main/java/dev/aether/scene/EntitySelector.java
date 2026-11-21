package dev.aether.scene;

import dev.aether.ecs.Entity;
import dev.aether.ecs.World;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Scene-safe reference, resolved in entity creation order. Names and tags are case-sensitive. */
public record EntitySelector(Kind kind, String value) {
    public enum Kind { NAME, TAG }

    public EntitySelector {
        Objects.requireNonNull(kind, "kind");
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Selector value must not be blank");
    }

    public static EntitySelector named(String name) { return new EntitySelector(Kind.NAME, name); }
    public static EntitySelector tagged(String tag) { return new EntitySelector(Kind.TAG, tag); }

    public List<Entity> resolve(World world) {
        Objects.requireNonNull(world, "world");
        return world.entities().stream().filter(entity -> kind == Kind.NAME
                ? world.nameOf(entity).equals(value)
                : world.get(entity, Tags.class).map(tags -> tags.values().contains(value)).orElse(false)).toList();
    }

    /** First matching entity with a position; unpositioned entities cannot act as spatial anchors. */
    public Optional<Entity> firstPositioned(World world) {
        return resolve(world).stream().filter(entity -> world.get(entity, Transform.class).isPresent()).findFirst();
    }
}
