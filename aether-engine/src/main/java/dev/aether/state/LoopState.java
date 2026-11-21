package dev.aether.state;

/** A repeating animation stage which never automatically leaves its state. */
final class LoopState implements State {
    private final double duration;
    LoopState(double duration) { this.duration = duration; }
    public double advance(double elapsed, double dt) { return (elapsed + dt % duration) % duration; }
    public boolean completed(double elapsed) { return false; }
}
