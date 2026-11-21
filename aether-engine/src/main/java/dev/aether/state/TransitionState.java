package dev.aether.state;

/** A finite animation stage, clamped at its final sample. */
final class TransitionState implements State {
    private final double duration;
    TransitionState(double duration) { this.duration = duration; }
    public double advance(double elapsed, double dt) { return elapsed + Math.min(dt, duration - elapsed); }
    public boolean completed(double elapsed) { return elapsed >= duration; }
}
