package net.zaminmc.armorrepair.profile;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.zaminmc.armorrepair.macro.MacroStore;
import net.zaminmc.armorrepair.macro.TextMacro;

/**
 * One-time migration of the pre-profile configuration into the profile
 * system. Reads (never writes) the three legacy files:
 *
 * <pre>
 * config/armorrepair.cfg          Forge categories: general, timing, detection,
 *                                 debug, aimhelper, qol, bowhelper, autotools
 * config/armorrepair-profile.cfg  the learned manual-repair profile
 * config/armorrepair/macros.json  the text macros
 * </pre>
 *
 * The values are exposed through {@link LegacyValues}; the config decides
 * which field each one lands in. The legacy files themselves are LEFT IN
 * PLACE untouched - they are the backup, so a failed migration can always be
 * retried by hand. This class is pure Java (the .cfg parser below is a small
 * reader for Forge's regular config syntax) so the headless suite can test
 * the real migration.
 */
public final class LegacyMigrator {

    private static final Pattern CATEGORY = Pattern.compile("^\\s*([A-Za-z0-9_-]+)\\s*\\{\\s*$");
    private static final Pattern BOOL = Pattern.compile("^\\s*B:([^=\\s]+)\\s*=\\s*(.*)$");
    private static final Pattern INT = Pattern.compile("^\\s*I:([^=\\s]+)\\s*=\\s*(-?[0-9]+)\\s*$");
    private static final Pattern DOUBLE = Pattern.compile("^\\s*D:([^=\\s]+)\\s*=\\s*(-?[0-9.eE+-]+)\\s*$");
    private static final Pattern STRING = Pattern.compile("^\\s*S:([^=\\s]+)\\s*=\\s*(.*)$");
    private static final Pattern LIST_START = Pattern.compile("^\\s*[SIDB]:([^=\\s]+)\\s*<\\s*$");
    private static final Pattern LIST_END = Pattern.compile("^\\s*>\\s*$");

    private LegacyMigrator() {
    }

    /** The typed values from the legacy files (immutable view). */
    public static final class LegacyValues {
        private final Map<String, Map<String, Object>> categories = new LinkedHashMap<String, Map<String, Object>>();
        final List<TextMacro> macros;
        final int[] delays;
        final String[] sources;
        final int emaTicks;
        final int replaysSent;
        final int replaySuccesses;
        final int playerSamples;
        final int chatSamples;

        LegacyValues(Map<String, Map<String, Object>> categories, List<TextMacro> macros,
                     int[] delays, String[] sources, int emaTicks, int replaysSent,
                     int replaySuccesses, int playerSamples, int chatSamples) {
            this.categories.putAll(categories);
            this.macros = macros;
            this.delays = delays;
            this.sources = sources;
            this.emaTicks = emaTicks;
            this.replaysSent = replaysSent;
            this.replaySuccesses = replaySuccesses;
            this.playerSamples = playerSamples;
            this.chatSamples = chatSamples;
        }

        /** True when at least one legacy setting was found. */
        public boolean any() {
            if (!categories.isEmpty() || (macros != null && !macros.isEmpty())) {
                return true;
            }
            return delays != null && delays.length > 0;
        }

        public List<TextMacro> macros() {
            return macros == null ? new ArrayList<TextMacro>() : macros;
        }

        /** The learned manual-repair profile, or null when none was stored. */
        public net.zaminmc.armorrepair.ManualProfile manualProfile() {
            if (delays == null || delays.length == 0) {
                return null;
            }
            return net.zaminmc.armorrepair.ManualProfile.load(delays, sources,
                    emaTicks, replaysSent, replaySuccesses, playerSamples, chatSamples);
        }

        public Boolean getBool(String category, String key) {
            Object v = value(category, key);
            return v instanceof Boolean ? (Boolean) v : null;
        }

        public Integer getInt(String category, String key) {
            Object v = value(category, key);
            if (v instanceof Integer) {
                return (Integer) v;
            }
            if (v instanceof Double) {
                return Integer.valueOf((int) Math.round((Double) v));
            }
            return null;
        }

        public Float getFloat(String category, String key) {
            Object v = value(category, key);
            if (v instanceof Double) {
                return Float.valueOf((float) (double) (Double) v);
            }
            return null;
        }

        public String getString(String category, String key) {
            Object v = value(category, key);
            return v instanceof String ? (String) v : null;
        }

        public List<String> getList(String category, String key) {
            Object v = value(category, key);
            if (v instanceof List) {
                List<String> out = new ArrayList<String>();
                for (Object o : (List<?>) v) {
                    if (o != null && !String.valueOf(o).trim().isEmpty()) {
                        out.add(String.valueOf(o).trim());
                    }
                }
                return out;
            }
            return null;
        }

        private Object value(String category, String key) {
            Map<String, Object> c = categories.get(category);
            return c == null ? null : c.get(key);
        }
    }

