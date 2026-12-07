# Skeletal animation

`AnimatedModel` is shared immutable CPU data: a complete parent-before-child node hierarchy, expanded triangle geometry, per-mesh skin bindings, material colors and decoded texture maps, and named animation clips. `Animator` is mutable playback state owned by one entity. It contains no Assimp objects or GPU resources. The core uses JOML, a pure Java math library; it has no LWJGL dependency.

## Attach and play

Import from a desktop host, outside or inside a render context:

```java
AnimatedModel model = AssimpModelLoader.load(path);
Entity character = world.create("Character");
world.add(character, Transform.identity());
world.add(character, new MeshRenderer("characters/girl", "imported"));
world.add(character, model);
Animator animator = new Animator(model);
world.add(character, animator);
animator.play("Walking", PlaybackMode.LOOP);
```

The mesh/material identifiers are labels; attach `AnimatedModel` to provide geometry. An optional `Material` component overrides imported material colors and multiplies the sampled base color. Models without an animator render their bind pose. Attach the same model to many characters, each with a fresh animator. Do not combine `ModelMesh` and `AnimatedModel` on one entity; animated geometry takes precedence.

`Aether.createEngine()` registers `AnimationSystem` after scripts, state machines, and physics. In a custom `World`, register it after systems that issue animation commands. Updates run in registration order. Attach the model and animator while creating the entity: structural ECS writes during an update become visible after all systems finish. Commands on an existing animator take effect immediately.

The loader belongs to `aether-desktop`. Game modules depending only on the engine can call `context.loadAnimatedModel(relativePath)` to request a CPU model from the host. The editor supplies the Assimp adapter; `ProjectSession` validates paths inside the asset root and caches immutable models until the session closes. A custom host supplies `GameContext.AnimatedModelLoader` through `ProjectManager`'s three-argument constructor, or implements `GameContext.loadAnimatedModel` directly. Hosts without that capability report an `IOException`. Gameplay tests can inject native-free fixtures.

`MeshTransform` optionally adjusts the geometry after the entity transform. The cat example uses `AnimatedModel.bindBounds()` to center the mesh and fit it to the original player's two-unit collision height. This keeps physics and interaction transforms independent of the model's source units and origin.

## Playback contract

| API | Behavior |
| --- | --- |
| `play(name, LOOP)` | Select and restart a clip; wrap at its duration |
| `play(name, ONCE)` | Select and restart; stop and hold the final pose at completion |
| `pause()` / `resume()` | Freeze/continue; resume does not restart a completed clip |
| `seek(seconds)` | Sample immediately; wrap for looping clips or clamp for play-once |
| `setSpeed(speed)` | Non-negative multiplier; zero freezes time |
| `stop()` | Clear the clip and restore the bind pose |
| `finished()` | True only when a play-once clip is at its end |
| `pose()` | Immutable snapshot with copied column-major palettes via `palette(part)` |

Seeking backward from completion clears `finished()` but leaves playback paused until `resume()`. Unknown names, invalid indices, non-finite numbers, negative times/speeds, invalid hierarchies, and incompatible model/animator pairs are rejected. An animator binds to its first world/entity during animation-system evaluation and cannot be reused for another owner.

Only simulation `dt` advances playback; rendering reads a pose. Key times are converted from Assimp ticks into seconds at import. If the source omits the tick rate, the loader explicitly assumes one tick per second and reports a warning. Use `loadWithReport(path)` for an immutable warning list; `load(path)` logs those warnings.

Translation and scale use linear interpolation; rotation uses normalized shortest-path quaternion slerp. Missing channels retain the corresponding bind TRS values. A key sequence holds its first/last value outside its own time range. Animated bind transforms must be non-singular TRS; reflection is preserved as signed scale. Sheared animated bind transforms are rejected. Static helper transforms are kept intact.

## Skinning and ownership

For column vectors, each mesh's joint matrix is:

```text
inverse(importedRootBind) * jointGlobalPose * meshJointInverseBind
```

Node globals include all intermediary nodes. Offsets belong to each mesh binding, so a shared joint can have different offsets in different meshes. The final palette entry holds `inverse(importedRootBind) * meshNodeGlobalPose` for rigid vertices. The entity's `Transform` is applied after skinning. Root movement remains in the authored pose; it is not extracted into entity motion.

The importer retains the four strongest positive weights per vertex, breaking ties by joint index, then normalizes them. Vertices without positive weights follow their mesh node. Truncation is reported. The OpenGL adapter supports 127 weighted joints plus one rigid fallback matrix per mesh; larger palettes fail explicitly. A uniform buffer carries the palette, and integer vertex attributes carry joint IDs. Skinning also transforms normals.

