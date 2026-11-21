# Proximity and world-anchored prompts

In **Scene Hierarchy**, click **+ Create Prompt**. This creates an ordinary,
deletable entity with `Prompt`, `ProximitySensor`, and a `ScriptComponent`
containing `NearbyPromptScript`. No mesh or transform is needed on the prompt
entity itself.

By default, tag the player `player` and furniture `interactable` in the inspector.
Alternatively, select the prompt and configure **Anchor**, **Observer**, and
**Nearby objects** to use exact entity names. Uncheck the corresponding **by tag**
checkbox. Names and tags are case-sensitive. The first positioned entity in
creation order is used when the anchor or observer matches multiple entities.

The anchor determines where the bubble appears; the observer determines whose
distance is measured. They can reference the same player or different entities.
**Head offset** uses world axes and world units; it is added to the anchor's
position and does not scale or rotate with the model. Adjust its Y value to the
player's head height. **Enter radius** measures full 3D distance between entity
origins. **Exit radius** must be at least as large; existing matches remain until
they exceed it, preventing boundary flicker. This is point proximity, not a
distance-to-mesh or collision query.

Click **Apply prompt / sensor settings**, save the scene, then play. The default
script shows the configured text when any matching object is near. Disable
**Use nearby prompt script** to control **Visible** manually. Deleting the prompt
entity removes the feature from that scene. No furniture or player is tagged
automatically.

## Responsibilities and timing

- `ProximitySystem` only detects spatial relationships. It publishes every match
  in entity creation order, including distance, through `ProximitySensor.matches()`.
  Results are immutable snapshots. It has no dependency on presentation or UI.
- `NearbyPromptScript` is optional UI policy. It changes `Prompt.visible` and
  leaves the authored text intact. Its `nearest(world, promptEntity)` helper
  chooses the shortest distance, breaking ties by entity creation order.
- Scripts can replace immutable `Prompt` values with `withText(...)` and
  `withVisible(...)`. These component replacements follow normal deferred ECS
  mutation rules.
- `GamePresentation.withScenePrompts(world)` collects visible prompts into an
  immutable presentation. `OpenGlRenderer` calls this automatically when
  composing the HUD, so callers should supply their base presentation without
  appending scene prompts a second time. Existing presentation constructors
  remain supported.
- The renderer reads each anchor's current transform and projects it with the
  actual viewport camera. NanoVG draws a constant-size 2D speech bubble after
  tone mapping. It overlays geometry and supports perspective, orthographic,
  resizing, and high-DPI viewports. Behind-camera, near/far-clipped, offscreen,
  destroyed, or unpositioned anchors produce no bubble. Viewport edges clip the
  bubble rather than turn it into an offscreen indicator.

`Aether.createEngine()` registers proximity before scripts and physics. Sensors
read the committed transforms at the start of each tick; scripts see those results
in the same tick. Movement changes queued by scripts become visible to proximity
on the next tick. Rendering uses the latest committed transform, so the bubble
follows the player without a separate positional cache. Custom worlds must register
`ProximitySystem` before the scripts that consume it.

## Custom game scripts

Use the existing Java game-module scripting workflow to attach a custom script
instead of `NearbyPromptScript`. For example, a module-owned prompt could use:

```java
world.add(promptEntity, new ScriptComponent(new Script() {
    @Override public void onUpdate(World world, Entity entity, double dt) {
        var nearest = NearbyPromptScript.nearest(world, entity);
        var prompt = world.get(entity, Prompt.class).orElseThrow();
        String text = nearest.map(target -> "E — Use " + world.nameOf(target)).orElse("E");
        world.add(entity, prompt.withText(text).withVisible(nearest.isPresent()));
    }
}));
```

The script can also inspect tags or game-specific components to show messages
such as `Requires key`. Replacing/removing a script destroys the old script and
initializes its replacement on the next script pass.

Scene persistence stores prompt and sensor configuration plus the optional built-in
script, never proximity matches or arbitrary Java script instances. Custom scripts
remain owned and reconstructed by the game module, as with existing module scripts.
Saved references use names/tags so authored entities can be recreated with new IDs.

Run `mvn test` for headless coverage. Optional graphics validation:
`mvn test -Daether.test.opengl=true`. The prompt adapter test writes
`aether-desktop/target/prompt-preview.png` for visual inspection.