    /**
     * Reads the legacy files. Returns null when none of them exists (a
     * brand-new install has nothing to migrate).
     */
    public static LegacyValues read(File configDir) {
        File cfg = new File(configDir, "armorrepair.cfg");
        File profileCfg = new File(configDir, "armorrepair-profile.cfg");
        File macros = new File(new File(configDir, "armorrepair"), "macros.json");
        if (!cfg.isFile() && !profileCfg.isFile() && !macros.isFile()) {
            return null;
        }

        Map<String, Map<String, Object>> categories = new HashMap<String, Map<String, Object>>();
        if (cfg.isFile()) {
            parseCfg(cfg, categories);
        }

        int[] delays = null;
        String[] sources = null;
        int ema = -1, replays = 0, successes = 0, playerSamples = 0, chatSamples = 0;
        if (profileCfg.isFile()) {
            Map<String, Map<String, Object>> p = new HashMap<String, Map<String, Object>>();
            parseCfg(profileCfg, p);
            Map<String, Object> c = p.get("profile");
            if (c != null) {
                delays = intList(c.get("delays"));
                sources = stringList(c.get("sources"));
                ema = intOf(c.get("emaTicks"), -1);
                replays = intOf(c.get("replaysSent"), 0);
                successes = intOf(c.get("replaySuccesses"), 0);
                playerSamples = intOf(c.get("playerSamples"), 0);
                chatSamples = intOf(c.get("chatSamples"), 0);
            }
        }

        List<TextMacro> macroList = new ArrayList<TextMacro>();
        if (macros.isFile()) {
            try {
                macroList.addAll(MacroStore.load(macros));
            } catch (Throwable ignored) {
                // a broken macros.json must never block the migration -
                // MacroStore.load quarantines the file on its own
            }
        }

        return new LegacyValues(categories, macroList, delays, sources, ema,
                replays, successes, playerSamples, chatSamples);
    }

    /**
     * Parses one Forge-style .cfg file into category -> key -> value maps.
     * Every read is tolerant: a hand-edited file can never crash the
     * migration.
     */
    static void parseCfg(File file, Map<String, Map<String, Object>> out) {
        String current = null;
        String listKey = null;
        List<String> list = null;
        InputStreamReader reader = null;
        try {
            reader = new InputStreamReader(new FileInputStream(file),
                    java.nio.charset.StandardCharsets.UTF_8);
            java.io.BufferedReader r = new java.io.BufferedReader(reader);
            String line;
            while ((line = r.readLine()) != null) {
                if (listKey != null) {
                    if (LIST_END.matcher(line).matches()) {
                        out.get(current).put(listKey, list);
                        listKey = null;
                        list = null;
                    } else {
                        String item = unquote(line.trim());
                        // tolerate hand-written trailing commas
                        if (item.endsWith(",")) {
                            item = item.substring(0, item.length() - 1).trim();
                        }
                        list.add(item);
                    }
                    continue;
                }
                Matcher m = CATEGORY.matcher(line);
                if (m.matches()) {
                    current = m.group(1);
                    if (!out.containsKey(current)) {
                        out.put(current, new LinkedHashMap<String, Object>());
                    }
                    continue;
                }
                if (current == null) {
                    continue;
                }
                m = BOOL.matcher(line);
                if (m.matches()) {
                    out.get(current).put(m.group(1),
                            Boolean.valueOf(m.group(2).trim().equalsIgnoreCase("true")));
                    continue;
                }
                m = INT.matcher(line);
                if (m.matches()) {
                    try {
                        out.get(current).put(m.group(1),
                                Integer.valueOf(m.group(2).trim()));
                    } catch (NumberFormatException ignored) {
                    }
                    continue;
                }
                m = DOUBLE.matcher(line);
                if (m.matches()) {
                    try {
                        out.get(current).put(m.group(1),
                                Double.valueOf(m.group(2).trim()));
                    } catch (NumberFormatException ignored) {
                    }
                    continue;
                }
                m = LIST_START.matcher(line);
                if (m.matches()) {
                    listKey = m.group(1);
                    list = new ArrayList<String>();
                    continue;
                }
                m = STRING.matcher(line);
                if (m.matches()) {
                    out.get(current).put(m.group(1), unquote(m.group(2).trim()));
                }
            }
            r.close();
        } catch (IOException ignored) {
            // partial parse is fine - whatever was read migrates
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    /** Forge quotes strings that contain special characters. */
    private static String unquote(String v) {
        if (v.length() >= 2 && v.charAt(0) == '"' && v.charAt(v.length() - 1) == '"') {
            return v.substring(1, v.length() - 1);
        }
        return v;
    }

    private static int[] intList(Object v) {
        if (!(v instanceof List)) {
            return null;
        }
        List<?> l = (List<?>) v;
        int[] out = new int[l.size()];
        for (int i = 0; i < l.size(); i++) {
            try {
                out[i] = Integer.parseInt(String.valueOf(l.get(i)).trim());
            } catch (NumberFormatException e) {
                out[i] = 0;
            }
        }
        return out;
    }

    private static String[] stringList(Object v) {
        if (!(v instanceof List)) {
            return null;
        }
        List<?> l = (List<?>) v;
        String[] out = new String[l.size()];
        for (int i = 0; i < l.size(); i++) {
            out[i] = String.valueOf(l.get(i));
        }
        return out;
    }

    private static int intOf(Object v, int def) {
        if (v instanceof Integer) {
            return (Integer) v;
        }
        if (v instanceof Double) {
            return (int) Math.round((Double) v);
        }
        return def;
    }
}
