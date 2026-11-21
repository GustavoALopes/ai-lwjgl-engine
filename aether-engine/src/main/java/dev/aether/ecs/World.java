package dev.aether.ecs;

import java.util.*;

/**
 * Ordered ECS world with safe deferred mutations while systems are executing.
 */
public final class World implements AutoCloseable {
    private final Map<Long, String> entities = new LinkedHashMap<>();
    private final Set<Long> allocated = new HashSet<>();
    private final Map<Class<?>, Map<Long, Component>> components = new LinkedHashMap<>();
    private final List<WorldSystem> systems = new ArrayList<>();
    private final List<Runnable> pending = new ArrayList<>();
    private long nextId = 1;
    private boolean updating;
    private boolean closing;
    private boolean closed;

    public Entity create(String name) {
        requireOpen();
        validateName(name);
        Entity e = new Entity(nextId++);
        allocated.add(e.id());
        mutate(() -> entities.put(e.id(), name));
        return e;
    }

    public void destroy(Entity e) {
        requireKnown(e);
        mutate(() -> {
            allocated.remove(e.id());
            entities.remove(e.id());
            components.values().forEach(s -> s.remove(e.id()));
        });
    }

    public <T extends Component> void add(Entity e, T c) {
        requireKnown(e);
        Objects.requireNonNull(c);
        mutate(() -> components.computeIfAbsent(c.getClass(), x -> new LinkedHashMap<>()).put(e.id(), c));
    }

    public <T extends Component> Optional<T> get(Entity e, Class<T> type) {
        return Optional.ofNullable(type.cast(components.getOrDefault(type, Map.of()).get(e.id())));
    }

    /** Removes a component, deferring the structural change during system iteration. */
    public <T extends Component> void remove(Entity e, Class<T> type) {
        requireKnown(e);
        Objects.requireNonNull(type, "type");
        mutate(() -> {
            var byEntity = components.get(type);
            if (byEntity != null) byEntity.remove(e.id());
        });
    }

    /**
     * Returns an immutable, registration-ordered snapshot of an entity's
     * components.
     */
    public List<Component> componentsOf(Entity e) {
        requireKnown(e);
        List<Component> result = new ArrayList<>();
        components.values().forEach(byEntity -> {
            Component component = byEntity.get(e.id());
            if (component != null)
                result.add(component);
        });
        return List.copyOf(result);
    }

    public <T extends Component> Map<Entity, T> view(Class<T> type) {
        Map<Entity, T> r = new LinkedHashMap<>();
        components.getOrDefault(type, Map.of()).forEach((id, c) -> {
            if (entities.containsKey(id))
                r.put(new Entity(id), type.cast(c));
        });
        return Collections.unmodifiableMap(r);
    }

    public List<Entity> entities() {
        return List.copyOf(entities.keySet().stream().map(Entity::new).toList());
    }

    public String nameOf(Entity e) {
        requireKnown(e);
        return entities.get(e.id());
    }

    /**
     * Renames an entity, deferring the structural write when called from a system
     * update.
     */
    public void rename(Entity e, String name) {
        requireKnown(e);
        validateName(name);
        mutate(() -> entities.put(e.id(), name));
    }

    public boolean exists(Entity e) {
        return e != null && entities.containsKey(e.id());
    }

    public int entityCount() {
        return entities.size();
    }

    public void addSystem(WorldSystem s) {
        requireOpen();
        if (closing)
            throw new IllegalStateException("World is closing");
        systems.add(Objects.requireNonNull(s));
    }

    public void update(double dt) {
        requireOpen();
        if (closing)
            throw new IllegalStateException("World is closing");
        if (!Double.isFinite(dt) || dt < 0)
            throw new IllegalArgumentException("deltaSeconds must be finite and non-negative");
        if (updating)
            throw new IllegalStateException("Nested update");
        updating = true;
        try {
            for (WorldSystem s : List.copyOf(systems))
                s.update(this, dt);
        } finally {
            updating = false;
            pending.forEach(Runnable::run);
            pending.clear();
        }
    }

    private void mutate(Runnable r) {
        requireOpen();
        if (updating)
            pending.add(r);
        else
            r.run();
    }

    private void requireKnown(Entity e) {
        requireOpen();
        if (e == null || !allocated.contains(e.id()))
            throw new IllegalArgumentException("Unknown entity: " + e);
    }

    private static void validateName(String name) {
        if (name == null || name.isBlank())
            throw new IllegalArgumentException("Entity name must not be blank");
    }

    /** Closes systems in reverse registration order, then releases all world state. */
    @Override
    public void close() {
        if (closed || closing)
            return;
        if (updating)
            throw new IllegalStateException("Cannot close a world during update");
        closing = true;
        RuntimeException failure = null;
        try {
            for (int index = systems.size() - 1; index >= 0; index--) {
                try {
                    systems.get(index).close(this);
                } catch (RuntimeException exception) {
                    if (failure == null)
                        failure = new IllegalStateException("Failed to close world systems");
                    failure.addSuppressed(exception);
                }
            }
        } finally {
            systems.clear();
            components.clear();
            entities.clear();
            allocated.clear();
            pending.clear();
            closed = true;
            closing = false;
        }
        if (failure != null)
            throw failure;
    }

    public boolean isUpdating() {
        return updating;
    }

    private void requireOpen() {
        if (closed)
            throw new IllegalStateException("World is closed");
    }
}
