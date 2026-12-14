package net.zaminmc.armorrepair;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * v4.6.3: crash-safe storage for the mod's config files. A sudden power cut
 * or a hard shutdown can leave config/armorrepair.cfg (and the profile file)
 * empty, truncated or garbled - Forge then parses defaults over it, and
 * every setting and the AimHelper ignore list are gone. The known failure
 * shapes, straight from the Forge 1.8.9 source: {@code save()} writes the
 * file directly (no temp + rename), a parse error makes the Configuration
 * constructor rename the damaged file to {@code <name>_<timestamp>.errored}
 * and start from defaults, and a zero-byte or tail-truncated file parses as
 * an empty/partial config that the next save() quietly overwrites.
 *
 * This class keeps a {@code <name>.cfg.bak} next to every protected file and
 * gives it two guarantees:
 *
 *   - the backup is only ever refreshed from a file that just validated
 *     (Forge's own "# Configuration file" header, balanced category braces,
 *     every expected category present), so it always holds the last
 *     known-good content
 *   - before a file is loaded, a damaged main file is replaced by the backup
 *     - so the settings survive the crash instead of resetting
 *
 * The backup write itself goes temp-file + flush + atomic rename, so a power
 * cut during a backup refresh can at worst leave the PREVIOUS backup in
 * place, never a half-written one. Everything here is plain java.io on
 * purpose: the class runs in the headless test suite without Minecraft.
 */
public final class ConfigBackup {

    private static final Charset UTF8 = Charset.forName("UTF-8");

    /** The header line every Forge-saved config file starts with. */
    private static final String FORGE_HEADER = "# Configuration file";

    private ConfigBackup() {
    }

    /**
     * Boot-time recovery for one config file: when the main file is missing
     * or damaged and the backup validates, the backup is copied over the
     * main file before anything parses it.
     *
     * @return true when the main file was restored from the backup
     */
    public static boolean recover(File main, String... requiredCategories) {
        if (main == null) return false;
        File bak = backupOf(main);
        try {
            if (!isGood(bak, requiredCategories)) return false;
            if (isGood(main, requiredCategories)) return false;
            copyDurably(bak, main);
            return true;
        } catch (Throwable t) {
            return false; // never let recovery take the mod down
        }
    }

    /**
     * After a successful save (or load): when the main file validates, make
     * the backup match it. A file that does not validate is NEVER copied
     * over the backup - the last known-good content stays.
     *
     * @return true when the backup now holds the main file's content
     */
    public static boolean refresh(File main, String... requiredCategories) {
        if (main == null) return false;
        File bak = backupOf(main);
        try {
            if (!isGood(main, requiredCategories)) return false;
            if (bak.isFile() && sameBytes(main, bak)) return true;
            copyDurably(main, bak);
            return true;
        } catch (Throwable t) {
            return false; // a failed backup refresh must not break the save
        }
    }

    /**
     * True when the file reads like one of OUR config files: non-empty,
     * starting with Forge's header line, with balanced category braces and
     * every expected category present. Deliberately a text-level check -
     * it must catch empty, tail-truncated and garbled files WITHOUT handing
     * them to Forge's parser first (which would rename them to .errored and
     * reset the config to defaults before we could intervene).
     */
    public static boolean isGood(File f, String... requiredCategories) {
        if (f == null || !f.isFile() || f.length() == 0) return false;
        String text;
        try {
            text = readText(f);
        } catch (IOException e) {
            return false;
        }
        if (!text.startsWith(FORGE_HEADER)) return false;
        int open = 0;
        int close = 0;
        for (String rawLine : text.split("\r?\n")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("#")) continue; // comments never count
            if (line.equals("}")) {
                close++;
            } else if (line.endsWith("{")) {
                open++;
            }
        }
        if (open == 0 || open != close) return false; // torn write / garbled structure
        for (String category : requiredCategories) {
            if (!text.contains("\n" + category + " {") && !text.startsWith(category + " {")) {
                return false; // the file never held (or lost) this category
            }
        }
        return true;
    }

    /** The backup path for a main file: <name>.cfg.bak next to it. */
    static File backupOf(File main) {
        return new File(main.getParentFile(), main.getName() + ".bak");
    }

    /**
     * Durable copy: write to a temp file in the same directory, flush it all
     * the way to the disk, then swap it into place with an atomic rename. A
     * power cut mid-copy leaves either the old or the new target file, never
     * a half-written one.
     */
    private static void copyDurably(File src, File dst) throws IOException {
        Path tmp = new File(dst.getParentFile(),
                dst.getName() + ".tmp").toPath();
        byte[] data = readBytes(src);
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(tmp.toFile());
            out.write(data);
            out.flush();
            out.getFD().sync(); // the content reaches the disk before the rename
            out.close();
            out = null;
            try {
                Files.move(tmp, dst.toPath(), StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException unsupported) {
                Files.move(tmp, dst.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static boolean sameBytes(File a, File b) throws IOException {
        if (!a.isFile() || !b.isFile() || a.length() != b.length()) return false;
        return java.util.Arrays.equals(readBytes(a), readBytes(b));
    }

    private static byte[] readBytes(File f) throws IOException {
        FileInputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    private static String readText(File f) throws IOException {
        return new String(readBytes(f), UTF8);
    }
}
