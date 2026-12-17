package net.zaminmc.ocboot;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.security.MessageDigest;

/**
 * The seed logic behind Cloudes' built-in OneConfig - pure java.io with no
 * launchwrapper references, so the headless rig can exercise it directly.
 *
 * Cloudes ships the full OneConfig runtime jar INSIDE its own jar (fetched
 * from repo.polyfrost.org at build time). At launch the boot tweaker
 * unpacks that embedded copy once into config/armorrepair/oneconfig/ and
 * verifies it against the sha256 the build stamped next to it. After that
 * the unpacked file IS the runtime copy: it is reused when its checksum
 * still matches (every later launch, offline included) and rewritten only
 * when a new Cloudes build carries a different OneConfig.
 *
 * Every method here is best-effort: a failure returns false/null and never
 * throws - the caller answers with the inert mode, the game never crashes.
 */
public final class SeedJar {

    private SeedJar() {
    }

    /** Lowercase sha256 hex of a file, or null when it cannot be read. */
    public static String sha256(File file) {
        FileInputStream in = null;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            in = new FileInputStream(file);
            byte[] buffer = new byte[16384];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
            return hex(digest.digest());
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /** Lowercase sha256 hex of bytes. */
    public static String sha256(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(data);
            return hex(digest.digest());
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * True when the seed file is usable as-is: it exists AND (when an
     * expected checksum is known) its sha256 matches. A null/empty expected
     * checksum accepts any existing file (dev builds without the stamp).
     */
    public static boolean seedValid(File target, String expectedSha256) {
        if (target == null || !target.isFile()) {
            return false;
        }
        if (expectedSha256 == null || expectedSha256.length() == 0) {
            return true;
        }
        String actual = sha256(target);
        return actual != null && actual.equalsIgnoreCase(expectedSha256);
    }

    /**
     * Write the seed file atomically: bytes go to a tmp file next to the
     * target, the tmp file is verified against the expected checksum (when
     * known) and only then moved onto the target. The target is never left
     * half-written, so an interrupted launch cannot poison the next one.
     *
     * @return true when the target now holds the expected bytes
     */
    public static boolean writeSeed(File target, byte[] data, String expectedSha256) {
        if (target == null || data == null || data.length == 0) {
            return false;
        }
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try {
            if (target.getParentFile() != null && !target.getParentFile().isDirectory()
                    && !target.getParentFile().mkdirs()) {
                return false;
            }
            FileOutputStream out = new FileOutputStream(tmp);
            try {
                out.write(data);
            } finally {
                out.close();
            }
            if (expectedSha256 != null && expectedSha256.length() > 0) {
                String actual = sha256(tmp);
                if (actual == null || !actual.equalsIgnoreCase(expectedSha256)) {
                    tmp.delete();
                    return false;
                }
            }
            if (!tmp.renameTo(target)) {
                // Windows rename-onto-existing fails - move through a replace
                if (target.exists() && !target.delete()) {
                    tmp.delete();
                    return false;
                }
                if (!tmp.renameTo(target)) {
                    tmp.delete();
                    return false;
                }
            }
            return expectedSha256 == null || expectedSha256.length() == 0
                    || seedValid(target, expectedSha256);
        } catch (Throwable t) {
            try {
                tmp.delete();
            } catch (Throwable ignored) {
            }
            return false;
        }
    }

    private static String hex(byte[] digest) {
        char[] out = new char[digest.length * 2];
        for (int i = 0; i < digest.length; i++) {
            int v = digest[i] & 0xFF;
            out[i * 2] = HEX[v >>> 4];
            out[i * 2 + 1] = HEX[v & 0x0F];
        }
        return new String(out);
    }

    private static final char[] HEX = "0123456789abcdef".toCharArray();
}
