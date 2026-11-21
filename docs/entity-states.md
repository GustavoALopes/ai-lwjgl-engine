# Entity states and animation stages

Select an entity in the editor Inspector and choose **Add State Component** or
**Edit State Graph**. The modal defines the initial state and a list of states.
Each state has an animation duration, start/end opacity, playback mode, and
allowed event rules such as `Z=FadeOut, cancel=Free`. Transition stages play once
and may name a completion state. Loop stages repeat until an allowed event occurs.
An empty event list ignores all events. Applying a graph restarts its playback.
Save the scene to persist the graph; elapsed time and callbacks are never saved.
Removing the component restores normal visibility.

The headless `StateMachine` component is the State-pattern context. It delegates
playback to `State` implementations (`TransitionState` and `LoopState`). Immutable
`StateGraph` and `StateDefinition` values describe its allowed transitions.
`StateMachineSystem` updates after scripts and before physics in registration order.
The system uses simulation delta time, so engine pause freezes playback. A long
tick carries its remaining time through completion transitions. Automatic cycles
are rejected: use a loop stage for repeating animation.

Game code sends semantic events with `machine.trigger(world, entity, "Z")`.
Unknown or disallowed events return false. Keyboard event names in the modal do
not broadcast input to every entity: the game decides which entity receives an
event and applies interaction guards such as proximity. Each entity needs its own
machine instance. `onEntry` installs an optional game callback for state entry;
callbacks must not recursively trigger events. They can enqueue world changes,
which follow the ECS's normal end-of-update deferral. One system/script should
own an entity's Transform during an interaction to avoid competing deferred writes.

The current animation clip type interpolates per-entity `Opacity`, independent
of material tint. The OpenGL adapter draws opaque objects first and fading
objects in camera-depth order. A depth prepass selects each fading object's nearest
visible surface, then blends that surface without depth writes. This prevents rear
triangles from brightening a closed mesh during a fade. Sorting is per object, so intersecting transparent geometry
has the usual limitations of object-sorted alpha blending. Native resources remain
owned by the renderer and are only accessed under its active context.

## My Devilish Cat

The cylinder starts in `Free`. A fresh Z press while its Z prompt is visible near `chairDesk` or `tableGlass`
triggers `FadeOut` (0.25 seconds), then `FadeIn` (0.25 seconds), then `Studying`
(a constant-opacity loop). On entering FadeIn, the same cylinder entity is placed
at the chair's exact position. Walking and cylinder gravity stop throughout the
interaction. The nearby Z prompt hides when Z is disallowed. Further Z presses
while entering or studying do nothing. A press while the prompt is hidden is
ignored; holding Z until the prompt appears does not queue an interaction.
Both furniture objects start the same study interaction, using `chairDesk` as the
destination. A code-only `cancel` event restores Free if the chair is removed;
the script restores the departure position in that recovery path.

Seat anchors are intentionally deferred. The chair's exact origin may put part
of the cylinder below the floor. Sitting/studying skeletal clips, animated model
import, skinning, animation blending, and editor clip selection are future work;
the current Studying loop holds the visible cylinder in place.

Run `mvn test` for headless and editor authoring tests. Run
`mvn -Daether.test.opengl=true test` with a graphics-capable environment for the
opacity and other native rendering tests.
