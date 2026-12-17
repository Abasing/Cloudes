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
}
