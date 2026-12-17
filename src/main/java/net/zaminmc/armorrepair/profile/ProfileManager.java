package net.zaminmc.armorrepair.profile;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.regex.Pattern;

import com.google.gson.JsonObject;

/**
 * The profile manager - file operations and name rules for Cloudes' own
 * profile system. Layout (under the game's {@code config/armorrepair/}):
 *
 * <pre>
 * profiles/&lt;Name&gt;.json      one file per profile (the full settings)
 * exports/&lt;Name&gt;-&lt;time&gt;.json exported profiles (never overwritten)
 * profile-manager.json       {"schemaVersion": 1, "active": "&lt;name&gt;"}
 * </pre>
 *
 * The manager metadata holds ONLY the active-profile name - every actual
 * setting lives inside a profile file. All operations are safe against
 * missing, locked or corrupted files: reads tolerate failure and writes are
 * atomic (see {@link ProfileIo}). This class is pure Java (no Minecraft, no
 * OneConfig) so the headless suite can test the real thing.
 */
public final class ProfileManager {

    /** The profile created on first launch and never deletable as the last one. */
    public static final String DEFAULT_PROFILE = "Default";
    private static final int MAX_NAME = 32;
    /** User-friendly names: start alphanumeric, then letters/digits/space/_-() . */
    private static final Pattern NAME = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9 _()\\-]*$");

    private final File dataDir;
    private final File profilesDir;
    private final File exportsDir;
    private final File managerFile;
    /** The active profile name (in memory; persisted in profile-manager.json). */
    private String active;
    /** Set once the legacy configuration has been migrated into profiles. */
    private boolean migrated;

    public ProfileManager(File configDir) {
        this.dataDir = new File(configDir, "armorrepair");
        this.profilesDir = new File(dataDir, "profiles");
        this.exportsDir = new File(dataDir, "exports");
        this.managerFile = new File(dataDir, "profile-manager.json");
    }

    // ------------------------------------------------------------ locations

    public File dataDir() {
        return dataDir;
    }

    public File profilesDir() {
        return profilesDir;
    }

    public File exportsDir() {
        return exportsDir;
    }

    /** The profile file for a name (already-validated names only). */
    public File fileFor(String name) {
        return new File(profilesDir, name + ".json");
    }

    // ------------------------------------------------------------ names

    /** True when the name is a valid profile name. */
    public static boolean isNameValid(String name) {
        return name != null && name.length() <= MAX_NAME
                && !name.trim().isEmpty() && NAME.matcher(name).matches();
    }

    /** True when a profile with this name exists (case-insensitive). */
    public boolean exists(String name) {
        String wanted = name == null ? null : name.toLowerCase();
        for (String p : listProfiles()) {
            if (p.toLowerCase().equals(wanted)) {
                return true;
            }
        }
        return false;
    }

    /** The stored name matching {@code name} case-insensitively, or null. */
    public String canonicalName(String name) {
        String wanted = name == null ? null : name.toLowerCase();
        for (String p : listProfiles()) {
            if (p.toLowerCase().equals(wanted)) {
                return p;
            }
        }
        return null;
    }

    // ------------------------------------------------------------ listing

    /** All profile names from the profiles dir (file names, sorted). */
    public List<String> listProfiles() {
        String[] files = profilesDir.list(new java.io.FilenameFilter() {
            public boolean accept(File dir, String n) {
                return n.endsWith(".json") && new File(dir, n).isFile();
            }
        });
        List<String> out = new ArrayList<String>();
        if (files != null) {
            for (String f : files) {
                out.add(f.substring(0, f.length() - ".json".length()));
            }
        }
        Collections.sort(out, String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    /** The first profile that actually exists on disk, or null. */
    public String firstExistingProfile() {
        List<String> all = listProfiles();
        return all.isEmpty() ? null : all.get(0);
    }

    public boolean hasAnyProfile() {
        return !listProfiles().isEmpty();
    }

    // ------------------------------------------------------------ active

    /** The active profile name (restored from profile-manager.json). */
    public String getActive() {
        return active;
    }

    /**
     * Restores the manager metadata: the active-profile reference. When the
     * metadata is missing or unreadable the active profile falls back to
     * {@link #DEFAULT_PROFILE} when it exists, else to the first profile on
     * disk - the reference is never left pointing at nothing.
     */
    public void restoreActive() {
        // the manager file is read tolerantly (missing, corrupted or foreign
        // content all fall back to the rules below)
        JsonObject state = readManagerState();
        String stored = null;
        if (state != null && state.has("active") && state.get("active").isJsonPrimitive()) {
            stored = state.get("active").getAsString();
        }
        if (state != null && state.has("migrated") && state.get("migrated").isJsonPrimitive()) {
            migrated = state.get("migrated").getAsBoolean();
        }
        if (stored != null && exists(stored)) {
            active = canonicalName(stored);
            return;
        }
        // missing manager file, unreadable content, or a dangling reference:
        // the reference must never point at nothing
        if (exists(DEFAULT_PROFILE)) {
            active = canonicalName(DEFAULT_PROFILE);
        } else {
            active = firstExistingProfile();
        }
        if (active != null) {
            persistActive();
        }
    }

    /** Sets the active reference and persists it immediately. */
    public void setActive(String name) {
        this.active = name;
        persistActive();
    }

    /** True when the legacy configuration was already migrated (once ever). */
    public boolean hasMigrated() {
        return migrated;
    }

    /** Marks the migration as done and persists the manager metadata. */
    public void markMigrated() {
        this.migrated = true;
        persistActive();
    }

    /** The stored manager state (active name + migration flag), tolerant. */
    private JsonObject readManagerState() {
        try {
            if (!managerFile.isFile()) {
                return null;
            }
            FileInputStream in = new FileInputStream(managerFile);
            try {
                InputStreamReader r = new InputStreamReader(in,
                        java.nio.charset.StandardCharsets.UTF_8);
                try {
                    com.google.gson.JsonObject o = new com.google.gson.JsonParser()
                            .parse(new com.google.gson.stream.JsonReader(r)).getAsJsonObject();
                    return o;
                } finally {
                    r.close();
                }
            } finally {
                in.close();
            }
        } catch (Exception e) {
            return null;
        }
    }

    private void persistActive() {
        JsonObject o = new JsonObject();
        o.addProperty("schemaVersion", ProfileIo.SCHEMA_VERSION);
        o.addProperty("modId", ProfileIo.MOD_ID);
        o.addProperty("active", active == null ? "" : active);
        o.addProperty("migrated", migrated);
        ProfileIo.writeDocument(managerFile, o);
    }

    // ------------------------------------------------------------ lifecycle

    /**
     * Creates an empty profile file holding {@code settings}. The caller
     * (the config) decides what a new profile contains - usually the mod's
     * defaults. Does NOT change the active profile.
     *
     * @return the stored name, or null when the name was invalid, taken, or
     *         the file could not be written
     */
    public String create(String name, JsonObject settings) {
        String trimmed = name == null ? null : name.trim();
        if (!isNameValid(trimmed)) {
            return null;
        }
        if (exists(trimmed)) {
            return null;
        }
        JsonObject doc = ProfileIo.buildDocument(trimmed, settings);
        if (!ProfileIo.writeDocument(fileFor(trimmed), doc)) {
            return null;
        }
        return trimmed;
    }

    /**
     * Creates a profile with the next free {@code New profile} style name.
     *
     * @return the stored name, or null when the file could not be written
     */
    public String createAuto(JsonObject settings) {
        List<String> taken = new ArrayList<String>();
        for (String p : listProfiles()) {
            taken.add(p.toLowerCase());
        }
        if (!taken.contains(DEFAULT_PROFILE.toLowerCase())) {
            return create(DEFAULT_PROFILE, settings);
        }
        for (int i = 2; i < 100; i++) {
            String candidate = "Profile " + i;
            if (!taken.contains(candidate.toLowerCase())) {
                return create(candidate, settings);
            }
        }
        // 98 profiles named "Profile N" - fall back to a timestamp name
        return create("Profile " + System.currentTimeMillis() % 100000, settings);
    }

    /**
     * Clones {@code source} into {@code newName} as an independent copy -
     * the new file gets its own metadata and the same settings, and later
     * edits of either file never touch the other.
     *
     * @return the stored name, or null on any failure
     */
    public String clone(String source, String newName) {
        String src = canonicalName(source);
        if (src == null) {
            return null;
        }
        try {
            JsonObject doc = ProfileIo.readDocument(fileFor(src));
            JsonObject copy = ProfileIo.buildDocument(newName.trim(),
                    ProfileIo.settingsOf(doc));
            if (!ProfileIo.writeDocument(fileFor(newName.trim()), copy)) {
                return null;
            }
            return newName.trim();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Renames a profile file without touching its settings, and keeps the
     * active reference correct when the renamed profile is active.
     *
     * @return the new name, or null on any failure
     */
    public String rename(String oldName, String newName) {
        String src = canonicalName(oldName);
        String trimmed = newName == null ? null : newName.trim();
        if (src == null || !isNameValid(trimmed) || exists(trimmed)) {
            return null;
        }
        File from = fileFor(src);
        File to = fileFor(trimmed);
        try {
            JsonObject doc = ProfileIo.readDocument(from);
            doc.addProperty("profileName", trimmed);
            if (!ProfileIo.writeDocument(to, doc)) {
                return null;
            }
            if (!from.delete()) {
                // the rename must not leave two profiles with one name's
                // settings; roll back the new file rather than keep both
                to.delete();
                return null;
            }
        } catch (Exception e) {
            return null;
        }
        if (active != null && active.equalsIgnoreCase(src)) {
            active = trimmed;
            persistActive();
        }
        return trimmed;
    }

    /**
     * Deletes a profile file. Refuses to delete the last profile (the mod
     * must always operate using an active profile). Deleting the ACTIVE
     * profile moves the active reference to another existing profile first.
     *
     * @return true when the profile was deleted
     */
    public boolean delete(String name) {
        String target = canonicalName(name);
        if (target == null) {
            return false;
        }
        List<String> all = listProfiles();
        if (all.size() <= 1) {
            return false;
        }
        if (active != null && active.equalsIgnoreCase(target)) {
            String next = null;
            for (String p : all) {
                if (!p.equalsIgnoreCase(target)) {
                    next = p;
                    break;
                }
            }
            if (next == null) {
                return false;
            }
            setActive(next);
        }
        return fileFor(target).delete();
    }

    // ------------------------------------------------------------ exports

    /**
     * Copies a profile into the exports dir under a timestamped name. The
     * export is a complete profile document (settings + metadata), so it can
     * be imported again or handed to another player.
     *
     * @return the exported file, or null on any failure
     */
    public File export(String name) {
        String src = canonicalName(name);
        if (src == null) {
            return null;
        }
        File from = fileFor(src);
        if (!from.isFile()) {
            return null;
        }
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date());
        return ProfileIo.copyFile(from, exportsDir, src + "-" + stamp + ".json");
    }

    /**
     * Resolves an import source: an existing profile name OR a file in the
     * exports dir (with or without the .json extension). Returns the file to
     * import, or null when the source does not exist.
     */
    public File resolveImportSource(String source) {
        if (source == null || source.trim().isEmpty()) {
            return null;
        }
        String trimmed = source.trim();
        String internal = canonicalName(trimmed);
        if (internal != null && fileFor(internal).isFile()) {
            return fileFor(internal);
        }
        String name = trimmed.endsWith(".json") ? trimmed : trimmed + ".json";
        File exported = new File(exportsDir, name);
        // no path traversal: File.resolve keeps any "../" inside the name,
        // so check the canonical path really stays inside exports/
        try {
            if (exported.getCanonicalPath().startsWith(
                    exportsDir.getCanonicalPath() + File.separator)
                    && exported.isFile()) {
                return exported;
            }
        } catch (IOException ignored) {
            return null;
        }
        return null;
    }

    /** Tab-completion candidates: profile names + export file names. */
    public List<String> listImportSources() {
        List<String> out = new ArrayList<String>();
        out.addAll(listProfiles());
        String[] files = exportsDir.list(new java.io.FilenameFilter() {
            public boolean accept(File dir, String n) {
                return n.endsWith(".json") && new File(dir, n).isFile();
            }
        });
        if (files != null) {
            Arrays.sort(files, String.CASE_INSENSITIVE_ORDER);
            out.addAll(Arrays.asList(files));
        }
        return out;
    }
}
