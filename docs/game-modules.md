# Independent game modules

Games depend on `aether-engine`, not the editor. A project's manifest declares a compiled JAR and a public `GameModule` entry point with a public no-argument constructor. Each session receives its own class loader and game instance.

For rigged models, call `GameContext.loadAnimatedModel(Path.of("animations/character.glb"))`
during initialization. This optional host service returns immutable CPU data without
requiring a game dependency on LWJGL. The editor supplies Assimp importing and caches
models per session. Attach the returned `AnimatedModel`, a fresh `Animator`, and a
`MeshRenderer` to the entity. See [skeletal animation](animation.md) for playback and
the optional `MeshTransform` used to fit geometry to a collision body.

## Minimal game

```java
package games.example;

import dev.aether.game.GameContext;
import dev.aether.game.GameModule;
import dev.aether.math.Vec3;
import dev.aether.render.Material;
import dev.aether.render.MeshRenderer;
import dev.aether.scene.Transform;

public final class ExampleGame implements GameModule {
    @Override
    public void initialize(GameContext context) {
        var cube = context.world().create("My cube");
        context.world().add(cube, Transform.identity());
        context.world().add(cube, new MeshRenderer("primitive/cube", "game/blue"));
        context.world().add(cube, new Material(new Vec3(.1, .4, 1), 0));
    }
}
```

Compile the game against `dev.aether:aether-engine` using the engine's version and Java 25. Configure Maven's `finalName` if you want a stable JAR filename, then declare it in the project's `.aetherproj`:

```json
{
  "formatVersion": 1,
  "name": "Example Game",
  "assetDirectory": "assets",
  "gameModule": {
    "jar": "target/my-game.jar",
    "entryPoint": "games.example.ExampleGame"
  }
}
```

The assets directory must exist. Modules may initialize an entire scene in Java, as the examples do; no serialized scene file is required.

Keep constructors free of resource acquisition. In `initialize(context)`, register systems/components with `context.world()`, locate project assets with `context.assetDirectory()`, and immediately transfer acquired resource ownership through `context.own(resource)`. The host starts the engine only after initialization succeeds.

On shutdown the world and scripts close first, followed by `GameModule.close()`, then owned resources in reverse acquisition order, and finally the class loader. The module itself is already host-owned and must not be registered through `context.own`.

## Input and game UI

Override `input(GameInput)` to receive immutable logical key snapshots. `held()` contains keys currently down; `pressed()` contains rising edges. Games decide what those keys mean.

The editor sends keyboard input to the focused Scene View, suspends delivery while typing or using project dialogs, and suppresses held keys until release after input capture changes. Pause suspends game input and world updates. The engine API has no GLFW dependency; `LwjglGameKeys` is the desktop adapter.

Override `presentation()` to return a `GamePresentation`: a default 2D/3D view mode, immutable HUD labels, and a controls hint. Label positions use normalized viewport coordinates in `[0, 1]`; colors use `0xRRGGBBAA`. The editor draws these generic labels over the game viewport. The game never imports ImGui.

Presentations can also supply immutable `Stat(anchor, label, value)` cards using
`Anchor.TOP_LEFT`, `TOP_CENTER`, or `TOP_RIGHT`. An optional fourth argument,
`Icon.CLOCK`, adds a vector clock beside the label (the default is `Icon.NONE`).
Derive their display values from game state in
`presentation()`; drawing never changes simulation state. The desktop NanoVG
adapter composes rounded cards in screen space after scene tone mapping, using
the display framebuffer's stencil attachment. Layout uses logical pixels with
DPI scaling. The three-argument presentation constructor remains supported.
Fonts and NanoVG resources belong to the renderer and are released before the
OpenGL context closes. Normal tests stay headless; run
`mvn -pl aether-desktop -am test -Daether.test.opengl=true` to check the adapter
with a hidden OpenGL window and produce `aether-desktop/target/hud-preview.png`.

The optional fifth constructor argument is a list of
`ProgressBar(label, fraction, rgba)` snapshots. Fractions must be finite and within
`[0, 1]`; colors use `0xRRGGBBAA`. Bars stack in list order from top to bottom at
the viewport's bottom left, ending at 48% of its width. Each card shows a label,
percentage, dark track, and colored fill. Progress values come from game state;
rendering does not advance or mutate them.

`Material` is an immutable ECS component supplying a linear RGB tint and emissive intensity. HDR colors can exceed one. Game-specific material IDs and color palettes stay in the game project.

## Game cameras and cutaway surfaces

