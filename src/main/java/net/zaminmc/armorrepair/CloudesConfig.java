package net.zaminmc.armorrepair;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.zaminmc.armorrepair.macro.GuiMacroList;
import net.zaminmc.armorrepair.macro.MacroManager;
import net.zaminmc.armorrepair.macro.MacroStore;
import net.zaminmc.armorrepair.macro.TextMacro;
import net.zaminmc.armorrepair.profile.LegacyMigrator;
import net.zaminmc.armorrepair.profile.ProfileIo;
import net.zaminmc.armorrepair.profile.ProfileManager;

import cc.polyfrost.oneconfig.config.Config;
import cc.polyfrost.oneconfig.config.annotations.Button;
import cc.polyfrost.oneconfig.config.annotations.Dropdown;
import cc.polyfrost.oneconfig.config.annotations.Info;
import cc.polyfrost.oneconfig.config.annotations.KeyBind;
import cc.polyfrost.oneconfig.config.annotations.Slider;
import cc.polyfrost.oneconfig.config.annotations.Switch;
import cc.polyfrost.oneconfig.config.annotations.Text;
import cc.polyfrost.oneconfig.config.core.OneKeyBind;
import cc.polyfrost.oneconfig.config.data.InfoType;
import cc.polyfrost.oneconfig.config.data.Mod;
import cc.polyfrost.oneconfig.config.data.ModType;
import cc.polyfrost.oneconfig.gui.OneConfigGui;
import cc.polyfrost.oneconfig.gui.pages.ModConfigPage;
import cc.polyfrost.oneconfig.internal.config.Preferences;
import cc.polyfrost.oneconfig.internal.config.core.KeyBindHandler;
import cc.polyfrost.oneconfig.utils.TickDelay;
import cc.polyfrost.oneconfig.utils.gui.GuiUtils;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;

/**
 * THE configuration of the mod - the complete settings stack, powered by the
 * embedded OneConfig framework (settings UI, option engine, serialization).
 * Every persistent, user-configurable value of the mod is a field of this
 * class; the active profile file is the single durable source of truth.
 *
 * PROFILES: the mod always operates using an active profile
 * (config/armorrepair/profiles/&lt;Name&gt;.json). Loading, switching, saving
 * and migrating profiles is handled by {@link ProfileManager} +
 * {@link ProfileIo}; the overridden {@link #save()}/{@link #load()} redirect
 * OneConfig's persistence there, so OneConfig's own global profile storage
 * is never written and a profile switch can never touch another mod's
 * configuration. The config is deliberately NOT registered in OneConfig's
 * global mod list (see {@link #initialize()}), which keeps Cloudes out of
 * OneConfig's mod browser and immune to its global profile switches.
 *
 * The fields are STATIC on purpose: OneConfig's gson serializes statics, and
 * every module reads its settings directly from here (one declaration = the
 * UI surface, the persisted value AND the runtime value). F9 (rebindable)
 * opens the settings screen.
 */
public class CloudesConfig extends Config {

    // ------------------------------------------------------------------
    // runtime plumbing (transient - never part of a profile)
    // ------------------------------------------------------------------

    private static transient CloudesConfig instance;
    private static transient ProfileManager manager;
    private static transient File gameConfigDir;
    /** One chat notice for the tick handler: migration / recovery results. */
    private static transient String pendingNotice;
    /** Settings keys written by a newer build - passed through on save. */
    private static transient final Map<String, JsonElement> unknownSettings =
            new LinkedHashMap<String, JsonElement>();
    /** Default values captured before anything could mutate them. */
    private static transient Map<String, Object> defaults;
    private static transient Map<String, Field> fieldMap;

    // ------------------------------------------------------------------
    // import sections - every setting belongs to EXACTLY one section
    // ------------------------------------------------------------------

    /** General mod-wide settings (master switch, keybind, logging). */
    public static transient final String[] SECTION_GENERAL = {
            "modEnabled", "openGuiKey", "chatNotifications", "debug", "debugChat", "echoToChat"};
    /** The complete Aim Assist configuration (enabled state included). */
    public static transient final String[] SECTION_AIM_ASSIST = {
            "aimAssistEnabled", "aimStrength", "aimMaxDistance", "aimOnlyPlayers",
            "aimOnlyMobs", "aimRequireClick", "aimFov", "aimSmooth", "aimSmoothFactor",
            "aimVerticalStrength", "aimHorizontalStrength", "aimSilent", "aimHelperAim",
            "ignoredPlayers"};
    /** Macro definitions, triggers and actions. */
    public static transient final String[] SECTION_MACROS = {"macros"};
    /** Global macro-engine settings (separate from the definitions). */
    public static transient final String[] SECTION_MACRO_SETTINGS = {"macroEnabled"};
    /** Every other module's options: repair, bow, autotools, QoL + legacy keys. */
    public static transient final String[] SECTION_OPTIONS = {
            "repairEnabled", "repairMode", "repairCommand", "requireDoublePress",
            "repairSlot", "cooldownTicks", "repairWaitTicks", "wearBackOnTimeout",
            "autoRepairBelow", "autoRetryTicks", "dropEmptyBottles", "dropWholeStack",
            "manualProfile", "verifyDelayTicks", "stepDelayTicks", "settleTicks",
            "humanize", "inputMode", "guiAssist", "guardInput", "lockInputDuringFlow",
            "preferHealPotion", "successPattern", "failurePatterns", "repairTimeoutTicks",
            "repairProfile", "bowHelperEnabled", "bowMode", "bowHelperBestMs",
            "autotoolsEnabled", "autotoolsEmptyHand", "doubleTapChat", "doubleTapChests",
            "blockCinematic"};

    private static transient final Set<String> KNOWN_FIELDS = new LinkedHashSet<String>();

    // ------------------------------------------------------------------
    // General
    // ------------------------------------------------------------------

    @Switch(name = "Enable Cloudes", category = "General", description = "The master switch. When off, every module stops - the settings screen and the /cloude profile commands keep working.")
    public static boolean modEnabled = true;

    @KeyBind(name = "Open the settings screen", category = "General", size = 2, description = "Opens Cloudes' settings. F9 by default - hold the new key you want and press Done inside the field.")
    public static OneKeyBind openGuiKey = new OneKeyBind(0x43 /* LWJGL KEY_F9 */);

    @Switch(name = "Chat notifications", category = "General", subcategory = "Chat & logging", description = "Minimal colored one-liners in chat: repair success/failure and helper problems. Everything else goes to the mod's own log file.")
    public static boolean chatNotifications = true;

    @Switch(name = "Verbose console logging", category = "General", subcategory = "Chat & logging", description = "Mirror the full flow narrative into the mod's log output. Off by default - the main log stays clean, the dedicated log file (logs/cloudes-latest.log) is always complete.")
    public static boolean debug = false;

