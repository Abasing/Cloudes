package net.zaminmc.ocboot;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarFile;

import net.minecraft.launchwrapper.ITweaker;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;
import net.minecraftforge.fml.relauncher.CoreModManager;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Cloudes' own OneConfig boot stage - replaces Polyfrost's download wrapper
 * so the OneConfig runtime that powers the settings UI is BUILT INTO the
 * Cloudes jar and no player ever has to download anything.
 *
 * How a launch runs with this tweaker (the jar manifest's TweakClass):
 *
 *   1. FML finds TweakClass in the Cloudes jar manifest, injects this class
 *      as a cascading tweaker and - because a tweaker jar is not scanned as
 *      a mod - parks the jar on FML's ignored list. The real OneConfig
 *      bootstrapper does exactly the same bookkeeping for its wrapper jars,
 *      so this class replicates its fix (reparseSelf): the Cloudes jar is
 *      moved back into FML's mod discovery before mod identification runs.
 *   2. The full OneConfig runtime (fetched live from repo.polyfrost.org at
 *      BUILD time and checksum-stamped by the build) is unpacked ONCE from
 *      inside the Cloudes jar into config/armorrepair/oneconfig/ and added
 *      to the class loaders. An already-valid unpacked copy is reused, so
 *      every later launch is fully offline. The unpack is the ONLY way
 *      OneConfig's classes enter the game: this boot stage has no network
 *      code at all - there is nothing to download and nothing to fall back
 *      to, the embedded copy either loads or the mod runs inert.
 *   3. The REAL OneConfig tweaker (cc.polyfrost.oneconfig.internal.plugin
 *      .asm.OneConfigTweaker, shipped inside the embedded jar) is
 *      instantiated and every ITweaker call is delegated to it - the
 *      mixin/transformer/init bootstrap stays 100% Polyfrost code.
 *
 * If OneConfig is already provided by another mod or a previous seed, the
 * embedded copy is not unpacked and the existing one is used. Every step is
 * wrapped: NOTHING in here may throw, call System.exit or touch the
 * network. On failure the delegate stays null, the mod's OneConfigGate
 * reports unavailable and the mod answers in its inert mode with a clear
 * chat/log explanation - a restart retries the unpack, and a jar that
 * keeps failing is damaged and needs the released jar reinstalled.
 */
public class OneConfigBootTweaker implements ITweaker {

    private static final String TWEAKER_CLASS =
            "cc.polyfrost.oneconfig.internal.plugin.asm.OneConfigTweaker";
    private static final String EMBED_JAR =
            "/assets/armorrepair/oneconfig/oneconfig-1.8.9-forge-full.jar";
    private static final String EMBED_STAMP =
            "/assets/armorrepair/oneconfig/oneconfig-embed.properties";
    private static final String SEED_DIR = "config/armorrepair/oneconfig";
    private static final String SEED_NAME = "oneconfig-1.8.9-forge-full.jar";

    private static final Logger LOG = LogManager.getLogger("Cloudes");

    /** The real OneConfig tweaker; null = this session runs without it. */
    private ITweaker delegate;

    /** How OneConfig's classes were made available this launch. */
    private String seedState = "ok";

    public OneConfigBootTweaker() {
        try {
            boot();
        } catch (Throwable t) {
            fail("bootstrap failed: " + t);
        }
    }

    private void boot() throws Exception {
        // OneConfig already installed or already being loaded by another
        // mod? Use it and leave the bootstrap to its own code.
        if (foreignOneConfigBootstrap()) {
            reparseSelf();
            status("external", "OneConfig is already present - using the installed copy");
            return;
        }

        // Step 1: keep the Cloudes jar in FML's mod discovery.
        reparseSelf();

        // Step 2: make OneConfig's classes loadable BEFORE any findClass.
        // LaunchClassLoader remembers every name a failed findClass ever
        // returned (its invalidClasses set) and refuses those names forever,
        // even after their jar was added - so probing first (as the
        // 5.3.0-68/69 builds did) poisoned the cache and every later load
        // threw ClassNotFoundException without ever looking at the freshly
        // added seed. Seeding comes first, always.
        if (!ensureOneConfig()) {
            return; // fail() already recorded the reason
        }
        clearNegativeCaches();

        // Step 3: hand the launch over to the real Polyfrost bootstrapper.
        try {
            delegate = (ITweaker) Launch.classLoader.findClass(TWEAKER_CLASS).newInstance();
        } catch (Throwable t) {
            fail("OneConfig classes loaded but the bootstrapper failed: " + t);
            return;
        }
        status(seedState, "OneConfig is ready (" + seedState + ")");
    }

    // ------------------------------------------------------------------
    // seed: built-in copy -> unpack once -> reuse forever
    // ------------------------------------------------------------------

    private boolean ensureOneConfig() {
        try {
            Map<String, String> stamp = readStamp();
            String sha = stamp == null ? null : stamp.get("sha256");
            File seedDir = new File(SEED_DIR);
            File target = new File(seedDir, SEED_NAME);

            // a previous launch already unpacked a valid copy - reuse it,
            // no network, no rewrite
            if (SeedJar.seedValid(target, sha)) {
                seedState = "reused";
                addUrls(target);
                return true;
            }

            // the only path: unpack the jar embedded in THIS jar
            byte[] embedded = readOwnResource(EMBED_JAR);
            if (embedded != null && SeedJar.writeSeed(target, embedded, sha)) {
                seedState = "ok";
                addUrls(target);
                return true;
            }
            if (embedded == null) {
                fail("no built-in OneConfig inside this jar (damaged or "
                        + "custom-built) - reinstall the released Cloudes jar");
            } else {
                fail("could not unpack the built-in OneConfig to " + target.getAbsolutePath()
                        + " (disk full or not writable?)");
            }
            return false;
        } catch (Throwable t) {
            fail("could not prepare the built-in OneConfig: " + t);
            return false;
        }
    }

    /**
     * LaunchClassLoader keeps TWO negative caches and both must be purged
     * before the one real load: invalidClasses (a name a failed findClass
     * returned is refused FOREVER) and negativeResourceCache (a name with
     * no bytes is answered with null forever - findClass then calls
     * defineClass with null and dies of an NPE). Anything that probed
     * OneConfig's tweaker name before the seed was on the classpath (an
     * earlier bootstrap attempt, another bundled OneConfig) wedges the real
     * load through either cache; the boot smoke test reproduces exactly
     * that. Best-effort: a failure here only loses the purge, never the
     * launch.
     */
    private void clearNegativeCaches() {
        try {
            Field invalid = LaunchClassLoader.class.getDeclaredField("invalidClasses");
            invalid.setAccessible(true);
            ((java.util.Set<?>) invalid.get(Launch.classLoader)).remove(TWEAKER_CLASS);
            Field negative = LaunchClassLoader.class.getDeclaredField("negativeResourceCache");
            negative.setAccessible(true);
            ((java.util.Set<?>) negative.get(Launch.classLoader)).remove(TWEAKER_CLASS);
        } catch (Throwable t) {
            LOG.warn("Cloudes boot: could not clear the classloader's "
                    + "negative caches: " + t);
        }
    }

    /**
     * Add the seed jar to both class loaders, the same pair of URLs the
     * official loader adds it to: the LaunchClassLoader (transformed
     * loading, where the mod's code resolves OneConfig) and the JVM's
     * parent (delegated package loading).
     */
    private void addUrls(File jar) throws Exception {
        URL url = jar.toURI().toURL();
        Launch.classLoader.addURL(url);
        try {
            ClassLoader parent = Launch.classLoader.getClass().getClassLoader();
            if (parent instanceof URLClassLoader) {
                Method addURL = URLClassLoader.class.getDeclaredMethod("addURL", URL.class);
                addURL.setAccessible(true);
                addURL.invoke(parent, url);
            }
        } catch (Throwable ignored) {
            // parent add is a nicety; the LaunchClassLoader URL is the one
            // the mod actually loads OneConfig through
        }
    }

    // ------------------------------------------------------------------
    // FML bookkeeping: keep the Cloudes jar discoverable as a mod
    // ------------------------------------------------------------------

    /**
     * FML parks tweaker jars on its ignored list (they are assumed to be
     * tweaker-only); the real OneConfig bootstrapper moves its wrapper jars
     * back onto the reparseable list at exactly this point. The same move
     * keeps the Cloudes jar in mod discovery - without it the mod would
     * silently vanish from the mod list.
     */
    private void reparseSelf() {
        try {
            File self = findOwnJar();
            if (self == null) {
                LOG.warn("Cloudes boot: own jar not found for FML mod discovery - "
                        + "the mod may not load");
                return;
            }
            Field ignored = CoreModManager.class.getDeclaredField("ignoredModFiles");
            ignored.setAccessible(true);
            ((List<?>) ignored.get(null)).remove(self.getName());
            CoreModManager.getReparseableCoremods().add(self.getName());
        } catch (Throwable t) {
            LOG.warn("Cloudes boot: could not re-register the jar for FML mod "
                    + "discovery: " + t);
        }
    }

    /**
     * The Cloudes jar: the file-source on the launch class loader whose
     * manifest carries this tweaker as its TweakClass.
     */
    private File findOwnJar() throws Exception {
        String self = OneConfigBootTweaker.class.getName();
        for (URL url : Launch.classLoader.getSources()) {
            try {
                if (!"file".equals(url.toURI().getScheme())) {
                    continue;
                }
                File file = new File(url.toURI());
                if (!file.isFile()) {
                    continue;
                }
                JarFile jar = new JarFile(file);
                try {
                    if (jar.getManifest() != null && self.equals(
                            jar.getManifest().getMainAttributes().getValue("TweakClass"))) {
                        return file;
                    }
                } finally {
                    jar.close();
                }
            } catch (Throwable ignored) {
                // not a readable jar - next source
            }
        }
        return null;
    }

    /**
     * True when some OTHER mod already brings OneConfig (its tweaker is
     * queued or instantiated) - then the bootstrap is theirs, not ours, and
     * running it twice would double-initialize OneConfig.
     */
    private boolean foreignOneConfigBootstrap() {
        try {
            Object queued = Launch.blackboard.get("TweakClasses");
            if (queued instanceof List) {
                for (Object name : (List<?>) queued) {
                    if (name instanceof String && ((String) name).startsWith("cc.polyfrost.oneconfig")) {
                        return true;
                    }
                }
            }
            Object running = Launch.blackboard.get("Tweaks");
            if (running instanceof List) {
                for (Object t : (List<?>) running) {
                    if (t != null && t.getClass().getName().startsWith("cc.polyfrost.oneconfig")) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
            // the blackboard entries are launch-stage only; fall through
        }
        return false;
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    /** The build-time stamp: sha256/url/version of the embedded jar. */
    private Map<String, String> readStamp() {
        try {
            InputStream in = OneConfigBootTweaker.class.getResourceAsStream(EMBED_STAMP);
            if (in == null) {
                return null;
            }
            try {
                java.util.Properties props = new java.util.Properties();
                props.load(in);
                Map<String, String> out = new LinkedHashMap<String, String>();
                for (String key : new String[]{"sha256", "url", "version"}) {
                    String v = props.getProperty(key);
                    if (v != null && v.length() > 0) {
                        out.put(key, v);
                    }
                }
                return out;
            } finally {
                in.close();
            }
        } catch (Throwable t) {
            return null;
        }
    }

    /** A resource inside the Cloudes jar, read fully; null when missing. */
    private byte[] readOwnResource(String path) {
        try {
            InputStream in = OneConfigBootTweaker.class.getResourceAsStream(path);
            if (in == null) {
                return null;
            }
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 20);
                byte[] buffer = new byte[32768];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                return out.toByteArray();
            } finally {
                in.close();
            }
        } catch (Throwable t) {
            return null;
        }
    }

    /** Record the failure and answer without crashing anything. */
    private void fail(String reason) {
        LOG.warn("Cloudes boot: " + reason);
        status("failed", reason);
    }

    /**
     * The bootstrap outcome, handed to the mod (which owns the chat/debug
     * reporting): Launch.blackboard "cloudes.oneconfig.boot" ->
     * {state=ok|external|reused|failed, detail=...}.
     */
    private void status(String state, String detail) {
        try {
            Map<String, String> out = new LinkedHashMap<String, String>();
            out.put("state", state);
            if (detail != null) {
                out.put("detail", detail);
            }
            Launch.blackboard.put("cloudes.oneconfig.boot", out);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------
    // ITweaker - delegate everything to the real OneConfig tweaker
    // ------------------------------------------------------------------

    public void acceptOptions(List<String> args, File gameDir, File assetsDir, String profile) {
        if (delegate == null) {
            return;
        }
        try {
            delegate.acceptOptions(args, gameDir, assetsDir, profile);
        } catch (Throwable t) {
            fail("OneConfig bootstrap aborted at acceptOptions: " + t);
            delegate = null;
        }
    }

    public void injectIntoClassLoader(net.minecraft.launchwrapper.LaunchClassLoader classLoader) {
        if (delegate == null) {
            return;
        }
        try {
            delegate.injectIntoClassLoader(classLoader);
        } catch (Throwable t) {
            fail("OneConfig bootstrap aborted during injection: " + t);
            delegate = null;
        }
    }

    public String getLaunchTarget() {
        // the primary tweaker (FML's) owns the launch target
        return delegate != null ? delegate.getLaunchTarget() : null;
    }

    public String[] getLaunchArguments() {
        if (delegate == null) {
            return new String[0];
        }
        try {
            return delegate.getLaunchArguments();
        } catch (Throwable t) {
            return new String[0];
        }
    }
}