Native scenes are released before import returns, including error paths. Geometry uploads happen only with an active render context. Instances share GPU geometry while receiving separate palettes. Deleting the last model instance, switching worlds, releasing project models, or closing the renderer releases its buffers and vertex arrays. The renderer owns and closes the palette uniform buffer.

Morph targets, step/cubic key interpolation, cross-fading, retargeting, root-motion extraction, and animation graphs are not implemented. Unsupported morph animation and key interpolation are rejected. For glTF/GLB, Gson checks source interpolation metadata before Assimp import, since Assimp can lose this metadata. GLB JSON metadata chunks larger than 64 MiB are rejected. Existing opacity `AnimationStage` and state-machine behavior remain separate.

## Model textures

Each part has immutable `ModelTextures` containing optional base-color, tangent-space normal, and glTF packed metallic/roughness maps. `TexturePixels` stores owned RGBA8 bytes in the engine core; `TextureMap` adds immutable wrapping and filtering. The importer supports compressed embedded images, raw embedded texels, and relative external image files. Decoding uses STB without an OpenGL context and releases native decoding buffers before returning. Missing/corrupt referenced images fail the import. Shared materials reuse decoded image data.

glTF UVs are restored to the original source convention, with image rows preserved, so images and the derivative-based tangent frame agree. Other Assimp formats retain Assimp UVs and use vertically flipped image rows. Only UV0 and untransformed texture coordinates are supported; unsupported UV mappings and transforms fail explicitly. Sampler repeat, mirrored repeat, clamp-to-edge, nearest/linear filtering, and mipmap choices are retained.

The renderer uploads base color to sRGB storage for automatic conversion to linear RGB. Normal and metallic/roughness maps use linear RGBA8 storage. Roughness comes from green, metallic from blue; imported metallic, roughness, and normal-scale factors are applied. Textured models use GGX direct lighting and the engine's procedural environment approximation. Normals follow the deformed surface through a tangent frame derived from world-position and UV derivatives, with a fallback for degenerate UVs. This is not a full glTF material implementation: texture alpha/cutouts, emissive/occlusion maps, additional UV sets, material extensions, and prefiltered image-based lighting remain unsupported.

GPU images are cached by image/sampler/color-space across model instances. They are released when the last referencing model disappears, on world/project switches, and on renderer close, always inside the render context. Untextured models retain the existing material-color rendering path.

## Try the local model

From the repository root, build the desktop module and its engine dependency, then launch the viewer:

```shell
mvn install -pl aether-desktop -am -DskipTests
mvn -pl aether-desktop exec:java
```

On Windows where Maven is available through Git Bash:

```powershell
& 'C:\Program Files\Git\bin\bash.exe' -lc 'mvn install -pl aether-desktop -am -DskipTests'
& 'C:\Program Files\Git\bin\bash.exe' -lc 'mvn -pl aether-desktop exec:java'
```

The viewer loads `examples/my-devilish-cat/assets/animations/Meshy_AI_Stylized_Girl_Rigged_20261202_animate.glb`, fits its bind pose into view, and loops `Walking` initially. Alternatively run `dev.aether.demo.AnimationViewer` from the IDE with the repository root as the working directory. Supply a model path as its first program argument to inspect another asset.

| Key | Action |
| --- | --- |
| 1–6 | Select Running, Walking, All_Night_Dance, Backflip_inplace, Walking_Woman, air_squat, in imported order |
| Space | Pause/resume |
| B | Bind pose |
| R | Restart selected clip |
| O | Toggle looping/play-once and restart |
| Escape | Close |

The viewer is independent of the cat game's player. The game uses the same textured model: `stand` restores bind pose and `running` loops `Running`, including its carrying-food variant. Its embedded base-color, normal, and metallic/roughness maps are applied automatically in both the game and viewer.

## Verification

Run `mvn test` for the whole reactor. Core tests cover timing, controls, interpolation, hierarchy/offset math, immutable snapshots, and ownership without native libraries. Desktop tests import a self-contained synthetic glTF fixture without OpenGL; an additional test samples all six clips when the optional local GLB exists.

Run `mvn test -pl aether-desktop -am -Daether.test.opengl=true` on a desktop with OpenGL 4.1 to execute hidden-window tests for skinning, independent instance palettes, static rendering regressions, and GPU cleanup.

Texture tests also cover decoded image ownership, UV orientation, samplers, sRGB versus linear storage, normal/metallic/roughness shading, and shared texture cleanup. Add `-Daether.test.captureTextures=true` to save a real-model preview at `aether-desktop/target/textured-player.png` when the optional local model is present.
