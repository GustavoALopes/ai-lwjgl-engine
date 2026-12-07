package dev.aether.game;

import dev.aether.ecs.World;
import java.nio.file.Path;
import java.io.IOException;
import dev.aether.animation.AnimatedModel;

/** Host services available while initializing a game, independent of any editor or graphics API. */
public interface GameContext {
    World world();
    Path assetDirectory();
    <T extends AutoCloseable> T own(T resource);

    /** CPU asset import supplied by the host. Paths are relative to the project's assets. */
    default AnimatedModel loadAnimatedModel(Path relativePath) throws IOException {
        throw new IOException("This host has no animated model loader configured");
    }

    @FunctionalInterface
    interface AnimatedModelLoader {
        AnimatedModel load(Path file) throws IOException;
    }
}