A game can add a `dev.aether.render.Camera` component and a `Transform` to an
entity. `Camera.perspective(55, .1, 100)` creates an active perspective camera.
Orthographic cameras use `Camera.Projection.ORTHOGRAPHIC` and a vertical world
height. Transform supplies position and Euler rotation in degrees: forward is
local -Z, up is +Y, rotation uses XYZ order, and camera scale is ignored.
The first active camera with a Transform in entity registration order is selected.

Scene View uses the game camera when present. Its **Editor Camera** button and
2D/3D controls select the independent inspection camera; **Game Camera** returns
to the game's view. Projects without a camera retain their existing scene view.
Viewport picking uses the matrices of the displayed view; transform gizmos and
camera navigation are available in the editor view. Camera optics stay in the
headless engine, while `CameraMatrices` in the desktop adapter builds matrices.

Add `CutawayTarget(padding)` to an entity whose transformed unit-box bounds
should remain visible, and `CutawaySurface(remainingHeight)` to box-shaped meshes
that may be shortened. Padding and remaining height are in world units.
For room walls, use `CutawaySurface(remainingHeight, outwardNormal)` with a
world-space outward normal: walls on the camera's side lower regardless of the
player's position. A zero normal uses target obstruction instead, based on a
conservative projected target rectangle. Both camera projections are supported.
The renderer smoothly shortens the box about its original base, retaining solid
sides and a closed top face. It does not use transparency or dithering.
Simulation transforms and full-height collisions remain intact. Transition state
is render-only and resets when the displayed world changes.

## Build, open, and reload

From the engine repository:

```shell
mvn install
mvn -pl aether-editor exec:java
```

Use **File > Open Project...** for:

- `examples/tetris/Tetris.aetherproj`
- `examples/showcase/Showcase.aetherproj`
- `examples/showcase/RenderFeatures.aetherproj`
- `examples/my-devilish-cat/my-devilish-cat.aetherproj`

Opening these manifests initializes their scenes directly. Click Scene View to give the game keyboard focus.

Rebuild a game's JAR and use **Reload Project** to load a fresh module instance. Automatic compilation and hot reload are not implemented. Version 1 expects the game's dependencies to be available to its class loader; the supplied examples need only the shared engine API.

A failed load preserves the active project. Class-loading and initialization failures close the prepared session, its partial resources, and the new class loader. Old loaders close after successful switches. Live game callback errors pause simulation and appear in Console.

For headless validation of the packaged Tetris game:

```shell
mvn -pl aether-editor exec:java "-Dexec.args=--headless examples/tetris/Tetris.aetherproj"
```

This loads and initializes the actual game JAR, dispatches an empty input snapshot, reads its presentation, performs an update, and closes its session without a native context.

## Asset browser and remaining work

The Asset Browser reads directory snapshots from the active project's asset root. It lists directories first in a stable order, supports folder navigation and refresh, and skips symbolic-link entries. Drag an `.obj` entry onto the Scene View image to create a selected, editable model entity at the cursor. Placement uses scene surfaces (excluding cutaway walls), with a ground-plane fallback. The model's lowest vertex rests at the hit height. Primitive cylinders use their bounding boxes for placement.

OBJ loading uses Assimp in the desktop adapter, triangulates polygons, generates missing normals, and reads diffuse colors from sibling `.mtl` files. UVs are retained; texture maps, transparency, and automatic file watching are not implemented. Import errors appear in Asset Browser and Console without creating a partial entity. Each drop creates an independent instance. The entity has `Transform`, `MeshRenderer` (asset-relative source path), and immutable `ModelMesh` CPU geometry. GPU objects are created only during rendering and released on entity removal, project replacement/close, or renderer shutdown. The core remains independent of Assimp and OpenGL.

For a local `my-devilish-cat` project, build with `mvn install`, restart the editor, open the project, navigate to **Assets / models**, and drag `tableGlass.obj` into the room. Use the Inspector to adjust its transform. Imports mark the scene dirty; save the scene before reloading or closing to preserve them.

The Inspector's **Move** and **Scale** buttons select three-axis viewport handles. They work with either Game Camera or Editor Camera using the active projection. Drag an axis handle to move or resize the selected model, or drag the Inspector's numeric Position and Scale fields. Gizmo interaction takes priority over scene picking; camera navigation and asset drags do not start transform edits. Each asset drag creates an entity only on release over Scene View.

A separate cloned Play world, persistent editor preferences/recent history, automatic game builds, and richer mouse/controller/UI APIs remain future extensions.
