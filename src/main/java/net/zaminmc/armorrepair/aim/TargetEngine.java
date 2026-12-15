package net.zaminmc.armorrepair.aim;

import java.util.List;

/**
 * v4.7.0 TARGET PERSISTENCE - the pure target-selection engine.
 *
 * The original assist re-picked its target from scratch on every client
 * tick: the closest eligible entity inside the FOV cone won, nothing else
 * was remembered. In a crowded fight two players a fraction of a block
 * apart swap the "closest" lead back and forth within a few ticks, and the
 * camera followed - the assist actively fighting the player's intention
 * instead of holding the target they were already tracking. This engine
 * keeps the current target while it stays a valid one and only switches
 * for a MEANINGFUL reason (the v4.7.0 answer to target instability):
 *
 *   RETENTION - the current target is kept while it
 *     - is still an eligible candidate (alive, not ignored, right type -
 *       a target that turns ignored is dropped the SAME tick, that is the
 *       player's explicit instruction),
 *     - stays inside a RETENTION margin around the acquire limits
 *       (range x 1.25, FOV cone x 1.25 plus 10 degrees) so a target at the
 *       cone edge does not flip in and out every other tick,
 *     - keeps a clear line of sight - but a target that JUST lost sight
 *       (ducked behind a pillar, a smoke cloud) is KEPT for a short grace
 *       period while the assist FREEZES instead of switching to whoever
 *       happens to be visible; 1.8.9 combat is full of half-second
 *       obstructions. The grace expiring drops the target (the v4.6.1
 *       through-walls fix is untouched: a blocked target is never AIMED
 *       at, freezing is not tracking).
 *
 *   SWITCHING - a new candidate takes over only when it is meaningfully
 *   better: at most 70% of the current target's distance (someone actually
 *   walking into your face), while the current target is unseen at most
 *   as far away, and always through the strict acquire rules (inside the
 *   configured range and FOV cone, visible). Stability beats theoretical
 *   optimality; the player stays in control.
 *
 * The engine is deliberately Minecraft-free (the RepairBrain discipline):
 * the host feeds geometry-filtered candidates and receives the decision,
 * which is what makes the behaviour fully headless-testable.
 */
public final class TargetEngine {

    /** One eligible target candidate for this tick, geometry precomputed. */
    public static final class Candidate {
        /** Host-side identity token (the entity) - compared by reference. */
        public final Object token;
        /** Distance to the player in blocks. */
        public final double distance;
        /** Absolute yaw difference to the crosshair in degrees. */
        public final double yawDiff;
        /** Absolute pitch difference to the crosshair in degrees. */
        public final double pitchDiff;
        /** True when the line of sight to this candidate is clear. */
        public final boolean visible;

        public Candidate(Object token, double distance, double yawDiff,
                         double pitchDiff, boolean visible) {
            this.token = token;
            this.distance = distance;
            this.yawDiff = yawDiff;
            this.pitchDiff = pitchDiff;
            this.visible = visible;
        }
    }

    /** The decision for one tick: what to track, and whether to aim at it. */
    public static final class Decision {
        /** The retained/acquired target token, null when there is none. */
        public final Object target;
        /**
         * False while the retained target's line of sight is blocked (the
         * grace freeze - keep the target, hold the camera) or when there
         * is no target at all.
         */
        public final boolean aim;

        Decision(Object target, boolean aim) {
            this.target = target;
            this.aim = aim;
        }
    }

    /** Retention range margin over the configured maxDistance. */
    static final double RANGE_MARGIN = 1.25;
    /** Retention FOV cone margin factor. */
    static final double CONE_MARGIN = 1.25;
    /** Retention FOV cone margin in degrees (small cones stay forgiving). */
    static final double CONE_SLACK_DEG = 10.0;
    /** Ticks a just-obscured target is kept (camera frozen) before drop. */
    static final int LOS_GRACE_TICKS = 10;
    /**
     * A newcomer must be at most this fraction of the current target's
     * distance to take over while the current target is visible.
     */
    static final double SWITCH_DISTANCE_RATIO = 0.7;

    private Object current;
    private int losBlockedTicks;

    /** The tracked target token (null when none), for HUD display. */
    public Object currentTarget() {
        return current;
    }

    /** Drops everything (suppression, world/player change, death). */
    public void reset() {
        current = null;
        losBlockedTicks = 0;
    }

    /**
     * One tick of target selection.
     *
     * @param candidates  every eligible candidate this tick (the host has
     *                    already applied its own filters: alive, type
     *                    toggles, ignore list); geometry precomputed
     * @param maxDistance the configured acquire range
     * @param fovDeg      the configured FOV cone in degrees
     */
    public Decision update(List<Candidate> candidates, double maxDistance, double fovDeg) {
        double halfCone = fovDeg / 2.0;
        double retainRange = maxDistance * RANGE_MARGIN;
        double retainHalfCone = halfCone * CONE_MARGIN + CONE_SLACK_DEG;

        // ---- retention: is the current target still one of the candidates?
        Candidate cur = findCurrent(candidates);
        if (current != null && cur == null) {
            // gone from the candidate list: dead, ignored, type toggled off
            // or removed from the world - drop immediately, no grace (an
            // ignored target is the player's explicit instruction)
            current = null;
            losBlockedTicks = 0;
        }
        boolean curVisible = false;
        if (cur != null) {
            boolean inMargin = cur.distance <= retainRange
                    && cur.yawDiff <= retainHalfCone
                    && cur.pitchDiff <= retainHalfCone;
            if (!inMargin) {
                // ran beyond the retention margin - the target left on its
                // own; release it and fall through to a fresh acquire
                current = null;
                losBlockedTicks = 0;
                cur = null;
            } else if (cur.visible) {
                losBlockedTicks = 0;
                curVisible = true;
            } else if (losBlockedTicks < LOS_GRACE_TICKS) {
                losBlockedTicks++;
            } else {
                // obstructed for the whole grace window - give the slot to
                // someone the player can actually see
                current = null;
                losBlockedTicks = 0;
                cur = null;
            }
        }

        // ---- acquisition: strict rules, plus the meaningful-switch bar
        // when a target is already retained
        Candidate best = null;
        for (Candidate c : candidates) {
            if (!c.visible) continue;                    // never acquire unseen
            if (c.distance > maxDistance) continue;      // strict range
            if (c.yawDiff > halfCone || c.pitchDiff > halfCone) {
                continue;                                // strict cone
            }
            if (current != null && c.token == current) continue;
            if (current != null && cur != null) {
                double bar = curVisible
                        ? cur.distance * SWITCH_DISTANCE_RATIO   // meaningful only
                        : cur.distance;                          // unseen: at least as close
                if (c.distance > bar) continue;
            }
            if (best == null || c.distance < best.distance) {
                best = c;
            }
        }
        if (best != null) {
            current = best.token;
            losBlockedTicks = 0;
            curVisible = true;
        }

        if (current == null) {
            return new Decision(null, false);
        }
        // aim only at what can be seen this tick (the grace freeze)
        return new Decision(current, curVisible);
    }

    private Candidate findCurrent(List<Candidate> candidates) {
        if (current == null) return null;
        for (Candidate c : candidates) {
            if (c.token == current) return c;
        }
        return null;
    }
}
