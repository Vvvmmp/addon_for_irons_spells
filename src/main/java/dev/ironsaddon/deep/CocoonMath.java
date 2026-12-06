package dev.ironsaddon.deep;

/** Pure timing maths for the Stasis Cocoon's look: the Warden-like heartbeat and the carried cocoon's sway. */
public final class CocoonMath {
    /** One heartbeat cycle: lub at tick 0, dub at tick 8, then silence until tick 40. */
    public static final float HEARTBEAT_PERIOD = 40;
    private static final float SECOND_BEAT_AT = 8;
    private static final float SECOND_BEAT_STRENGTH = 0.85f;
    /** 2 sigma^2 of each beat's bell: a beat lasts about 4 ticks. */
    private static final float BEAT_SPREAD = 2 * 1.6f * 1.6f;
    public static final float SWAY_PERIOD = 60;

    private CocoonMath() {
    }

    /** The Warden-like double beat: 1 at tick 0, about 0.85 at tick 8, near 0 from tick 16 to 40; in [0, 1]. */
    public static float heartbeat(float ticks) {
        float t = ((ticks % HEARTBEAT_PERIOD) + HEARTBEAT_PERIOD) % HEARTBEAT_PERIOD;
        float first = Math.min(t, HEARTBEAT_PERIOD - t); // the first beat also rises at the end of the previous cycle
        float second = t - SECOND_BEAT_AT;
        float beat = bell(first) + SECOND_BEAT_STRENGTH * bell(second);
        return Math.max(0, Math.min(1, beat));
    }

    /** A slow pendulum swing in [-1, 1], period 60 ticks. */
    public static float sway(float ticks) {
        return (float) Math.sin(ticks * (2 * Math.PI / SWAY_PERIOD));
    }

    private static float bell(float distance) {
        return (float) Math.exp(-distance * distance / BEAT_SPREAD);
    }
}
