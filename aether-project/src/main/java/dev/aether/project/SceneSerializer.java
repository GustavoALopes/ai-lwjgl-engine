package dev.aether.project;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.Strictness;
import dev.aether.ecs.Entity;
import dev.aether.math.Vec3;
import dev.aether.render.MeshRenderer;
import dev.aether.render.ModelMesh;
import dev.aether.scene.Tags;
import dev.aether.scene.Transform;
import dev.aether.scene.EntitySelector;
import dev.aether.scene.ProximitySensor;
import dev.aether.game.Prompt;
import dev.aether.game.NearbyPromptScript;
import dev.aether.script.ScriptComponent;
import dev.aether.state.StateGraph;
import dev.aether.state.StateMachine;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Editor-authored scene overrides; module systems and components stay owned by the module. */
public final class SceneSerializer {
    @FunctionalInterface
    public interface ModelLoader { ModelMesh load(Path file) throws IOException; }
    private final ModelLoader modelLoader;

    public SceneSerializer() {
        this(file -> { throw new IOException("This host has no OBJ model loader configured: " + file); });
    }

    public SceneSerializer(ModelLoader modelLoader) { this.modelLoader = Objects.requireNonNull(modelLoader, "modelLoader"); }
    private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).setPrettyPrinting().create();
    private record Entry(long baseId, String name, boolean deleted, Transform transform,
                         List<String> tags, MeshRenderer mesh, Prompt prompt, SensorData proximity,
                         Boolean nearbyPromptScript, StateGraph stateGraph, Boolean stateMachinePresent) { }
    /** Persist configuration only, never runtime proximity matches or script instances. */
    private record SensorData(EntitySelector observer, EntitySelector candidates, double radius, double exitRadius) {
        ProximitySensor component() { return new ProximitySensor(observer, candidates, radius, exitRadius); }
        static SensorData of(ProximitySensor sensor) {
            return new SensorData(sensor.observer(), sensor.candidates(), sensor.radius(), sensor.exitRadius());
        }
    }
    private record Scene(int formatVersion, List<Entry> entities) { }

    public Path sceneFile(ProjectSession session) {
        Objects.requireNonNull(session, "session");
        var project = session.project().orElseThrow(() -> new IllegalStateException("Open a project before saving a scene"));
        return project.directory().resolve(project.manifestFile().getFileName() + ".scene.json");
    }

    public void save(ProjectSession session) throws IOException {
        requireIdle(session);
        var world = session.world();
        var entries = new ArrayList<Entry>();
        for (Entity entity : session.sceneBaseline()) {
            if (!world.exists(entity)) entries.add(new Entry(entity.id(), null, true, null, null, null, null, null, null, null, null));
        }
        for (Entity entity : world.entities()) {
            boolean base = session.sceneBaseline().contains(entity);
            if (!base) {
                for (var component : world.componentsOf(entity)) {
                    if (!(component instanceof Transform || component instanceof Tags
                            || component instanceof MeshRenderer || component instanceof ModelMesh
                            || component instanceof Prompt || component instanceof ProximitySensor
                            || component instanceof StateMachine || component instanceof dev.aether.render.Opacity
                            || component instanceof ScriptComponent script && script.script() instanceof NearbyPromptScript))
                        throw new IOException("Cannot save unsupported authored component: " + component.getClass().getSimpleName());
                }
                if (world.get(entity, ModelMesh.class).isPresent()
                        && !world.get(entity, MeshRenderer.class).map(m -> m.materialId().equals("imported/obj")).orElse(false))
                    throw new IOException("Authored model must reference an imported OBJ asset");
            }
            var entry = new Entry(base ? entity.id() : 0, world.nameOf(entity), false,
                    world.get(entity, Transform.class).orElse(null),
                    world.get(entity, Tags.class).map(t -> List.copyOf(t.values())).orElse(null),
                    base ? null : world.get(entity, MeshRenderer.class).orElse(null),
                    world.get(entity, Prompt.class).orElse(null),
                    world.get(entity, ProximitySensor.class).map(SensorData::of).orElse(null),
                    world.get(entity, ScriptComponent.class).filter(script -> script.script() instanceof NearbyPromptScript)
                            .map(script -> true).orElse(false),
                    world.get(entity, StateMachine.class).map(StateMachine::graph).orElse(null),
                    world.get(entity, StateMachine.class).isPresent());
            validate(entry);
            entries.add(entry);
        }
        String json = JSON.toJson(new Scene(1, List.copyOf(entries))) + "\n";
        Path destination = sceneFile(session);
        Path temporary = Files.createTempFile(destination.getParent(), ".aether-scene-", ".tmp");
        try {
            Files.writeString(temporary, json);
            try {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally { Files.deleteIfExists(temporary); }
    }

    void loadIfPresent(ProjectSession session) throws IOException {
        Path file = sceneFile(session);
        if (!Files.exists(file)) return;
        requireIdle(session);
        try {
            Scene scene = JSON.fromJson(Files.readString(file), Scene.class);
            if (scene == null || scene.formatVersion() != 1 || scene.entities() == null)
                throw new IllegalArgumentException("Unsupported or incomplete scene");
            Set<Long> seen = new HashSet<>();
            for (Entry entry : scene.entities()) {
                validate(entry);
                if (entry.baseId() != 0 && (!seen.add(entry.baseId())
                        || !session.sceneBaseline().contains(new Entity(entry.baseId()))))
                    throw new IllegalArgumentException("Scene no longer matches the game module entity " + entry.baseId());
                Entity entity = entry.baseId() == 0 ? session.world().create(entry.name()) : new Entity(entry.baseId());
                if (entry.deleted()) { session.world().destroy(entity); continue; }
                session.world().rename(entity, entry.name());
                if (entry.transform() != null) session.world().add(entity, entry.transform());
                if (entry.tags() != null) session.world().add(entity, new Tags(new LinkedHashSet<>(entry.tags())));
                if (entry.prompt() != null) session.world().add(entity, entry.prompt());
                if (entry.proximity() != null) session.world().add(entity, entry.proximity().component());
                if (entry.stateGraph() != null) session.world().add(entity, new StateMachine(entry.stateGraph()));
                else if (Boolean.FALSE.equals(entry.stateMachinePresent())) session.world().remove(entity, StateMachine.class);
                if (Boolean.TRUE.equals(entry.nearbyPromptScript()))
                    session.world().add(entity, new ScriptComponent(new NearbyPromptScript()));
                else if (Boolean.FALSE.equals(entry.nearbyPromptScript())
                        && session.world().get(entity, ScriptComponent.class)
                                .map(script -> script.script() instanceof NearbyPromptScript).orElse(false))
                    session.world().remove(entity, ScriptComponent.class);
                if (entry.mesh() != null) {
                    var mesh = entry.mesh();
                    if (mesh.materialId().equals("imported/obj")) {
                        Path relative = Path.of(mesh.meshId());
                        if (relative.isAbsolute() || relative.normalize().startsWith(".."))
                            throw new IOException("Model must be inside project assets");
                        Path root = session.assetDirectory().toRealPath();
                        Path model = root.resolve(relative).toRealPath();
                        if (!model.startsWith(root)) throw new IOException("Model resolves outside project assets");
                        session.world().add(entity, modelLoader.load(model));
                    }
                    session.world().add(entity, mesh);
                }
            }
        } catch (RuntimeException exception) {
            throw new IOException("Invalid scene " + file + ": " + exception.getMessage(), exception);
        }
    }

    private static void validate(Entry entry) {
        if (entry == null || entry.baseId() < 0 || (entry.deleted() && entry.baseId() == 0))
            throw new IllegalArgumentException("Invalid scene entity");
        if (entry.deleted()) return;
        if (entry.name() == null || entry.name().isBlank()) throw new IllegalArgumentException("Missing entity name");
        if (entry.transform() != null) {
            finite(entry.transform().position()); finite(entry.transform().rotationDegrees()); finite(entry.transform().scale());
        }
        if (entry.tags() != null) new Tags(new LinkedHashSet<>(entry.tags()));
        if (entry.proximity() != null) entry.proximity().component();
        if (entry.stateGraph() != null) new StateMachine(entry.stateGraph());
    }

    private static void finite(Vec3 v) {
        if (v == null || !Double.isFinite(v.x()) || !Double.isFinite(v.y()) || !Double.isFinite(v.z()))
            throw new IllegalArgumentException("Transform must be finite");
    }

    private static void requireIdle(ProjectSession session) {
        Objects.requireNonNull(session, "session");
        if (session.state() == ProjectSession.State.CLOSED || session.world().isUpdating())
            throw new IllegalStateException("Scene persistence requires an open session between updates");
    }
}
