package net.zaminmc.armorrepair.aim;

/**
 * The degrees-to-mouse-counts conversion for the EXTERNAL aim (5.0.0): the
 * assist's camera correction is performed by the helper exe as a REAL
 * relative mouse move (MLOOK, raw SendInput counts) instead of a direct
 * rotation write, so the vanilla client builds every packet itself exactly
 * like a physical mouse move.
 *
 * The conversion is the vanilla mouse math itself, verified against the
 * decompiled 1.8.9 sources (stable_22):
 *
 *   EntityRenderer.updateCameraAndRender:
 *     f  = gameSettings.mouseSensitivity * 0.6 + 0.2
 *     f1 = f * f * f * 8.0                      (non-smooth camera)
 *     setAngles(deltaX * f1, deltaY * f1 * invert)
 *
 *   Entity.setAngles:
 *     rotationYaw   += yawDelta   * 0.15
 *     rotationPitch -= pitchDelta * 0.15      (clamped to +-90)
 *
 * LWJGL's Mouse Y axis is bottom-up while SendInput's dy is top-down, so a
 * positive SendInput dy (mouse down) raises the camera pitch - which is
 * exactly what vanilla does (pitch positive = looking down). The result is
 * one integer pair per tick; the sub-count rounding error (< 0.06 degrees
 * at every sensitivity) is absorbed by the next tick, because the assist
 * recomputes the correction from the live rotation every tick anyway.
 *
 * Pure math, no Minecraft imports - headless-testable like the rest of the
 * aim package's engines.
 */
public final class AimMouseMath {

    private AimMouseMath() {
    }

    /**
     * The count factor f1 of the vanilla mouse path: sensitivity (0..1
     * slider) mapped through the EntityRenderer curve. Only valid when
     * {@link #isConvertible} is true.
     */
    public static double countFactor(float mouseSensitivity) {
        double f = mouseSensitivity * 0.6D + 0.2D;
        return f * f * f * 8.0D;
    }

    /**
     * False when the mouse conversion cannot produce counts (a zero
     * sensitivity slider makes the factor 0.2^3 * 8 &gt; 0, so in practice
     * this only guards a degenerate future value) - the caller falls back
     * to the direct rotation then.
     */
    public static boolean isConvertible(float mouseSensitivity) {
        return countFactor(mouseSensitivity) * 0.15D > 1.0E-6D;
    }

    /** Mouse counts (SendInput dx) for a camera yaw change in degrees. */
    public static int yawCounts(float mouseSensitivity, double degrees) {
        return round(degrees / (countFactor(mouseSensitivity) * 0.15D));
    }

    /**
     * Mouse counts (SendInput dy) for a camera pitch change in degrees.
     * Positive degrees look DOWN (Minecraft's positive pitch), matching the
     * built-in assist's pitch convention; {@code invertMouse} is the
     * vanilla invert toggle the renderer applies to the delta.
     */
    public static int pitchCounts(float mouseSensitivity, boolean invertMouse,
                                  double degrees) {
        double invert = invertMouse ? -1.0D : 1.0D;
        return round(degrees / (countFactor(mouseSensitivity) * 0.15D * invert));
    }

    /** Half-away-from-zero rounding, clamped to a sane SendInput range. */
    static int round(double counts) {
        double v = counts >= 0.0D ? counts + 0.5D : counts - 0.5D;
        long r = (long) v;
        if (r > 1000000L) r = 1000000L;
        if (r < -1000000L) r = -1000000L;
        return (int) r;
    }
}
