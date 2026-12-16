package net.zaminmc.armorrepair.aim;

import java.util.ArrayList;
import java.util.List;

import net.minecraftforge.common.config.Configuration;

/**
 * The AimHelper settings - the original standalone aim-assist config object,
 * unchanged field by field, now persisted to config/armorrepair.cfg
 * (category "aimhelper") and extended with the player ignore list
 * (v4.4.0): /aimhelper add|remove <player-name>. v4.6.2: the toggles are
 * plain include switches (players on targets players, mobs on targets
 * hostile mobs, both off targets nothing) and players-only is the default -
 * villagers, animals and server NPCs are never targeted in any
 * combination. v4.6.3: a config saved by 4.6.1 or older is migrated once on
 * load - the both-off combo (which used to target everything living) maps
 * to players-only, every other toggle combination keeps its saved meaning,
 * and a targetingVersion stamp in the file keeps the migration from ever
 * running twice.
 */
public class AimAssistConfig {
   public float strength = 0.5F;
   public float maxDistance = 4.0F;
   public boolean onlyMobs = false;
   public boolean onlyPlayers = true;
   public boolean smoothAim = true;
   public float smoothFactor = 0.3F;
   public boolean requireClick = false;
   public float fov = 90.0F;
   public boolean silent = false;
   public float verticalStrength = 0.8F;
   public float horizontalStrength = 1.0F;

   /**
    * 5.0.0: route the aim adjustments through the helper exe as REAL mouse
    * input (the AimAssist Module's MLOOK) instead of writing the rotation
    * directly. Same targeting, same per-tick math - the vanilla client
    * converts the counts itself, so the camera moves exactly like a
    * physical mouse move. Falls back to the direct rotation when the exe
    * is unavailable (not Windows, refused, dead) or the cinematic camera
    * is on (its smoothing filter would eat the counts). Config-only
    * switch - the GUI is unchanged.
    */
   public boolean helperAim = true;

   /** v4.4.0: player names the assist never targets (case-insensitive). */
   public final List<String> ignoredPlayers = new ArrayList<String>();

   /**
    * v4.6.3: set when a pre-4.6.2 config was migrated to the new toggle
    * semantics (both-off used to target everything living - the villager
    * bug - and maps to players-only now); consumed for one chat line.
    */
   private static boolean targetingNoticePending = false;

   /** True once when the migration changed the toggles; false afterwards. */
   public static boolean consumeTargetingNotice() {
      if (!targetingNoticePending) return false;
      targetingNoticePending = false;
      return true;
   }

   /** True when the given player name is on the ignore list. */
   public boolean isIgnored(String playerName) {
      if (playerName == null) return false;
      for (String n : ignoredPlayers) {
         if (n.equalsIgnoreCase(playerName)) return true;
      }
      return false;
   }

   /** Adds a name (deduplicated case-insensitively). True when added. */
   public boolean addIgnored(String name) {
      if (name == null || name.trim().isEmpty()) return false;
      if (isIgnored(name.trim())) return false;
      ignoredPlayers.add(name.trim());
      return true;
   }

   /** Removes a name (case-insensitive). True when it was on the list. */
   public boolean removeIgnored(String name) {
      if (name == null) return false;
      for (String n : ignoredPlayers) {
         if (n.equalsIgnoreCase(name.trim())) {
            ignoredPlayers.remove(n);
            return true;
         }
      }
      return false;
   }

