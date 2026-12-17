package net.zaminmc.armorrepair.helper;

import java.io.File;
import java.nio.file.Files;

import com.google.gson.JsonObject;

import net.zaminmc.armorrepair.CloudesConfig;
import net.zaminmc.armorrepair.profile.ProfileIo;
import net.zaminmc.armorrepair.profile.ProfileManager;

/**
 * HEADLESS PROBE (not part of the shipped test suite runner yet - run via
 * scripts/oc-roundtrip-probe.sh): loads the REAL CloudesConfig with the
 * REAL OneConfig jars on the classpath, no Minecraft. If OneConfig's option
 * classes survive headless class loading, this is a full save/load
 * round-trip test of the shipped config class:
 *
 *   1. init on a temp game dir (first launch path: no legacy files)
 *   2. the Default profile must exist on disk and carry the defaults
 *   3. mutate fields through the command-facing setters (persisted)
 *   4. reload from disk and assert the values came back
 *   5. switch/create/clone/import round-trips against the real save/load
 */
public final class OcRoundTripProbe {

    private static int checks, failed;

    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory("oc-probe").toFile();
        try {
            File configDir = new File(dir, "config");
            configDir.mkdirs();
            // the mod's own log - without it the config failures are silent
            net.zaminmc.armorrepair.DebugLog.init(dir);

            // ---- 1: first launch -------------------------------------------
            boolean loaded;
            try {
                CloudesConfig.init(configDir);
                loaded = CloudesConfig.get() != null;
            } catch (Throwable t) {
                System.out.println("HEADLESS-LOAD-FAILED: " + t);
                java.io.StringWriter sw = new java.io.StringWriter();
                t.printStackTrace(new java.io.PrintWriter(sw));
                System.out.println(sw.toString().substring(0, Math.min(1200, sw.toString().length())));
                loaded = false;
            }
            check("the real CloudesConfig constructs headlessly", loaded);
            if (!loaded) {
                finish();
                return;
            }

            ProfileManager pm = CloudesConfig.profiles();

            // ---- 2: the first profile exists with the defaults -------------
            check("first launch created the Default profile",
                    pm.fileFor("Default").isFile());
            JsonObject settings = ProfileIo.settingsOf(
                    ProfileIo.readDocument(pm.fileFor("Default")));
            check("the profile document carries the schema + mod id",
                    ProfileIo.SCHEMA_VERSION == docInt(pm.fileFor("Default"), "schemaVersion")
                            && "armorrepair".equals(docString(pm.fileFor("Default"), "modId")));
            check("the defaults were serialized (repair command, aim off)",
                    "/repair hand".equals(settings.get("repairCommand").getAsString())
                            && !settings.get("aimAssistEnabled").getAsBoolean());
            check("the manager metadata records the active profile + migration",
                    "Default".equals(pm.getActive()) && pm.hasMigrated());

            // ---- 3: command-facing setters persist -------------------------
            CloudesConfig.setRepairMode("semi");
            CloudesConfig.setAimAssistEnabled(true);
            CloudesConfig.addIgnoredPlayer("Notch");
            CloudesConfig.setDebug(true);
            settings = ProfileIo.settingsOf(ProfileIo.readDocument(pm.fileFor("Default")));
            check("the mode index was persisted",
                    settings.get("repairMode").getAsInt() == 1);
            check("the aim switch was persisted",
                    settings.get("aimAssistEnabled").getAsBoolean());
            check("the ignore list was persisted",
                    settings.get("ignoredPlayers").getAsJsonArray().size() == 1
                            && "Notch".equals(settings.get("ignoredPlayers")
                                    .getAsJsonArray().get(0).getAsString()));

            // ---- 4: reload from disk ---------------------------------------
            mutate(pm, "repairSlot", 7);
            CloudesConfig.get().load();
            check("a disk edit is picked up by load (repair slot 7)",
                    CloudesConfig.repairSlot == 7);
            check("load preserved the other values (aim still on)",
                    CloudesConfig.aimAssistEnabled);

            // ---- 5: create / switch / clone / import ------------------------
            check("create does not activate",
                    "PvP".equals(CloudesConfig.createProfile("PvP"))
                            && "Default".equals(pm.getActive()));
            check("switch applies the destination (defaults again)",
                    CloudesConfig.switchProfile("PvP")
                            && CloudesConfig.repairMode == 0
                            && !CloudesConfig.aimAssistEnabled
                            && CloudesConfig.repairSlot == 3
                            && "PvP".equals(pm.getActive()));
            check("clone is independent",
                    "PvP copy".equals(CloudesConfig.cloneProfile("PvP", "PvP copy")));
            CloudesConfig.switchProfile("PvP copy");
            CloudesConfig.setSafety(false);
            check("the clone's own change stayed in the clone",
                    ProfileIo.settingsOf(ProfileIo.readDocument(pm.fileFor("PvP copy")))
                            .get("requireDoublePress").getAsBoolean() == false);
            check("the clone source was not touched",
                    ProfileIo.settingsOf(ProfileIo.readDocument(pm.fileFor("PvP")))
                            .get("requireDoublePress").getAsBoolean() == true);
            File exported = CloudesConfig.exportProfile("PvP copy");
            check("export produces a full profile document", exported != null && exported.isFile());
            CloudesConfig.switchProfile("Default");
            String err = CloudesConfig.importFrom(exported, "aim-assist");
            check("a section import from an exported file succeeds", err == null);
            check("the section import brought the aim settings (PvP copy defaults)",
                    CloudesConfig.aimAssistEnabled == false);
            check("the section import left the general settings alone (safety stays on)",
                    CloudesConfig.requireDoublePress == true);
            String fail = CloudesConfig.importFrom(new File(dir, "nope.json"), null);
            check("a missing import source fails cleanly", fail != null);

            // ---- section partition: every setting in exactly one section ----
            java.util.Set<String> union = new java.util.HashSet<String>();
            int duplicates = 0;
            for (String sec : CloudesConfig.importSections()) {
                for (String f : CloudesConfig.sectionFields(sec)) {
                    if (!union.add(f)) duplicates++;
                }
            }
            JsonObject saved = ProfileIo.settingsOf(
                    ProfileIo.readDocument(pm.fileFor("Default")));
            java.util.List<String> outsideNames = new java.util.ArrayList<String>();
            for (java.util.Map.Entry<String, com.google.gson.JsonElement> e : saved.entrySet()) {
                if (!union.contains(e.getKey())) outsideNames.add(e.getKey());
            }
            int outside = outsideNames.size();
            if (outside > 0) System.out.println("  outside-section keys: " + outsideNames);
            check("every persisted setting belongs to exactly one import section",
                    duplicates == 0 && outside == 0
                            && union.size() == saved.entrySet().size());

            // ---- 6: corruption recovery ------------------------------------
            Files.copy(pm.fileFor("Default").toPath(),
                    new File(dir, "backup-before-damage.json").toPath());
            java.nio.file.Files.write(pm.fileFor("Default").toPath(),
                    "\u0000torn\u0000".getBytes("UTF-8"));
            CloudesConfig.get().load();
            check("a corrupted active profile is quarantined (kept), then rebuilt",
                    pm.fileFor("Default").isFile()
                            && count(pm.profilesDir(), ".corrupted-") == 1);
            check("the rebuilt profile is a valid document",
                    ProfileIo.settingsOf(
                            ProfileIo.readDocument(pm.fileFor("Default"))) != null);
            check("the mod kept a valid active profile after recovery",
                    pm.getActive() != null && pm.exists(pm.getActive()));

            finish();
        } finally {
            delete(dir);
        }
    }

    // -------------------------------------------------------------- helpers

    private static int docInt(File f, String key) throws Exception {
        return ProfileIo.readDocument(f).get(key).getAsInt();
    }

    private static String docString(File f, String key) throws Exception {
        return ProfileIo.readDocument(f).get(key).getAsString();
    }

    /** Writes one settings key into the profile file on disk. */
    private static void mutate(ProfileManager pm, String key, Object value) throws Exception {
        JsonObject doc = ProfileIo.readDocument(pm.fileFor(pm.getActive()));
        JsonObject s = ProfileIo.settingsOf(doc);
        if (value instanceof Number) {
            s.addProperty(key, (Number) value);
        } else {
            s.addProperty(key, String.valueOf(value));
        }
        ProfileIo.writeDocument(pm.fileFor(pm.getActive()), doc);
    }

    private static int count(File dir, String fragment) {
        int n = 0;
        for (String s : dir.list()) {
            if (s.contains(fragment)) n++;
        }
        return n;
    }

    private static void check(String what, boolean ok) {
        checks++;
        if (!ok) failed++;
        System.out.println((ok ? "  ok    " : "  FAIL  ") + what);
    }

    private static void finish() {
        System.out.println();
        System.out.println(failed == 0
                ? "== OC ROUND-TRIP PROBE: ALL " + checks + " CHECKS PASSED =="
                : "== OC ROUND-TRIP PROBE: " + failed + " OF " + checks + " CHECKS FAILED ==");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void delete(File f) {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                delete(k);
            }
        }
        f.delete();
    }
}