    @Switch(name = "Log every chat line", category = "General", subcategory = "Chat & logging", description = "Log EVERY chat/system message the server sends, whether a repair is running or not. Only meaningful with verbose logging on.")
    public static boolean debugChat = false;

    @Switch(name = "Narrate flows in chat", category = "General", subcategory = "Chat & logging", description = "Mirror the FULL flow narrative into the in-game chat. Off by default: the chat stays clean and the narrative goes to the log file.")
    public static boolean echoToChat = false;

    // ------------------------------------------------------------------
    // Armor Repair
    // ------------------------------------------------------------------

    @Switch(name = "Armor Repair", category = "Armor Repair", description = "The repair keybind (default Y) and /cloude repair stage the most damaged piece, repair it and wear it back. 100% pieces are never touched.")
    public static boolean repairEnabled = true;

    @Dropdown(name = "Repair mode", category = "Armor Repair", options = {"manual", "semi", "full"}, size = 2, description = "manual: the key stages and holds the piece, YOU repair it (macro key or chat) and it goes back on automatically.\nsemi: the mod sends the repair command twice itself, then wears the piece back.\nfull: like semi, and the flow also starts itself when armor falls under the threshold.")
    public static int repairMode = 0;

    @Text(name = "Repair command", category = "Armor Repair", size = 2, description = "The command a macro-key press sends while the piece is held. In manual mode the flow itself never sends anything.")
    public static String repairCommand = "/repair hand";

    @Switch(name = "Double-press safety", category = "Armor Repair", description = "The repair key must be pressed TWICE within half a second - a single accidental press does nothing.")
    public static boolean requireDoublePress = true;

    @Slider(name = "Staging slot", category = "Armor Repair", min = 1f, max = 9f, step = 1, description = "The hotbar slot the flow swaps the piece into (1-9 as shown in game). When it holds an item, the last free slot stages instead.")
    public static int repairSlot = 3;

    @Slider(name = "Flow cooldown", category = "Armor Repair", subcategory = "Timing & drops", min = 0f, max = 1200f, step = 5, description = "After every repair flow, wait this many ticks (20 = 1 s) before the next press can start one - the anti-spam protection.")
    public static int cooldownTicks = 20;

    @Slider(name = "Wear-back watch", category = "Armor Repair", subcategory = "Timing & drops", min = 60f, max = 1200f, step = 10, description = "How long the flow waits for your repair (ticks) before the piece is re-equipped per the option below.")
    public static int repairWaitTicks = 200;

    @Switch(name = "Re-equip on timeout", category = "Armor Repair", subcategory = "Timing & drops", description = "When the watch times out without a repair, the piece goes back on unrepaired with a clear warning - you never fight without armor because a repair did not happen.")
    public static boolean wearBackOnTimeout = true;

    @Slider(name = "Auto-repair below", category = "Armor Repair", subcategory = "Timing & drops", min = 0f, max = 99f, step = 1, description = "FULL mode only: start the flow automatically when the most damaged piece has less remaining durability than this percent. 0 = off.")
    public static int autoRepairBelow = 30;

    @Slider(name = "Auto-retry wait", category = "Armor Repair", subcategory = "Timing & drops", min = 0f, max = 12000f, step = 10, description = "After an automatic flow that ended WITHOUT a confirmed repair, wait this many ticks before the next automatic one.")
    public static int autoRetryTicks = 600;

    @Switch(name = "Drop empty bottles", category = "Armor Repair", subcategory = "Timing & drops", description = "When you are calm, the mod drops the empty glass bottles drunk potions leave in the hotbar. Potions are never touched.")
    public static boolean dropEmptyBottles = true;

    @Switch(name = "Drop the whole stack", category = "Armor Repair", subcategory = "Timing & drops", description = "Drop the WHOLE empty-bottle stack in one op instead of one item.")
    public static boolean dropWholeStack = true;

    @Switch(name = "Replay my learned press", category = "Armor Repair", subcategory = "Timing & drops", description = "MANUAL mode: the flow replays the repair press it learned from you (the median of your last presses). The profile keeps learning even when this is off.")
    public static boolean manualProfile = true;

    @Slider(name = "Verify delay", category = "Armor Repair", subcategory = "Advanced timing", min = 1f, max = 100f, description = "Ticks to wait after a click before trusting the server-synced inventory view.")
    public static int verifyDelayTicks = 4;

    @Slider(name = "Step delay", category = "Armor Repair", subcategory = "Advanced timing", min = 0f, max = 100f, description = "Small pause between flow steps - looks human, leaves room for syncs.")
    public static int stepDelayTicks = 1;

    @Slider(name = "Settle delay", category = "Armor Repair", subcategory = "Advanced timing", min = 0f, max = 100f, description = "Pause between the swap and the held-item selection inside the flow.")
    public static int settleTicks = 1;

    @Switch(name = "Humanize waits", category = "Armor Repair", subcategory = "Advanced timing", description = "Add 0-2 ticks of random jitter to every wait.")
    public static boolean humanize = true;

    @Dropdown(name = "Input mode", category = "Armor Repair", subcategory = "Input safety", options = {"exe (helper)", "packet (legacy)"}, description = "exe: the external helper exe performs every game-visible input with real OS-level keys and clicks. packet: legacy mod-side packets. If the exe cannot start, the flow falls back to packets and warns once.")
    public static int inputMode = 0;

    @Switch(name = "Inventory assist (packet mode)", category = "Armor Repair", subcategory = "Input safety", description = "Packet mode only: open the real inventory screen around the swap clicks - servers drop window clicks without an open screen.")
    public static boolean guiAssist = true;

    @Switch(name = "Guard flow screens", category = "Armor Repair", subcategory = "Input safety", description = "While a repair flow has its inventory screen open, your clicks and keys on that screen are blocked - nothing can be dropped or swapped mid-flow.")
    public static boolean guardInput = true;

    @Switch(name = "Lock input during the grab", category = "Armor Repair", subcategory = "Input safety", description = "While the flow is grabbing armor, your keyboard and mouse are locked. Self-releases after 15 s, Esc always bails out.")
    public static boolean lockInputDuringFlow = true;

    // legacy keys, kept for compatibility (migrated, persisted, not shown)
    public static boolean preferHealPotion = true;
    public static String successPattern =
            "(?i)(your item in hand has been repaired|has been repaired|repaired your)";
    public static String[] failurePatterns = {
            "do not have permission", "don't have permission",
            "no permission", "not permitted", "command.notpermitted",
            "permission denied", "insufficient permission",
            "unknown command", "invalid command", "unknown or incomplete command",
            "must be holding", "must hold", "nothing to repair",
            "cannot repair", "can't repair", "cannot afford", "not enough"};
    public static int repairTimeoutTicks = 160;
    /** The learned manual-repair press (migrated from armorrepair-profile.cfg). */
    public static ManualProfile repairProfile = new ManualProfile();

