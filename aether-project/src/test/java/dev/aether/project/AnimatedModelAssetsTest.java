package dev.aether.project;

import dev.aether.animation.AnimatedModel;
import dev.aether.math.Vec3;
import dev.aether.render.ModelMesh;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AnimatedModelAssetsTest {
    @TempDir Path directory;
    private AnimatedModel model() {
        return new AnimatedModel(List.of(new AnimatedModel.Node("root",-1,new Matrix4f())),
                List.of(new AnimatedModel.Part(new ModelMesh.Part(new float[24],Vec3.ZERO),0,List.of(),new int[12],new float[12])),List.of());
    }
    private Path manifest() throws IOException {
        Files.createDirectories(directory.resolve("assets")); Files.writeString(directory.resolve("assets/player.glb"),"fixture");
        Path manifest = directory.resolve("Game.aetherproj");
        new ProjectSerializer().write(manifest,ProjectConfig.create("Game",Path.of("assets")));
        return manifest;
    }

    @Test void injectsCpuLoaderCachesWithinSessionAndReloadsForNewSession() throws Exception {
        Path manifest = manifest(); var calls = new AtomicInteger(); var imported = model();
        try (var manager = new ProjectManager(session -> {
            assertSame(session.loadAnimatedModel(Path.of("player.glb")),session.loadAnimatedModel(Path.of("./player.glb")));
        },new SceneSerializer(),file -> {
            assertEquals(directory.resolve("assets/player.glb").toRealPath(),file);
            calls.incrementAndGet(); return imported;
        })) {
            manager.requestOpen(manifest); manager.applyPending();
            var first = manager.activeSession().orElseThrow();
            assertSame(imported,first.loadAnimatedModel(Path.of("player.glb"))); assertEquals(1,calls.get());
            manager.requestOpen(manifest); manager.applyPending(); assertEquals(2,calls.get());
            assertThrows(IllegalStateException.class,() -> first.loadAnimatedModel(Path.of("player.glb")));
        }
    }

    @Test void rejectsEscapingMissingAndDirectoryPathsAndReportsMissingHostCapability() throws Exception {
        Path manifest = manifest();
        try (var manager = new ProjectManager(session -> {},new SceneSerializer(),file -> model())) {
            manager.requestOpen(manifest); manager.applyPending(); var session = manager.activeSession().orElseThrow();
            assertThrows(IllegalArgumentException.class,() -> session.loadAnimatedModel(Path.of("../player.glb")));
            assertThrows(IllegalArgumentException.class,() -> session.loadAnimatedModel(directory.resolve("assets/player.glb")));
            assertThrows(NullPointerException.class,() -> session.loadAnimatedModel(null));
            assertThrows(IOException.class,() -> session.loadAnimatedModel(Path.of("missing.glb")));
            assertThrows(IOException.class,() -> session.loadAnimatedModel(Path.of(".")));
        }
        try (var manager = new ProjectManager(session -> {})) {
            manager.requestOpen(manifest); manager.applyPending();
            assertThrows(IOException.class,() -> manager.activeSession().orElseThrow().loadAnimatedModel(Path.of("player.glb")));
        }
    }

    @Test void failedAssetLoadPreservesPreviousSessionAndDoesNotCacheFailures() throws Exception {
        Path manifest = manifest(); var calls = new AtomicInteger(); var imported = model();
        try (var manager = new ProjectManager(session -> session.loadAnimatedModel(Path.of("player.glb")),
                new SceneSerializer(),file -> {
                    if (calls.incrementAndGet() == 2) throw new IOException("broken asset"); return imported;
                })) {
            manager.requestOpen(manifest); manager.applyPending(); var first = manager.activeSession().orElseThrow();
            manager.requestOpen(manifest); assertThrows(IOException.class,manager::applyPending);
            assertSame(first,manager.activeSession().orElseThrow()); assertEquals(ProjectSession.State.ACTIVE,first.state());
            manager.requestOpen(manifest); assertTrue(manager.applyPending()); assertEquals(3,calls.get());
        }
    }
}