   /** Reads the "aimhelper" category of config/armorrepair.cfg. */
   public void load(Configuration c) {
      strength = c.getFloat("strength", "aimhelper", strength, 0.0F, 1.0F,
              "How much of the aim correction is applied per tick (0.0-1.0).");
      maxDistance = c.getFloat("maxDistance", "aimhelper", maxDistance, 1.0F, 64.0F,
              "Targets further away than this (blocks) are ignored.");
      onlyMobs = c.getBoolean("onlyMobs", "aimhelper", onlyMobs,
              "Target hostile mobs.");
      onlyPlayers = c.getBoolean("onlyPlayers", "aimhelper", onlyPlayers,
              "Target players (villagers, animals and server NPCs are never targeted).");
      // v4.6.3: one-time migration of the pre-4.6.2 toggle semantics. The
      // toggles used to be "only" filters (both off = target EVERYTHING
      // living, which is how villagers and animals got aimed at) and are
      // plain include switches now. Only the both-off combo has no direct
      // translation - it was the villager bug, so it maps to players-only,
      // the new default. Everything else keeps its saved meaning: players
      // on still targets players (NPCs are filtered out separately since
      // 4.6.2), mobs on still targets hostile mobs.
      int targeting = c.getInt("targetingVersion", "aimhelper", 1, 1, 2,
              "1 = pre-4.6.2 toggle semantics (migrated on load), 2 = the\n"
              + "current players/mobs include switches.");
      if (targeting < 2) {
         if (!onlyPlayers && !onlyMobs) {
            onlyPlayers = true;
            targetingNoticePending = true;
         }
         c.get("aimhelper", "targetingVersion", 2,
                 "1 = pre-4.6.2 toggle semantics (migrated on load), 2 = the\n"
                 + "current players/mobs include switches.").set(2);
      }
      smoothAim = c.getBoolean("smoothAim", "aimhelper", smoothAim,
              "Scale the aim correction down for a smooth turn.");
      smoothFactor = c.getFloat("smoothFactor", "aimhelper", smoothFactor, 0.05F, 1.0F,
              "The smooth-aim scale (0.05-1.0; lower = smoother).");
      requireClick = c.getBoolean("requireClick", "aimhelper", requireClick,
              "Only aim while the attack key is held.");
      fov = c.getFloat("fov", "aimhelper", fov, 10.0F, 360.0F,
              "The targeting cone in degrees.");
      silent = c.getBoolean("silent", "aimhelper", silent,
              "Move the camera relatively instead of setting the rotation.");
      verticalStrength = c.getFloat("verticalStrength", "aimhelper", verticalStrength,
              0.0F, 2.0F, "Vertical aim correction multiplier.");
      horizontalStrength = c.getFloat("horizontalStrength", "aimhelper", horizontalStrength,
              0.0F, 2.0F, "Horizontal aim correction multiplier.");
      helperAim = c.getBoolean("helperAim", "aimhelper", helperAim,
              "Aim through the helper exe as real mouse input (external). Falls\n"
              + "back to the direct rotation when the exe is unavailable.");
      ignoredPlayers.clear();
      for (String n : c.getStringList("ignoredPlayers", "aimhelper", new String[0],
              "Players the assist never targets (/aimhelper add|remove <name>).")) {
         if (!n.trim().isEmpty()) ignoredPlayers.add(n.trim());
      }
      if (c.hasChanged()) c.save();
   }

   /** Writes every setting (and the ignore list) back to the config file. */
   public void save(Configuration c) {
      c.get("aimhelper", "strength", strength).set(strength);
      c.get("aimhelper", "maxDistance", maxDistance).set(maxDistance);
      c.get("aimhelper", "onlyMobs", onlyMobs).set(onlyMobs);
      c.get("aimhelper", "onlyPlayers", onlyPlayers).set(onlyPlayers);
      c.get("aimhelper", "smoothAim", smoothAim).set(smoothAim);
      c.get("aimhelper", "smoothFactor", smoothFactor).set(smoothFactor);
      c.get("aimhelper", "requireClick", requireClick).set(requireClick);
      c.get("aimhelper", "fov", fov).set(fov);
      c.get("aimhelper", "silent", silent).set(silent);
      c.get("aimhelper", "verticalStrength", verticalStrength).set(verticalStrength);
      c.get("aimhelper", "horizontalStrength", horizontalStrength).set(horizontalStrength);
      c.get("aimhelper", "helperAim", helperAim).set(helperAim);
      c.get("aimhelper", "targetingVersion", 2,
              "1 = pre-4.6.2 toggle semantics (migrated on load), 2 = the\n"
              + "current players/mobs include switches.").set(2);
      c.get("aimhelper", "ignoredPlayers", new String[0],
              "Players the assist never targets (/aimhelper add|remove <name>).")
              .set(ignoredPlayers.toArray(new String[ignoredPlayers.size()]));
      c.save();
   }
}
