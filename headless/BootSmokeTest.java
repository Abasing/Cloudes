import java.io.File;
import java.util.Map;

import net.zaminmc.ocboot.OneConfigBootTweaker;
import net.zaminmc.ocboot.SeedJar;

/**
 * Standalone smoke test for the boot tweaker's never-crash contract: run
 * it OUTSIDE any launch environment (Launch.classLoader and the blackboard
 * are null here) and verify that nothing escapes the constructor, the
 * tweaker methods are safe no-ops, and the embedded OneConfig jar is
 * unpacked and checksum-verified from the REAL jar resources. Inside a
 * real game the same code path ends in the blackboard boot status instead
 * of an exception - the never-crash behavior the inert mode builds on.
 */
public class BootSmokeTest {
    public static void main(String[] args) throws Exception {
        OneConfigBootTweaker tweaker = new OneConfigBootTweaker();

        // no exception escaped - now the delegate/no-op surface
        tweaker.acceptOptions(java.util.Collections.<String>emptyList(), null, null, "1.8.9");
        tweaker.injectIntoClassLoader(null);
        System.out.println("getLaunchTarget: " + tweaker.getLaunchTarget());
        System.out.println("getLaunchArguments: "
                + java.util.Arrays.toString(tweaker.getLaunchArguments()));

        // the seed: unpacked from the jar on THIS classpath, checksum-matched
        Map<String, String> stamp = readStamp();
        File seed = new File("config/armorrepair/oneconfig/oneconfig-1.8.9-forge-full.jar");
        if (stamp != null && SeedJar.seedValid(seed, stamp.get("sha256"))) {
            System.out.println("seed: unpacked and checksum-verified ("
                    + stamp.get("version") + ")");
        } else if (stamp != null && seed.isFile()) {
            throw new AssertionError("the unpacked seed does not match the stamp");
        } else {
            throw new AssertionError("no seed unpacked from the classpath jar");
        }

        // the boot path must be incapable of network IO: the embedded copy
        // is the ONLY runtime source - there is no download fallback anywhere
        // (the scan reads the PACKAGED classes out of the jar and looks for
        // network types/methods in their constant pools)
        for (String cls : new String[]{"OneConfigBootTweaker", "SeedJar"}) {
            byte[] code = readClass("/net/zaminmc/ocboot/" + cls + ".class");
            if (code == null) {
                throw new AssertionError(cls + ".class not found in the jar");
            }
            String[] forbidden = {"java/net/URLConnection", "java/net/HttpURLConnection",
                    "java/net/Socket", "java/net/ServerSocket", "openStream", "openConnection"};
            for (String needle : forbidden) {
                if (contains(code, needle.getBytes("UTF-8"))) {
                    throw new AssertionError(cls + " references network IO: " + needle);
                }
            }
            System.out.println("no-network scan: " + cls + " clean");
        }

        // the build stamp: provenance of the embedded runtime (sha256 the
        // tweaker verifies, the version, and the official artifact URL the
        // license pointer needs)
        if (stamp == null) {
            throw new AssertionError("the oneconfig-embed.properties stamp is missing");
        }
        String sha = stamp.get("sha256");
        if (sha == null || !sha.matches("[0-9a-f]{64}")) {
            throw new AssertionError("the stamp's sha256 is missing or malformed");
        }
        for (String key : new String[]{"version", "url"}) {
            if (stamp.get(key) == null || stamp.get(key).isEmpty()) {
                throw new AssertionError("the stamp is missing " + key);
            }
        }
        System.out.println("stamp: " + stamp.get("version")
                + " <- " + stamp.get("url"));

        // the blackboard exists only inside a real launch; standalone it is
        // null and the status write was swallowed by the tweaker itself
        System.out.println("blackboard: " + (net.minecraft.launchwrapper.Launch.blackboard
                == null ? "null (standalone - expected)" : "present"));
        System.out.println("== BOOT SMOKE TEST PASSED (no throw, seed verified) ==");
    }

    private static Map<String, String> readStamp() throws Exception {
        java.util.Properties props = new java.util.Properties();
        java.io.InputStream in = BootSmokeTest.class.getResourceAsStream(
                "/assets/armorrepair/oneconfig/oneconfig-embed.properties");
        if (in == null) {
            return null;
        }
        try {
            props.load(in);
        } finally {
            in.close();
        }
        return (Map) props;
    }

    /** A resource read fully, or null when missing. */
    private static byte[] readClass(String path) throws Exception {
        java.io.InputStream in = BootSmokeTest.class.getResourceAsStream(path);
        if (in == null) {
            return null;
        }
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    /** Naive substring search over raw bytes (constant-pool scanning). */
    private static boolean contains(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i + needle.length <= haystack.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }
}
