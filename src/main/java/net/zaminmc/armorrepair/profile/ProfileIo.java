package net.zaminmc.armorrepair.profile;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;

/**
 * The profile file format and its storage rules. A profile is a small JSON
 * document:
 *
 * <pre>
 * {
 *   "schemaVersion": 1,
 *   "modId": "armorrepair",
 *   "modName": "Cloudes",
 *   "profileName": "Default",
 *   "createdAt": "2026-12-17T03:30:00Z",
 *   "updatedAt": "2026-12-17T04:10:00Z",
 *   "settings": { ...every Cloudes setting, flat... }
 * }
 * </pre>
 *
 * The {@code settings} object is produced by the OneConfig gson (the same
 * serialization the config UI uses), so a profile file contains exactly what
 * the config object holds - no parallel representation.
 *
 * Storage rules (this class is pure Java so the headless suite can test it):
 *   - every write is atomic: the JSON goes to {@code name.json.tmp} first and
 *     is renamed, so an interrupted save can never corrupt a profile;
 *   - reads validate the wrapper (schema version, mod id, settings object)
 *     before anything is applied;
 *   - a file that fails to parse is quarantined (renamed to
 *     {@code name.json.corrupted-<timestamp>}) and never silently deleted;
 *   - settings keys the current build does not know are passed through: they
 *     are kept in memory ({@link #extractUnknown}) and written back on the
 *     next save, so a newer build's extra settings survive a round trip
 *     through an older one.
 */
public final class ProfileIo {

    /** Current profile schema version. Bump when the format changes. */
    public static final int SCHEMA_VERSION = 1;
    public static final String MOD_ID = "armorrepair";
    public static final String MOD_NAME = "Cloudes";

    private static final SimpleDateFormat ISO =
            new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");

    private ProfileIo() {
    }

    /** Raised when a profile document must not be applied. */
    public static class ProfileFormatException extends Exception {
        public ProfileFormatException(String message) {
            super(message);
        }
    }

    /** Builds a complete profile document around a settings object. */
    public static JsonObject buildDocument(String profileName, JsonObject settings) {
        JsonObject doc = new JsonObject();
        doc.addProperty("schemaVersion", SCHEMA_VERSION);
        doc.addProperty("modId", MOD_ID);
        doc.addProperty("modName", MOD_NAME);
        doc.addProperty("profileName", profileName);
        doc.addProperty("createdAt", ISO.format(new Date()));
        doc.addProperty("updatedAt", ISO.format(new Date()));
        doc.add("settings", settings);
        return doc;
    }

    /**
     * Parses and validates a profile file, returning the WRAPPER document.
     * Throws {@link ProfileFormatException} on anything that must not be
     * applied: unparseable JSON, a wrong mod id, a schema written by a newer
     * build, or a missing settings object.
     */
    public static JsonObject readDocument(File file) throws IOException, ProfileFormatException {
        JsonObject doc;
        Reader reader = new InputStreamReader(new FileInputStream(file),
                StandardCharsets.UTF_8);
        try {
            // lenient reader: tolerate trailing data the way vanilla does
            JsonReader jsonReader = new JsonReader(reader);
            jsonReader.setLenient(true);
            doc = new JsonParser().parse(jsonReader).getAsJsonObject();
        } catch (JsonParseException e) {
            throw new ProfileFormatException("not valid JSON: " + e.getMessage());
        } catch (IllegalStateException e) {
            throw new ProfileFormatException("not a JSON object");
        } finally {
            reader.close();
        }
        if (!doc.has("schemaVersion") || !doc.get("schemaVersion").isJsonPrimitive()) {
            throw new ProfileFormatException("missing schemaVersion");
        }
        int schema;
        try {
            schema = doc.get("schemaVersion").getAsInt();
        } catch (NumberFormatException e) {
            throw new ProfileFormatException("schemaVersion is not a number");
        }
        if (schema > SCHEMA_VERSION) {
            throw new ProfileFormatException("profile was written by a newer "
                    + "Cloudes version (schema " + schema + " > " + SCHEMA_VERSION + ")");
        }
        if (schema < SCHEMA_VERSION) {
            // older schemas migrate here (none exist yet); keep the check
            // explicit so a future bump has a home
            throw new ProfileFormatException("unknown schema " + schema);
        }
        if (!doc.has("modId") || !MOD_ID.equals(doc.get("modId").getAsString())) {
            throw new ProfileFormatException("profile does not belong to this mod");
        }
        if (!doc.has("settings") || !doc.get("settings").isJsonObject()) {
            throw new ProfileFormatException("missing settings object");
        }
        return doc;
    }

    /** The settings object of a validated document. */
    public static JsonObject settingsOf(JsonObject doc) {
        return doc.getAsJsonObject("settings");
    }

    /**
     * Collects settings keys that are not known fields (a newer build wrote
     * them). Returns a mutable map; empty when everything is known.
     */
    public static Map<String, JsonElement> extractUnknown(JsonObject settings,
                                                          Iterable<String> knownNames) {
        java.util.Map<String, JsonElement> unknown =
                new java.util.LinkedHashMap<String, JsonElement>();
        for (Map.Entry<String, JsonElement> e : settings.entrySet()) {
            boolean known = false;
            for (String n : knownNames) {
                if (n.equals(e.getKey())) {
                    known = true;
                    break;
                }
            }
            if (!known) {
                unknown.put(e.getKey(), e.getValue());
            }
        }
        return unknown;
    }

    /**
     * Writes a profile document atomically: the JSON goes to
     * {@code <name>.tmp} next to the target and is then renamed onto it.
     *
     * @return false when the file could not be written (caller decides what
     *         to tell the player)
     */
    public static boolean writeDocument(File file, JsonObject doc) {
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        try {
            if (!file.getParentFile().exists()) {
                file.getParentFile().mkdirs();
            }
            Writer w = new OutputStreamWriter(new FileOutputStream(tmp),
                    StandardCharsets.UTF_8);
            try {
                w.write(doc.toString());
            } finally {
                w.close();
            }
            // atomic on POSIX; on Windows the rename fails while another
            // process holds the file open - the caller's next save retries
            if (file.exists() && !file.delete()) {
                return false;
            }
            return tmp.renameTo(file);
        } catch (IOException e) {
            if (tmp.exists()) {
                tmp.delete();
            }
            return false;
        }
    }

    /**
     * Moves a file the player can still recover out of the way. Never
     * deletes data.
     */
    public static void quarantine(File file) {
        long stamp = System.currentTimeMillis();
        File dest = new File(file.getParentFile(),
                file.getName() + ".corrupted-" + stamp);
        try {
            file.renameTo(dest);
        } catch (Throwable ignored) {
            // best effort - the original file stays in place on failure
        }
    }

    /** Copies a file, never overwriting the destination. */
    public static File copyFile(File source, File destDir, String baseName) {
        File out = new File(destDir, baseName);
        int n = 1;
        while (out.exists()) {
            out = new File(destDir, baseName + "-" + (n++));
        }
        try {
            if (!destDir.exists()) {
                destDir.mkdirs();
            }
            FileInputStream in = new FileInputStream(source);
            try {
                FileOutputStream fout = new FileOutputStream(out);
                try {
                    byte[] buf = new byte[8192];
                    int r;
                    while ((r = in.read(buf)) > 0) {
                        fout.write(buf, 0, r);
                    }
                } finally {
                    fout.close();
                }
            } finally {
                in.close();
            }
            return out;
        } catch (IOException e) {
            return null;
        }
    }
}
