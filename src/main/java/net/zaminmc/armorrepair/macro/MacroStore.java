package net.zaminmc.armorrepair.macro;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

/**
 * The macro store - {@code config/armorrepair/macros.json}, the same
 * shape the 5zig text-macro configuration uses: a wrapper object with a
 * {@code macros} array of {keys, message, autoSend} entries.
 *
 * Safety rules (mirroring the mod's own config handling):
 *   - every entry is SANITIZED on load and save: keys are sorted and
 *     deduped, the chord is capped at five keys, the message is capped
 *     at 256 characters, entries without keys or without a message are
 *     dropped (a half-finished GUI entry never survives a save);
 *   - a damaged file (a crash mid-write, a hand edit gone wrong) is
 *     renamed to {@code macros.json.broken} and the mod starts with an
 *     empty list instead of losing the file or crashing the client;
 *   - saves are atomic: the JSON is written to a .tmp file and renamed,
 *     so a power cut can never leave a half-written macros.json behind.
 *
 * Minecraft-free by design - the headless rig round-trips real files
 * through this class.
 */
public final class MacroStore {

    /** The chat field's own length limit - macros cannot exceed it. */
    public static final int MAX_MESSAGE = 256;

    private static final Gson GSON = new Gson();
    private static final Charset UTF8 = Charset.forName("UTF-8");

    /** The wrapper object that is serialized (the 5zig file shape). */
    static final class MacroList {
        List<TextMacro> macros = new ArrayList<TextMacro>();
    }

    private MacroStore() {
    }

    /**
     * Load and sanitize the store. A missing file is an empty list; a
     * damaged file is moved aside (.broken) and an empty list is
     * returned.
     */
    public static List<TextMacro> load(File file) {
        if (!file.isFile()) {
            return new ArrayList<TextMacro>();
        }
        FileInputStream in = null;
        try {
            in = new FileInputStream(file);
            MacroList parsed = GSON.fromJson(new InputStreamReader(in, UTF8),
                    MacroList.class);
            List<TextMacro> macros = parsed == null
                    ? new ArrayList<TextMacro>() : parsed.macros;
            sanitize(macros);
            return macros;
        } catch (IOException e) {
            quarantine(file);
            return new ArrayList<TextMacro>();
        } catch (JsonParseException e) {
            quarantine(file);
            return new ArrayList<TextMacro>();
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    /**
     * Sanitize, drop empty entries and write the store atomically.
     *
     * @return false when the write failed (the caller decides what to
     *         tell the player)
     */
    public static boolean save(File file, List<TextMacro> macros) {
        List<TextMacro> clean = new ArrayList<TextMacro>();
        for (TextMacro macro : macros) {
            if (!macro.isEmpty()) {
                clean.add(macro);
            }
        }
        sanitize(clean);
        MacroList wrapper = new MacroList();
        wrapper.macros = clean;
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        try {
            Writer out = new OutputStreamWriter(new FileOutputStream(tmp), UTF8);
            try {
                out.write(GSON.toJson(wrapper));
            } finally {
                out.close();
            }
            // atomic replace: the reader above sees either the old or the
            // new file, never a half-written one
            if (file.exists() && !file.delete()) {
                return false;
            }
            return tmp.renameTo(file);
        } catch (IOException e) {
            tmp.delete();
            return false;
        }
    }

    /**
     * Repair one macro list in place: sort + dedupe keys, cap the chord
     * at five keys, cap the message at 256 characters, drop entries with
     * no keys or no message, and reset the transient latch (a loaded
     * macro starts un-fired).
     */
    public static void sanitize(List<TextMacro> macros) {
        List<TextMacro> out = new ArrayList<TextMacro>();
        for (TextMacro macro : macros) {
            if (macro == null) {
                continue;
            }
            macro.setMessage(macro.getMessage() == null ? ""
                    : macro.getMessage());
            if (macro.getMessage().length() > MAX_MESSAGE) {
                macro.setMessage(macro.getMessage().substring(0, MAX_MESSAGE));
            }
            MacroKeys.sort(macro.getKeys());
            while (macro.getKeys().size() > MacroKeys.MAX_KEYS) {
                macro.getKeys().remove(macro.getKeys().size() - 1);
            }
            macro.pressed = false;
            if (!macro.isEmpty()) {
                out.add(macro);
            }
        }
        macros.clear();
        macros.addAll(out);
    }

    /** Move an unreadable file aside so the user's data stays inspectable. */
    private static void quarantine(File file) {
        File broken = new File(file.getParentFile(), file.getName() + ".broken");
        broken.delete();
        file.renameTo(broken);
    }
}