    // ------------------------------------------------------------------
    // Aim Assist
    // ------------------------------------------------------------------

    @Switch(name = "Aim Assist", category = "Aim Assist", description = "Helps the crosshair onto the players and mobs you are already fighting. Toggle in game with G.")
    public static boolean aimAssistEnabled = false;

    @Slider(name = "Strength", category = "Aim Assist", min = 0f, max = 1f, description = "How much of the aim correction is applied per tick (0.0-1.0).")
    public static float aimStrength = 0.5f;

    @Slider(name = "Max distance", category = "Aim Assist", min = 1f, max = 64f, description = "Targets further away than this (blocks) are ignored.")
    public static float aimMaxDistance = 4.0f;

    @Switch(name = "Target players", category = "Aim Assist", description = "Target players. Villagers, animals and server NPCs are never targeted.")
    public static boolean aimOnlyPlayers = true;

    @Switch(name = "Target hostile mobs", category = "Aim Assist", description = "Target hostile mobs.")
    public static boolean aimOnlyMobs = false;

    @Switch(name = "Only while attacking", category = "Aim Assist", description = "Only aim while the attack key is held.")
    public static boolean aimRequireClick = false;

    @Slider(name = "Targeting cone", category = "Aim Assist", min = 10f, max = 360f, description = "The targeting cone in degrees.")
    public static float aimFov = 90.0f;

    @Switch(name = "Smooth aim", category = "Aim Assist", subcategory = "Smoothness", description = "Scale the aim correction down for a smooth turn.")
    public static boolean aimSmooth = true;

    @Slider(name = "Smooth factor", category = "Aim Assist", subcategory = "Smoothness", min = 0.05f, max = 1f, description = "The smooth-aim scale (lower = smoother).")
    public static float aimSmoothFactor = 0.3f;

    @Slider(name = "Vertical strength", category = "Aim Assist", subcategory = "Smoothness", min = 0f, max = 2f, description = "Vertical aim correction multiplier.")
    public static float aimVerticalStrength = 0.8f;

    @Slider(name = "Horizontal strength", category = "Aim Assist", subcategory = "Smoothness", min = 0f, max = 2f, description = "Horizontal aim correction multiplier.")
    public static float aimHorizontalStrength = 1.0f;

    @Switch(name = "Silent camera", category = "Aim Assist", subcategory = "Smoothness", description = "Move the camera relatively instead of setting the rotation.")
    public static boolean aimSilent = false;

    @Switch(name = "Aim through the helper", category = "Aim Assist", subcategory = "Smoothness", description = "Aim as real mouse input through the helper exe (external). Falls back to the direct rotation when the exe is unavailable.")
    public static boolean aimHelperAim = true;

    /** Players the assist never targets (/cloude aim add|remove <name>). */
    public static List<String> ignoredPlayers = new ArrayList<String>();

    // ------------------------------------------------------------------
    // Bow Helper
    // ------------------------------------------------------------------

    @Switch(name = "Bow Helper", category = "Bow Helper", description = "Records your manual bow draws and repeats them while the activation key (default Left Ctrl) is held together with a drawn bow. The camera and the aim are never touched.")
    public static boolean bowHelperEnabled = true;

    @Dropdown(name = "Draw mode", category = "Bow Helper", options = {"fresh", "best"}, description = "fresh: repeat the most recent valid manual draw of this session.\nbest: repeat the stored duration.")
    public static int bowMode = 0;

    /** Best's stored draw duration in ms (-1 = none), persisted on recordings. */
    public static int bowHelperBestMs = -1;

    // ------------------------------------------------------------------
    // AutoTools
    // ------------------------------------------------------------------

    @Switch(name = "AutoTools", category = "AutoTools", description = "Pick the right tool for what you are doing - sword for players, pickaxe for mining, shears for wool, axe for wood, shovel for dirt. Hotbar ONLY: the helper exe presses the digit key.")
    public static boolean autotoolsEnabled = false;

    @Switch(name = "Empty hand for toolless blocks", category = "AutoTools", description = "The durability option, scoped to grass/flowers/leaves with no shears in the hotbar: an empty hotbar slot may take over so the held tool keeps its durability. OFF (default): the held tool stays.")
    public static boolean autotoolsEmptyHand = false;

    // ------------------------------------------------------------------
    // Input QoL
    // ------------------------------------------------------------------

    @Switch(name = "Double-tap chat", category = "Input QoL", description = "The chat (T key) opens on the SECOND press inside a short window - a single accidental press opens nothing.")
    public static boolean doubleTapChat = true;

    @Switch(name = "Double-click chests", category = "Input QoL", description = "Chests and ender chests open on the SECOND right-click - an accidental right-click mid-fight never exposes the chest.")
    public static boolean doubleTapChests = true;

    @Switch(name = "Block cinematic camera", category = "Input QoL", description = "The cinematic (smooth) camera is forced back off the moment anything turns it on - the F8-style toggle and other mods included.")
    public static boolean blockCinematic = true;

    // ------------------------------------------------------------------
    // Macros
    // ------------------------------------------------------------------

    @Switch(name = "Text macros", category = "Macros", description = "The macro system: a chord of 1-5 keys sends a chat message (or prefills it). Manage macros with /cloude macro or this editor.")
    public static boolean macroEnabled = true;

