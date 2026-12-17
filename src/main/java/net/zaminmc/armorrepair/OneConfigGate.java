package net.zaminmc.armorrepair;

/**
 * One cheap, cached check: are OneConfig's classes loadable in this
 * session? The boot tweaker unpacks the runtime built into the jar at
 * launch; when that failed (a broken unpack, a damaged jar), this gate
 * lets the command answer with a clear explanation WITHOUT touching any
 * OneConfig class - referencing them here would defeat the whole check.
 */
public final class OneConfigGate {

    private static volatile Boolean cached;

    private OneConfigGate() {
    }

    public static boolean available() {
        Boolean v = cached;
        if (v == null) {
            try {
                Class.forName("cc.polyfrost.oneconfig.config.Config", false,
                        OneConfigGate.class.getClassLoader());
                v = Boolean.TRUE;
            } catch (Throwable t) {
                v = Boolean.FALSE;
            }
            cached = v;
        }
        return v;
    }
}