    @Button(name = "Macro editor", text = "Open", category = "Macros", size = 2, description = "Create, edit and delete your text macros.")
    public void openMacroEditor() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        if (mc != null) {
            mc.displayGuiScreen(new GuiMacroList(mc.currentScreen));
        }
    }

    /** The macro definitions (the "macros" import section). */
    public static List<TextMacro> macros = new ArrayList<TextMacro>();

    // ------------------------------------------------------------------
    // Profiles (the management commands are /cloude profile ...)
    // ------------------------------------------------------------------

    @Button(name = "Save the settings now", text = "Save", category = "Profiles", description = "Writes the current settings to the active profile. The UI also saves automatically when the screen closes.")
    public void saveNowButton() {
        persist();
        say("Settings saved to the " + manager.getActive() + " profile.");
    }

    @Button(name = "Reload the active profile", text = "Reload", category = "Profiles", description = "Re-reads the active profile from disk and applies its complete configuration.")
    public void reloadActiveButton() {
        load();
        say("Reloaded the " + manager.getActive() + " profile.");
    }

    @Button(name = "Show profiles in chat", text = "List", category = "Profiles", description = "Lists every profile and marks the active one.")
    public void listProfilesButton() {
        StringBuilder sb = new StringBuilder();
        for (String p : manager.listProfiles()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(p.equals(manager.getActive())
                    ? "§a" + p + " §7(active)" : p);
        }
        say("Profiles: " + sb + " - manage them with /cloude profile.");
    }

    @Info(text = "Create, clone, rename, export, import and switch profiles with the /cloude profile commands - they are documented in the Wiki.", type = InfoType.INFO, category = "Profiles", size = 2)
    public static transient String profileHintText = "";

    // ------------------------------------------------------------------
    // About
    // ------------------------------------------------------------------

    @Info(text = "Cloudes - armor repair, aim assist, bow helper, text macros, AutoTools and input QoL for Minecraft 1.8.9.", type = InfoType.INFO, category = "About", size = 2)
    public static transient String aboutInfoText = "";

    @Button(name = "Powered by OneConfig", text = "Open website", category = "About", description = "The configuration engine and this settings screen come from OneConfig by Polyfrost.")
    public void oneConfigCreditButton() {
        net.minecraft.util.ChatComponentText line = new net.minecraft.util.ChatComponentText(
                net.minecraft.util.EnumChatFormatting.GRAY + "Powered by "
                        + net.minecraft.util.EnumChatFormatting.WHITE
                        + "OneConfig" + net.minecraft.util.EnumChatFormatting.GRAY
                        + " - get it from the original creators at polyfrost.org");
        line.getChatStyle().setChatClickEvent(new net.minecraft.event.ClickEvent(
                net.minecraft.event.ClickEvent.Action.OPEN_URL, "https://polyfrost.org/oneconfig"));
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        if (mc != null && mc.thePlayer != null) {
            mc.thePlayer.addChatMessage(line);
        }
    }

    // ==================================================================
    // lifecycle
    // ==================================================================

    public CloudesConfig() {
        super(new Mod("Cloudes", ModType.UTIL_QOL), "Cloudes.json", true, false);
        initialize();
    }

    /**
     * The OneConfig base class fields (enabled/canToggle) are not part of
     * Cloudes' settings - the master switch is the {@link #modEnabled}
     * option. They are skipped explicitly because the strategy OneConfig
     * registers for this turned out to be version-dependent in practice.
     */
    @Override
    protected com.google.gson.GsonBuilder addGsonOptions(com.google.gson.GsonBuilder builder) {
        com.google.gson.ExclusionStrategy skipBaseFields =
                new com.google.gson.ExclusionStrategy() {
                    public boolean shouldSkipField(com.google.gson.FieldAttributes f) {
                        return f.getDeclaredClass() == Config.class;
                    }

                    public boolean shouldSkipClass(Class<?> clazz) {
                        return false;
                    }
                };
        return super.addGsonOptions(builder)
                .addSerializationExclusionStrategy(skipBaseFields)
                .addDeserializationExclusionStrategy(skipBaseFields);
    }

    /**
     * The config is deliberately NOT added to OneConfig's global mod list
     * here: Cloudes must not appear as a card inside OneConfig's mod browser,
     * and OneConfig's global profile switching (which re-initializes every
     * registered mod) must never touch Cloudes' configuration. The UI itself
     * is still opened through OneConfigGui - rooted at Cloudes' own page.
     */
    @Override
    public void initialize() {
        this.mod.config = this;
        ProfileManager pm = manager;
        if (!pm.hasAnyProfile()) {
            // first launch: migrate the legacy configuration, then write the
            // first profile - the defaults are already in the fields
            LegacyMigrator.LegacyValues legacy = LegacyMigrator.read(gameConfigDir);
            if (legacy != null && legacy.any()) {
                migrateFrom(legacy);
                pendingNotice = "Your existing settings, macros and repair profile "
                        + "were migrated into the new profile system. The old "
                        + "armorrepair.cfg files are kept as a backup.";
                DebugLog.log("config", "migrated the legacy configuration into the "
                        + "profile system (" + pm.getActive() + ")");
            }
            pm.markMigrated();
            if (pm.getActive() == null) {
                pm.setActive(ProfileManager.DEFAULT_PROFILE);
            }
            // instance context: `instance` is not assigned until the
            // constructor returns, so the first save goes through `this`
            save();
        } else {
            String active = pm.getActive();
            if (active == null || !pm.exists(active)) {
                active = pm.firstExistingProfile();
                pm.setActive(active);
            }
            load();
        }
        super.generateOptionList(this, this.mod.defaultPage, this.mod, false);
        registerKeyBind(openGuiKey, new Runnable() {
            public void run() {
                openFromKeybind();
            }
        });
        DebugLog.log("config", "Cloudes config initialized - active profile: "
                + manager.getActive() + ", profiles: " + manager.listProfiles().size());
    }

    // ==================================================================
    // persistence - redirected to Cloudes' own profile storage
    // ==================================================================

    @Override
    public void save() {
        if (manager == null) {
            return;
        }
        String name = manager.getActive();
        if (name == null) {
            return;
        }
        JsonObject settings = gson.toJsonTree(this).getAsJsonObject();
        // the OneConfig base fields are not Cloudes settings - they are
        // stripped here because gson 2.2.4 (the version the game ships)
        // ignores custom exclusion strategies
        settings.remove("enabled");
        settings.remove("canToggle");
        for (Map.Entry<String, JsonElement> e : unknownSettings.entrySet()) {
            if (!settings.has(e.getKey())) {
                settings.add(e.getKey(), e.getValue());
            }
        }
        JsonObject doc = ProfileIo.buildDocument(name, settings);
        if (!ProfileIo.writeDocument(manager.fileFor(name), doc)) {
            DebugLog.log("config", "could not write the active profile "
                    + name + " - the next change retries the save");
        }
        notifyRuntime();
    }

    @Override
    public void load() {
        if (manager == null) {
            return;
        }
        String name = manager.getActive();
        File f = manager.fileFor(name);
        if (!f.isFile()) {
            DebugLog.log("config", "the active profile file " + f.getName()
                    + " is missing - keeping the current settings");
            return;
        }
        try {
            ProfileIo.ProfileFormatException lastError = null;
            try {
                JsonObject doc = ProfileIo.readDocument(f);
                JsonObject settings = ProfileIo.settingsOf(doc);
                // see save(): these two are not Cloudes settings
                settings.remove("enabled");
                settings.remove("canToggle");
                applySettings(settings, null);
                captureUnknown(settings);
                postLoad();
                return;
            } catch (ProfileIo.ProfileFormatException e) {
                lastError = e;
            }
            // malformed, corrupted or incompatible: quarantine (never
            // destroy) and rebuild so the mod keeps a valid active profile.
            // The legacy migration is deliberately NOT re-run here (it is a
            // one-time path): rebuilding resurrects the defaults instead.
            ProfileIo.quarantine(f);
            DebugLog.log("config", "the profile " + name + " could not be loaded ("
                    + (lastError == null ? "unreadable" : lastError.getMessage())
                    + ") - quarantined, rebuilding");
            resetToDefaults();
            if (!manager.hasMigrated()) {
                LegacyMigrator.LegacyValues legacy = LegacyMigrator.read(gameConfigDir);
                if (legacy != null && legacy.any()) {
                    migrateFrom(legacy);
                    manager.markMigrated();
                }
            }
            save();
            pendingNotice = "The " + name + " profile was damaged and could not be "
                    + "loaded - it was kept as a .corrupted file and the settings were "
                    + "rebuilt. Details are in logs/cloudes-latest.log.";
        } catch (IOException e) {
            // unreadable right now (locked, disk hiccup): never apply
            // anything half-way and never quarantine a possibly fine file
            DebugLog.log("config", "could not read the profile " + name + ": " + e);
        }
    }

    /**
     * Validate-then-apply: every present value is parsed to its field type
     * FIRST; if any of them is wrong-typed nothing is set. Values for keys
     * this build does not know are ignored here (they ride along in
     * {@link #unknownSettings}). {@code section} null = all settings.
     */
    public void applySettings(JsonObject settings, String section) {
        Collection<String> fields = section == null ? KNOWN_FIELDS
                : Arrays.asList(sectionFields(section));
        List<Field> toSet = new ArrayList<Field>();
        List<Object> values = new ArrayList<Object>();
        for (String name : fields) {
            JsonElement el = settings.get(name);
            if (el == null || el.isJsonNull()) {
                continue;
            }
            Field f = fieldMap.get(name);
            if (f == null) {
                continue;
            }
            Object value;
            try {
                value = gson.fromJson(el, f.getGenericType());
            } catch (JsonSyntaxException e) {
                throw new IllegalArgumentException("setting '" + name
                        + "' has the wrong type (" + e.getMessage() + ")");
            }
            toSet.add(f);
            values.add(value);
        }
        for (int i = 0; i < toSet.size(); i++) {
            Field f = toSet.get(i);
            try {
                f.setAccessible(true);
                f.set(null, values.get(i));
            } catch (IllegalAccessException e) {
                DebugLog.log("config", "could not apply setting " + f.getName());
            }
        }
    }

    private void captureUnknown(JsonObject settings) {
        unknownSettings.clear();
        unknownSettings.putAll(ProfileIo.extractUnknown(settings, KNOWN_FIELDS));
        if (!unknownSettings.isEmpty()) {
            DebugLog.log("config", unknownSettings.size()
                    + " settings from a newer Cloudes version ride along untouched");
        }
    }

    /** Clamp, sanitize and re-wire everything after new values were applied. */
    private void postLoad() {
        normalize();
        // INTERNAL API, and why it is unavoidable: a profile switch can
        // change the F9 keybind; registerKeyBind only ADDS bindings, and
        // reInitKeyBinds is the one hook that refreshes the registered set.
        KeyBindHandler.INSTANCE.reInitKeyBinds();
        notifyRuntime();
    }

    /** Clamp and sanitize every field (imports bypass the UI's own clamps). */
    private void normalize() {
        repairMode = clamp(repairMode, 0, 2);
        inputMode = clamp(inputMode, 0, 1);
        bowMode = clamp(bowMode, 0, 1);
        repairSlot = clamp(repairSlot, 1, 9);
        cooldownTicks = clamp(cooldownTicks, 0, 1200);
        repairWaitTicks = clamp(repairWaitTicks, 60, 1200);
        autoRepairBelow = clamp(autoRepairBelow, 0, 99);
        autoRetryTicks = clamp(autoRetryTicks, 0, 12000);
        verifyDelayTicks = clamp(verifyDelayTicks, 1, 100);
        stepDelayTicks = clamp(stepDelayTicks, 0, 100);
        settleTicks = clamp(settleTicks, 0, 100);
        repairTimeoutTicks = clamp(repairTimeoutTicks, 20, 1200);
        bowHelperBestMs = clamp(bowHelperBestMs, -1, 15000);
        aimStrength = clamp(aimStrength, 0f, 1f);
        aimMaxDistance = clamp(aimMaxDistance, 1f, 64f);
        aimSmoothFactor = clamp(aimSmoothFactor, 0.05f, 1f);
        aimFov = clamp(aimFov, 10f, 360f);
        aimVerticalStrength = clamp(aimVerticalStrength, 0f, 2f);
        aimHorizontalStrength = clamp(aimHorizontalStrength, 0f, 2f);
        if (repairCommand == null || repairCommand.trim().isEmpty()) {
            repairCommand = "/repair hand";
        }
        if (successPattern == null) {
            successPattern = "";
        }
        if (failurePatterns == null) {
            failurePatterns = new String[0];
        }
        if (ignoredPlayers == null) {
            ignoredPlayers = new ArrayList<String>();
        } else {
            List<String> clean = new ArrayList<String>();
            for (String n : ignoredPlayers) {
                if (n != null && !n.trim().isEmpty() && !clean.contains(n.trim())) {
                    clean.add(n.trim());
                }
            }
            ignoredPlayers = clean;
        }
        if (macros == null) {
            macros = new ArrayList<TextMacro>();
        } else {
            MacroStore.sanitize(macros);
        }
        if (repairProfile == null) {
            repairProfile = new ManualProfile();
        } else {
            repairProfile.normalize();
        }
        if (openGuiKey == null) {
            openGuiKey = new OneKeyBind(0x43 /* LWJGL KEY_F9 */);
        } else if (openGuiKey.getSize() == 1
                && openGuiKey.getKeyBinds().contains(0x42)) {
            // builds before 5.3.0-70 bound the "F9" keybind to 0x42 - that is
            // LWJGL's KEY_F8 (the comment said KEY_F9, the code said F8), so
            // pressing F9 did nothing. Profiles saved by those builds carry
            // the wrong code; lift the accidental F8 binding to the real F9.
            // A deliberate F8 binding was impossible: the UI described the
            // key as F9 all along.
            openGuiKey.clearKeys();
            openGuiKey.addKey(0x43);
        }
    }

    // ==================================================================
    // OneConfig's UI - always Cloudes' own page
    // ==================================================================

    @Override
    public void openGui() {
        // OneConfig's own "opening behavior" preference can redirect the
        // first page to its mod browser or preferences page - Cloudes' F9
        // must always land on Cloudes' own settings, so the redirect is
        // suspended for this one open and restored right after. INTERNAL
        // API, and why it is unavoidable: openingBehavior is a plain static
        // the OneConfigGui reads in its constructor - there is no public
        // setter, and reimplementing the GUI's page logic would couple
        // Cloudes to far more internals than this one field.
        try {
            int saved = Preferences.openingBehavior;
            Preferences.openingBehavior = 2;
            GuiUtils.displayScreen(new OneConfigGui(new ModConfigPage(this.mod.defaultPage)));
            new TickDelay(new Runnable() {
                public void run() {
                    Preferences.openingBehavior = saved;
                }
            }, 2);
        } catch (Throwable t) {
            // the screen dying silently is what a broken OneConfig
            // bootstrap looked like from the player's side (5.3.0-68/69:
            // F9 and /cloude open did nothing, nothing was reported)
            DebugLog.log("ui", "the settings screen failed to open: " + t);
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
            if (mc != null && mc.thePlayer != null) {
                mc.thePlayer.addChatMessage(new net.minecraft.util.ChatComponentText(
                        net.minecraft.util.EnumChatFormatting.RED + "[Cloudes] "
                                + net.minecraft.util.EnumChatFormatting.RESET
                                + "the settings screen failed to open - the reason is in "
                                + "logs/cloudes-latest.log"));
            }
        }
    }

    /** The F9 keybind path: never steal the screen from another screen. */
    public void openFromKeybind() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        if (mc != null && mc.currentScreen == null) {
            openGui();
        }
    }

    // ==================================================================
    // migration from the legacy configuration
    // ==================================================================

    private void migrateFrom(LegacyMigrator.LegacyValues v) {
        Boolean b;
        Integer i;
        Float fl;
        String s;
        if ((b = v.getBool("general", "enabled")) != null) repairEnabled = b;
        if ((i = v.getInt("general", "cooldownTicks")) != null) cooldownTicks = i;
        if ((b = v.getBool("general", "guiAssist")) != null) guiAssist = b;
        if ((s = v.getString("general", "inputMode")) != null) {
            inputMode = "packet".equalsIgnoreCase(s) ? 1 : 0;
        }
        if ((b = v.getBool("general", "requireDoublePress")) != null) requireDoublePress = b;
        if ((i = v.getInt("general", "repairSlot")) != null) repairSlot = i;
        if ((s = v.getString("general", "mode")) != null) {
            repairMode = "semi".equalsIgnoreCase(s) ? 1
                    : "full".equalsIgnoreCase(s) ? 2 : 0;
        }
        if ((i = v.getInt("timing", "repairWaitTicks")) != null) repairWaitTicks = i;
        if ((b = v.getBool("general", "wearBackOnTimeout")) != null) wearBackOnTimeout = b;
        if ((i = v.getInt("general", "autoRepairBelow")) != null) autoRepairBelow = i;
        if ((i = v.getInt("timing", "autoRetryTicks")) != null) autoRetryTicks = i;
        if ((b = v.getBool("general", "dropEmptyBottles")) != null) dropEmptyBottles = b;
        if ((b = v.getBool("general", "dropWholeStack")) != null) dropWholeStack = b;
        if ((b = v.getBool("general", "manualProfile")) != null) manualProfile = b;
        if ((b = v.getBool("general", "guardInput")) != null) guardInput = b;
        if ((b = v.getBool("general", "lockInputDuringFlow")) != null) lockInputDuringFlow = b;
        if ((b = v.getBool("aimhelper", "enabled")) != null) aimAssistEnabled = b;
        if ((fl = v.getFloat("aimhelper", "strength")) != null) aimStrength = fl;
        if ((fl = v.getFloat("aimhelper", "maxDistance")) != null) aimMaxDistance = fl;
        if ((b = v.getBool("aimhelper", "onlyMobs")) != null) aimOnlyMobs = b;
        if ((b = v.getBool("aimhelper", "onlyPlayers")) != null) aimOnlyPlayers = b;
        // the pre-4.6.2 targeting semantics: both toggles off used to mean
        // "target everything living" (the villager bug) - carry that old
        // combo over as players-only, exactly like 4.6.2's own migration
        Integer targetingVersion = v.getInt("aimhelper", "targetingVersion");
        if (targetingVersion != null && targetingVersion < 2
                && !aimOnlyPlayers && !aimOnlyMobs) {
            aimOnlyPlayers = true;
        }
        if ((b = v.getBool("aimhelper", "smoothAim")) != null) aimSmooth = b;
        if ((fl = v.getFloat("aimhelper", "smoothFactor")) != null) aimSmoothFactor = fl;
        if ((b = v.getBool("aimhelper", "requireClick")) != null) aimRequireClick = b;
        if ((fl = v.getFloat("aimhelper", "fov")) != null) aimFov = fl;
        if ((b = v.getBool("aimhelper", "silent")) != null) aimSilent = b;
        if ((fl = v.getFloat("aimhelper", "verticalStrength")) != null) aimVerticalStrength = fl;
        if ((fl = v.getFloat("aimhelper", "horizontalStrength")) != null) aimHorizontalStrength = fl;
        if ((b = v.getBool("aimhelper", "helperAim")) != null) aimHelperAim = b;
        List<String> ignored = v.getList("aimhelper", "ignoredPlayers");
        if (ignored != null) ignoredPlayers = new ArrayList<String>(ignored);
        if ((b = v.getBool("qol", "doubleTapChat")) != null) doubleTapChat = b;
        if ((b = v.getBool("qol", "doubleTapChests")) != null) doubleTapChests = b;
        if ((b = v.getBool("qol", "blockCinematic")) != null) blockCinematic = b;
        if ((b = v.getBool("bowhelper", "enabled")) != null) bowHelperEnabled = b;
        if ((s = v.getString("bowhelper", "mode")) != null) {
            bowMode = "best".equalsIgnoreCase(s) ? 1 : 0;
        }
        if ((i = v.getInt("bowhelper", "bestDrawMs")) != null) bowHelperBestMs = i;
        if ((b = v.getBool("autotools", "enabled")) != null) autotoolsEnabled = b;
        if ((b = v.getBool("autotools", "emptyHandForToollessBlocks")) != null) {
            autotoolsEmptyHand = b;
        }
        if ((b = v.getBool("debug", "debug")) != null) debug = b;
        if ((b = v.getBool("debug", "debugChat")) != null) debugChat = b;
        if ((b = v.getBool("debug", "echoToChat")) != null) echoToChat = b;
        if ((b = v.getBool("debug", "chatNotifications")) != null) chatNotifications = b;
        if ((s = v.getString("general", "command")) != null && !s.trim().isEmpty()) {
            repairCommand = s;
        }
        if ((s = v.getString("detection", "successPattern")) != null) successPattern = s;
        List<String> patterns = v.getList("detection", "failurePatterns");
        if (patterns != null) {
            failurePatterns = patterns.toArray(new String[patterns.size()]);
        }
        if ((i = v.getInt("timing", "repairTimeoutTicks")) != null) repairTimeoutTicks = i;
        if ((i = v.getInt("timing", "verifyDelayTicks")) != null) verifyDelayTicks = i;
        if ((i = v.getInt("timing", "stepDelayTicks")) != null) stepDelayTicks = i;
        if ((i = v.getInt("timing", "settleTicks")) != null) settleTicks = i;
        if ((b = v.getBool("timing", "humanize")) != null) humanize = b;
        net.zaminmc.armorrepair.ManualProfile learned = v.manualProfile();
        if (learned != null) repairProfile = learned;
        if (!v.macros().isEmpty()) {
            macros = new ArrayList<TextMacro>(v.macros());
        }
        normalize();
    }

    // ==================================================================
    // static API - everything the rest of the mod (and the commands) use
    // ==================================================================

    /**
     * Initializes the configuration stack: profile storage, migration on
     * first launch, then the config itself. Called once from preInit.
     */
    public static void init(File configDir) {
        gameConfigDir = configDir;
        manager = new ProfileManager(configDir);
        manager.restoreActive();
        captureDefaults();
        instance = new CloudesConfig();
    }

    /** The live config, or null before init / when OneConfig is missing. */
    public static CloudesConfig get() {
        return instance;
    }

    /** The profile manager (null before init). */
    public static ProfileManager profiles() {
        return manager;
    }

    /** The game's config directory (the helper exe unpacks under it). */
    public static File configDir() {
        return gameConfigDir;
    }

    /** The active profile name, or "(none)". */
    public static String activeProfile() {
        return instance == null || manager == null || manager.getActive() == null
                ? "(none)" : manager.getActive();
    }

    /** The one pending chat notice (migration/recovery), consumed once. */
    public static String consumeNotice() {
        String n = pendingNotice;
        pendingNotice = null;
        return n;
    }

    /** The master switch: true only when the config is live and enabled. */
    public static boolean modActive() {
        return instance != null && modEnabled;
    }

    /** Static save facade - persists through the live instance. */
    public static void requestSave() {
        persist();
    }

    /** The instance save, guarded for static callers. */
    private static void persist() {
        if (instance != null) {
            instance.save();
        }
    }

    /** Flushes pending changes on shutdown. */
    public static void shutdown() {
        if (instance != null) {
            try {
                if (repairProfile.isDirty()) {
                    instance.save();
                    repairProfile.clearDirty();
                }
            } catch (Throwable t) {
                DebugLog.log("config", "shutdown save failed: " + t);
            }
        }
    }

    // ---- value helpers -------------------------------------------------

    /** The repair mode name ("manual"/"semi"/"full"). */
    public static String repairModeName() {
        return repairMode == 1 ? "semi" : repairMode == 2 ? "full" : "manual";
    }

    /** The bow mode name ("fresh"/"best"). */
    public static String bowModeName() {
        return bowMode == 1 ? "best" : "fresh";
    }

    /** True when the external helper exe mode is selected. */
    public static boolean exeMode() {
        return inputMode == 0;
    }

    // ---- command-facing setters (persist immediately) -------------------

    /** Master switch (the /cloude on|off path). */
    public static void setModEnabled(boolean on) {
        modEnabled = on;
        persist();
    }

    /** /cloude mode manual|semi|full */
    public static boolean setRepairMode(String name) {
        String m = name == null ? null : name.toLowerCase();
        if (!"manual".equals(m) && !"semi".equals(m) && !"full".equals(m)) {
            return false;
        }
        repairMode = "semi".equals(m) ? 1 : "full".equals(m) ? 2 : 0;
        persist();
        return true;
    }

    /** /cloude debug on|off (flips the verbose pair). */
    public static void setDebug(boolean on) {
        debug = on;
        debugChat = on;
        persist();
    }

    /** /cloude safety on|off */
    public static void setSafety(boolean on) {
        requireDoublePress = on;
        persist();
    }

    /** /cloude aim on|off */
    public static void setAimAssistEnabled(boolean on) {
        aimAssistEnabled = on;
        persist();
    }

    /** /cloude profiling on|off */
    public static void setManualProfile(boolean on) {
        manualProfile = on;
        persist();
    }

    /** /cloude bow on|off */
    public static void setBowHelperEnabled(boolean on) {
        bowHelperEnabled = on;
        persist();
    }

    /** /cloude bow mode fresh|best */
    public static boolean setBowHelperMode(String name) {
        String m = name == null ? null : name.toLowerCase();
        if (!"fresh".equals(m) && !"best".equals(m)) {
            return false;
        }
        bowMode = "best".equals(m) ? 1 : 0;
        persist();
        return true;
    }

    /** Persists Best's stored draw duration (-1 clears it). */
    public static void setBowHelperBest(long durationMs) {
        bowHelperBestMs = (int) Math.max(-1, Math.min(15000, durationMs));
        persist();
    }

    /** /cloude qol chat|chests|cinematic on|off */
    public static boolean setQolGuard(String name, boolean on) {
        if ("chat".equals(name)) doubleTapChat = on;
        else if ("chests".equals(name)) doubleTapChests = on;
        else if ("cinematic".equals(name)) blockCinematic = on;
        else return false;
        persist();
        return true;
    }

    /** /cloude aim add <name> */
    public static boolean addIgnoredPlayer(String name) {
        if (name == null || name.trim().isEmpty()) return false;
        String n = name.trim();
        if (ignoredPlayers.contains(n)) return false;
        ignoredPlayers.add(n);
        persist();
        return true;
    }

    /** /cloude aim remove <name> */
    public static boolean removeIgnoredPlayer(String name) {
        if (name == null) return false;
        boolean removed = ignoredPlayers.remove(name.trim());
        if (removed) persist();
        return removed;
    }

    /** True when the player is on the aim ignore list. */
    public static boolean isIgnoredPlayer(String name) {
        if (name == null) return false;
        for (String n : ignoredPlayers) {
            if (n.equalsIgnoreCase(name.trim())) return true;
        }
        return false;
    }

    // ---- profile operations (the /cloude profile commands) --------------

    /** Creates a profile with the mod's default settings; never activates it. */
    public static String createProfile(String name) {
        JsonObject defaultsJson = defaultSettingsJson();
        return manager.create(name, defaultsJson);
    }

    public static String cloneProfile(String source, String newName) {
        return manager.clone(source, newName);
    }

    public static String renameProfile(String oldName, String newName) {
        return manager.rename(oldName, newName);
    }

    public static boolean deleteProfile(String name) {
        return manager.delete(name);
    }

    /**
     * Switches to another profile: the current settings are saved first (so
     * nothing is lost), then the destination's COMPLETE configuration is
     * loaded and applied. On a load failure the old profile stays active.
     */
    public static boolean switchProfile(String name) {
        String target = manager.canonicalName(name);
        if (target == null || target.equalsIgnoreCase(manager.getActive())) {
            return false;
        }
        persist();
        String previous = manager.getActive();
        manager.setActive(target);
        File f = manager.fileFor(target);
        try {
            ProfileIo.readDocument(f);
        } catch (Exception e) {
            // the destination profile is not loadable: stay where we were
            manager.setActive(previous);
            DebugLog.log("config", "cannot switch to " + target + ": "
                    + e.getMessage());
            return false;
        }
        instance.load();
        return true;
    }

    /** Exports a profile into the exports dir; returns the file or null. */
    public static File exportProfile(String name) {
        String target = name == null || name.trim().isEmpty()
                ? manager.getActive() : name;
        return manager.export(target);
    }

    /**
     * Imports a section (or everything, section null) of another profile
     * into the ACTIVE profile. The source is validated first; a failure
     * leaves the destination completely unchanged. The active profile does
     * not change.
     *
     * @return an error message, or null on success
     */
    public static String importFrom(File source, String section) {
        if (source == null || !source.isFile()) {
            return "the source profile does not exist";
        }
        try {
            JsonObject doc = ProfileIo.readDocument(source);
            JsonObject settings = ProfileIo.settingsOf(doc);
            if (section != null && sectionFields(section) == null) {
                return "unknown section '" + section + "'";
            }
            if (instance == null) {
                return "the configuration is not initialized";
            }
            instance.applySettings(settings, section);
            instance.postLoad();
            persist();
            return null;
        } catch (ProfileIo.ProfileFormatException e) {
            return "the source profile is not a valid Cloudes profile ("
                    + e.getMessage() + ")";
        } catch (IOException e) {
            return "the source profile could not be read";
        } catch (IllegalArgumentException e) {
            // applySettings threw BEFORE setting anything: nothing changed
            return e.getMessage();
        }
    }

    /** The supported import sections (plus "all" when no section is given). */
    public static String[] importSections() {
        return new String[]{"macros", "options", "aim-assist", "macro-settings",
                "general-settings"};
    }

    /** The field names of a section, or null when the section is unknown. */
    public static String[] sectionFields(String section) {
        if (section == null) return null;
        if ("general-settings".equals(section)) return SECTION_GENERAL;
        if ("aim-assist".equals(section)) return SECTION_AIM_ASSIST;
        if ("macros".equals(section)) return SECTION_MACROS;
        if ("macro-settings".equals(section)) return SECTION_MACRO_SETTINGS;
        if ("options".equals(section)) return SECTION_OPTIONS;
        return null;
    }

    // ------------------------------------------------------------------
    // runtime values for the flow engine + status readouts
    // ------------------------------------------------------------------

    /** The settings object for the repair flow engine. */
    public RepairBrain.Settings buildSettings() {
        int modeConst = repairMode == 1 ? RepairBrain.MODE_SEMI
                : repairMode == 2 ? RepairBrain.MODE_FULL
                : RepairBrain.MODE_MANUAL;
        return new RepairBrain.Settings(repairEnabled, repairCommand, successPattern,
                failurePatterns, repairTimeoutTicks, cooldownTicks, verifyDelayTicks,
                stepDelayTicks, settleTicks, humanize, guiAssist, exeMode(),
                preferHealPotion, Math.max(1, Math.min(9, repairSlot)) - 1, true,
                repairWaitTicks, wearBackOnTimeout, autoRepairBelow, autoRetryTicks,
                dropEmptyBottles, dropWholeStack, modeConst,
                net.zaminmc.armorrepair.RepairMacro.MACRO.getKeyCode(), manualProfile);
    }

    /** The one-line status summary for /cloude status. */
    public static String summary() {
        return "profile=" + activeProfile() + " enabled=" + modEnabled
                + " repair=" + (repairEnabled ? repairModeName() : "off")
                + " aim=" + aimAssistEnabled + " bow=" + bowHelperEnabled
                + " autotools=" + autotoolsEnabled + " macros=" + macroEnabled
                + " qol[chat=" + doubleTapChat + " chests=" + doubleTapChests
                + " cinematic=" + blockCinematic + "]"
                + " debug=" + debug;
    }

    // ==================================================================
    // internals
    // ==================================================================

    /** Rebuilds the field map, section union and defaults snapshot. */
    private static void captureDefaults() {
        fieldMap = new LinkedHashMap<String, Field>();
        KNOWN_FIELDS.clear();
        List<Field> all = new ArrayList<Field>();
        Class<?> c = CloudesConfig.class;
        while (c != null && c != Object.class) {
            all.addAll(Arrays.asList(c.getDeclaredFields()));
            c = c.getSuperclass();
        }
        Map<String, Object> snapshot = new LinkedHashMap<String, Object>();
        for (Field f : all) {
            int mods = f.getModifiers();
            if (Modifier.isTransient(mods) || f.isSynthetic()
                    || !Modifier.isStatic(mods)) {
                continue;
            }
            // the OneConfig base class fields (enabled/canToggle) are not
            // part of Cloudes' settings
            if (f.getDeclaringClass() != CloudesConfig.class) {
                continue;
            }
            f.setAccessible(true);
            fieldMap.put(f.getName(), f);
            KNOWN_FIELDS.add(f.getName());
            try {
                snapshot.put(f.getName(), copyOf(f.get(null)));
            } catch (IllegalAccessException e) {
                // static field on our own class - cannot happen
            }
        }
        defaults = snapshot;
    }

    /** Deep copy for the defaults snapshot (lists/arrays are mutable). */
    private static Object copyOf(Object v) {
        if (v instanceof ArrayList) {
            return new ArrayList<Object>((ArrayList<?>) v);
        }
        if (v instanceof String[]) {
            return ((String[]) v).clone();
        }
        return v;
    }

    /** Restores every field to its captured default (corruption recovery). */
    private static void resetToDefaults() {
        for (Map.Entry<String, Object> e : defaults.entrySet()) {
            Field f = fieldMap.get(e.getKey());
            try {
                f.set(null, copyOf(e.getValue()));
            } catch (IllegalAccessException ignored) {
            }
        }
        unknownSettings.clear();
    }

    /** A fresh settings object holding only the mod's defaults. */
    private static JsonObject defaultSettingsJson() {
        JsonObject o = new JsonObject();
        for (String name : KNOWN_FIELDS) {
            Object v = defaults.get(name);
            JsonElement el = instance.gson.toJsonTree(v);
            if (el != null && !el.isJsonNull()) {
                o.add(name, el);
            }
        }
        return o;
    }

    /** Tells the live modules that new values are in effect. */
    private static void notifyRuntime() {
        ArmorRepairHandler h = ArmorRepair.activeHandler();
        if (h != null) {
            h.reloadConfig();
        }
        MacroManager.onProfileApplied();
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    /** One gray chat line for UI-side profile feedback. */
    private static void say(String message) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        if (mc != null && mc.thePlayer != null) {
            mc.thePlayer.addChatMessage(new net.minecraft.util.ChatComponentText(
                    net.minecraft.util.EnumChatFormatting.AQUA + "[Cloudes] "
                            + net.minecraft.util.EnumChatFormatting.WHITE + message));
        }
    }
}
