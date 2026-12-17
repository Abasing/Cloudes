package net.zaminmc.armorrepair.aim;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent.ClientTickEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent.Phase;
import net.zaminmc.armorrepair.CloudesConfig;
import net.zaminmc.armorrepair.DebugLog;
import net.zaminmc.armorrepair.helper.FlowInputLock;

/**
 * The aim-assist tick handler. The acquisition filters are the original
 * ones: players on the ignore list ({@code /aimhelper add|remove <name>})
 * are never targeted (v4.4.0), the assist only runs with NO screen open
 * (v4.4.1), it stands down while the repair flow's input lock holds the
 * player (v4.4.6), targeting requires a clear line of sight (v4.6.1) and
 * only real players and hostile mobs are ever eligible (v4.6.2 -
 * villagers, animals and the player-shaped server NPCs are filtered out).
 *
 * v4.7.0: the per-tick "closest wins, nothing remembered" selection is
 * replaced by the pure {@link TargetEngine} - the current target is KEPT
 * while it stays valid (retention margins, a short line-of-sight grace
 * with the camera frozen), and a switch only happens for a meaningful
 * reason (a newcomer at most 70% of the current distance, or the current
 * target lost). Two players a fraction of a block apart no longer trade
 * the camera back and forth; the assist holds the target the player is
 * actually fighting. The engine state is reset whenever the world or the
 * player object changes (a retained entity must never outlive its world)
 * and whenever the assist is toggled off.
 *
 * v4.7.0 also adds the HOLD-TO-PAUSE key (default V): while it is held
 * the assist lets go of the camera and drops its lock - walking through
 * a crowded spawn without disabling the feature, and without anything to
 * remember afterwards (releasing the key IS the restore). The ignore key
 * (default B) toggles the player under the crosshair on the ignore list
 * without typing a command, and the HUD shows the paused state, the
 * current lock and an ignored player under the crosshair - the state is
 * always visible, never a guess.
 */
public class AimAssistHandler {
   private final Minecraft mc = Minecraft.getMinecraft();
   private final TargetEngine engine = new TargetEngine();
   /** The engine's current target as an Entity (null when none). */
   private Entity target = null;
   /** The world/player pair the engine state belongs to (reset on change). */
   private Object lastWorldKey;
   /** True while the retained target's line of sight is blocked (grace). */
   private boolean targetFrozen;
   /**
    * Until when the external path stays skipped after a helper failure
    * (ms epoch) - a dead helper must not be re-asked every single tick
    * (the 5.3.0 log carried one line per tick per second for minutes).
    */
   private long externalBlockedUntil;

   @SubscribeEvent
   public void onClientTick(ClientTickEvent event) {
      if (event.phase != Phase.END) {
         return;
      }
      Minecraft mc = this.mc;
      if (mc.theWorld == null || mc.thePlayer == null) {
         return;
      }
      // v5.2.0: the targeting migration (pre-4.6.2 configs) happens once in
      // the profile migration path - no per-load notice here anymore
      // v4.7.0: a retained target must never outlive its world - respawn
      // and dimension changes hand out new world/player/entity objects, so
      // the engine state resets the moment either identity changes
      Object worldKey = mc.theWorld;
      if (worldKey != this.lastWorldKey || mc.thePlayer != this.lastPlayer) {
         this.lastWorldKey = worldKey;
         this.lastPlayer = mc.thePlayer;
         this.engine.reset();
         this.target = null;
         this.targetFrozen = false;
      }
      if (!CloudesConfig.modEnabled || !CloudesConfig.aimAssistEnabled) {
         if (this.target != null) {
            this.engine.reset();
            this.target = null;
         }
         return;
      }
      if (mc.currentScreen != null) {
         return;   // no screen - like every other keybind (v4.4.1)
      }
      if (FlowInputLock.isActive()) {
         return;   // the repair flow owns the input while it grabs armor
      }
      if (net.zaminmc.armorrepair.helper.NativeFlow.isAimFrozen()) {
         return;   // v4.7.0: a wear-back click is in flight - the camera stays put
      }
      // v4.7.0: the ignore key works whether the assist is on or not -
      // it manages the list, not the camera
      while (AimHelper.ignoreKey.isPressed()) {
         this.toggleCrosshairIgnored();
      }
      // v4.7.0: hold-to-pause - the assist lets go while the key is held;
      // releasing it is the whole restore, so there is nothing to forget
      if (AimHelper.isSuppressed()) {
         if (this.target != null) {
            this.engine.reset();
            this.target = null;
            this.targetFrozen = false;
         }
         return;
      }
      this.selectTarget();
      boolean attacking = mc.gameSettings.keyBindAttack.isKeyDown();
      if (this.target != null && !this.targetFrozen
            && (attacking || !CloudesConfig.aimRequireClick)) {
         this.aimAtTarget();
      }
   }

   /** The player the engine state was built for (world-change reset). */
   private EntityPlayerSP lastPlayer;

   /**
    * v4.7.0: B - toggle the player under the crosshair on the ignore
    * list. No command typing mid-fight: point at them, press the key,
    * the chat answers. An ignored player is dropped as a target the same
    * tick (the engine sees them vanish from the candidate list).
    */
   private void toggleCrosshairIgnored() {
      Minecraft mc = this.mc;
      if (mc.thePlayer == null || mc.objectMouseOver == null
            || mc.objectMouseOver.typeOfHit != MovingObjectPosition.MovingObjectType.ENTITY
            || !(mc.objectMouseOver.entityHit instanceof EntityPlayer)) {
         mc.thePlayer.addChatMessage(new ChatComponentText(
               EnumChatFormatting.GRAY + "[Cloudes] point your crosshair at the player"
                     + " first, then press " + keyName(AimHelper.ignoreKey)
                     + " to ignore/unignore them"));
         return;
      }
      EntityPlayer hit = (EntityPlayer) mc.objectMouseOver.entityHit;
      if (this.isNpc(hit)) {
         mc.thePlayer.addChatMessage(new ChatComponentText(
               EnumChatFormatting.GRAY + "[Cloudes] that is not a real player - NPCs"
                     + " are never targeted anyway"));
         return;
      }
      String name = hit.getName();
      boolean nowIgnored = !CloudesConfig.isIgnoredPlayer(name);
      if (nowIgnored) {
         CloudesConfig.addIgnoredPlayer(name);
         mc.thePlayer.addChatMessage(new ChatComponentText(
               EnumChatFormatting.GREEN + "[Cloudes] " + EnumChatFormatting.WHITE + name
                     + " is now ignored - the aim assist will not target them"));
      } else {
         CloudesConfig.removeIgnoredPlayer(name);
         mc.thePlayer.addChatMessage(new ChatComponentText(
               EnumChatFormatting.GREEN + "[Cloudes] " + EnumChatFormatting.WHITE + name
                     + " can be targeted again"));
      }
      CloudesConfig.requestSave();
      DebugLog.log("aim", "ignore key: " + name + " -> "
            + (nowIgnored ? "ignored" : "targetable") + " (crosshair toggle)");
   }

   /** The bound key's name ("B"), unbound shows "(none)". */
   private static String keyName(KeyBinding binding) {
      int code = binding.getKeyCode();
      return code > 0 ? org.lwjgl.input.Keyboard.getKeyName(code) : "(none)";
   }

   /**
    * v4.7.0: the small HUD indicator, top right - the assist's state is
    * always visible, never a guess: the hold-to-pause marker while the
    * key is held, the current lock's name while the assist is tracking,
    * and an ignored player under the crosshair. Only in game; the debug
    * overlay's own lines are never touched.
    */
   @SubscribeEvent
   public void onOverlayText(RenderGameOverlayEvent.Text event) {
      Minecraft mc = this.mc;
      if (mc.thePlayer == null || mc.theWorld == null || mc.currentScreen != null) {
         return;
      }
      if (CloudesConfig.aimAssistEnabled && AimHelper.isSuppressed()) {
         event.right.add(EnumChatFormatting.YELLOW + "Aim paused ("
               + keyName(AimHelper.pauseKey) + " held)");
      } else if (CloudesConfig.aimAssistEnabled && this.target != null && this.target instanceof EntityPlayer) {
         event.right.add(EnumChatFormatting.GREEN + "Aim: "
               + ((EntityPlayer) this.target).getName()
               + (this.targetFrozen ? EnumChatFormatting.YELLOW + " (blocked)" : ""));
      }
      if (mc.objectMouseOver != null
            && mc.objectMouseOver.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY
            && mc.objectMouseOver.entityHit instanceof EntityPlayer) {
         EntityPlayer hit = (EntityPlayer) mc.objectMouseOver.entityHit;
         if (CloudesConfig.isIgnoredPlayer(hit.getName())) {
            event.right.add(EnumChatFormatting.RED + hit.getName() + " is ignored ("
                  + keyName(AimHelper.ignoreKey) + " toggles)");
         }
      }
   }

   /**
    * v4.7.0: one tick of target selection through the engine. The host
    * only computes the line-of-sight ray for the candidates that can
    * actually matter this tick - a strict-cone/range candidate (a possible
    * acquisition or the meaningful-switch check) or the currently retained
    * target (its retention check) - so a crowd outside the cone never pays
    * a ray each.
    */
   private void selectTarget() {
      double maxDistance = CloudesConfig.aimMaxDistance;
      double halfCone = CloudesConfig.aimFov / 2.0;
      List<TargetEngine.Candidate> candidates =
            new ArrayList<TargetEngine.Candidate>();
      Object current = this.engine.currentTarget();

      for (Entity entity : this.mc.theWorld.loadedEntityList) {
         if (entity == this.mc.thePlayer || !(entity instanceof EntityLivingBase)) {
            continue;
         }
         EntityLivingBase living = (EntityLivingBase) entity;
         boolean realPlayer = living instanceof EntityPlayer
               && !this.isNpc((EntityPlayer) living);
         boolean hostileMob = living instanceof EntityMob;
         if (living.isDead
               || !((CloudesConfig.aimOnlyPlayers && realPlayer)
                     || (CloudesConfig.aimOnlyMobs && hostileMob))
               || (realPlayer
                     && CloudesConfig.isIgnoredPlayer(((EntityPlayer) living).getName()))) {
            continue;   // never eligible: dead, wrong type or ignored
         }
         double distance = this.mc.thePlayer.getDistanceToEntity(entity);
         if (distance > maxDistance * TargetEngine.RANGE_MARGIN) {
            continue;   // beyond even the retention margin - cannot matter
         }
         double[] cone = this.coneDiff(living);
         boolean strict = distance <= maxDistance
               && cone[0] <= halfCone && cone[1] <= halfCone;
         boolean isCurrent = entity == current;
         if (!strict && !isCurrent) {
            continue;   // outside the strict cone and not retained - skip
         }
         // the ray runs only for candidates that can matter (see above)
         boolean visible = this.canSee(living);
         candidates.add(new TargetEngine.Candidate(entity, distance,
               cone[0], cone[1], visible));
      }

      TargetEngine.Decision decision = this.engine.update(candidates,
            maxDistance, CloudesConfig.aimFov);
      this.target = (Entity) decision.target;
      this.targetFrozen = this.target != null && !decision.aim;
   }

   /** Absolute (yaw, pitch) difference to the entity's eye, in degrees. */
   private double[] coneDiff(EntityLivingBase living) {
      double deltaX = living.posX - this.mc.thePlayer.posX;
      double deltaZ = living.posZ - this.mc.thePlayer.posZ;
      double deltaY = living.posY + living.getEyeHeight()
            - (this.mc.thePlayer.posY + this.mc.thePlayer.getEyeHeight());
      double distance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
      double yaw = Math.toDegrees(Math.atan2(-deltaX, deltaZ));
      double pitch = Math.toDegrees(Math.atan2(-deltaY, distance));
      double yawDiff = Math.abs(MathHelper.wrapAngleTo180_float(
            this.mc.thePlayer.rotationYaw - (float) yaw));
      double pitchDiff = Math.abs(MathHelper.wrapAngleTo180_float(
            this.mc.thePlayer.rotationPitch - (float) pitch));
      return new double[]{yawDiff, pitchDiff};
   }

   private boolean canSee(EntityLivingBase living) {
      Vec3 eyes = new Vec3(this.mc.thePlayer.posX,
            this.mc.thePlayer.posY + this.mc.thePlayer.getEyeHeight(),
            this.mc.thePlayer.posZ);
      Vec3 aimPoint = new Vec3(living.posX,
            living.posY + living.getEyeHeight(), living.posZ);
      return this.mc.theWorld.rayTraceBlocks(eyes, aimPoint) == null;
   }

   /**
    * Server NPCs - lobby dummies, shopkeepers, Citizens player entities -
    * are shaped exactly like players, so the player filter alone cannot
    * tell them apart. The one reliable difference: a real player always
    * has a tab-list entry, while an NPC spawned through packets never gets
    * one (or is removed from it again once its skin is loaded). With no
    * tab list to compare against, nothing is an NPC - the check must
    * never cost a legitimate target.
    */
   private boolean isNpc(EntityPlayer player) {
      NetHandlerPlayClient netHandler = this.mc.getNetHandler();
      if (netHandler == null) return false;
      if (netHandler.getPlayerInfoMap().isEmpty()) return false;
      return netHandler.getPlayerInfo(player.getUniqueID()) == null
            && netHandler.getPlayerInfo(player.getName()) == null;
   }

   private void aimAtTarget() {
      if (this.target != null) {
         double deltaX = this.target.posX - this.mc.thePlayer.posX;
         double deltaZ = this.target.posZ - this.mc.thePlayer.posZ;
         double deltaY = this.target.posY + this.target.getEyeHeight() - (this.mc.thePlayer.posY + this.mc.thePlayer.getEyeHeight());
         double distance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
         double yaw = Math.toDegrees(Math.atan2(-deltaX, deltaZ));
         double pitch = Math.toDegrees(Math.atan2(-deltaY, distance));
         float currentYaw = this.mc.thePlayer.rotationYaw;
         float currentPitch = this.mc.thePlayer.rotationPitch;
         float yawDiff = MathHelper.wrapAngleTo180_float((float)yaw - currentYaw);
         float pitchDiff = MathHelper.wrapAngleTo180_float((float)pitch - currentPitch);
         float strength = CloudesConfig.aimStrength;
         float horizontalStr = CloudesConfig.aimHorizontalStrength;
         float verticalStr = CloudesConfig.aimVerticalStrength;
         if (CloudesConfig.aimSmooth) {
            float smoothFactor = CloudesConfig.aimSmoothFactor;
            yawDiff *= smoothFactor;
            pitchDiff *= smoothFactor;
         }
         float yawDelta = yawDiff * strength * horizontalStr;
         float pitchDelta = pitchDiff * strength * verticalStr;

         // 5.0.0: the EXTERNAL path - the correction goes out through the
         // helper exe as a REAL relative mouse move (MLOOK), so the vanilla
         // client rotates the camera exactly like a physical mouse move and
         // builds every packet itself. Same targeting, same per-tick math;
         // the direct rotation below stays as the fallback (non-Windows, a
         // pre-5.0.0 helper, a refusal or the cinematic camera).
         if (this.aimExternal(yawDelta, pitchDelta)) {
            return;
         }

         if (!CloudesConfig.aimSilent) {
            this.mc.thePlayer.rotationYaw = currentYaw + yawDelta;
            this.mc.thePlayer.rotationPitch = currentPitch + pitchDelta;
         } else {
            // setAngles reads its pitch input as a MOUSE delta (positive =
            // look UP - vanilla subtracts it from the pitch); pitchDelta is
            // a correction in DEGREES (positive = target below = look
            // DOWN). Passing it straight through aimed vertically INVERTED
            // and walked the camera into the pitch clamp (the 5.3.0 "it
            // just looks down and does nothing" report). The negation maps
            // the correction onto the mouse convention; the 0.15 scaling
            // (silent mode's subtle movement) is setAngles' own behavior
            // and stays.
            this.mc.thePlayer.setAngles(yawDelta, -pitchDelta);
         }
      }
   }

   /**
    * 5.0.0: one tick of external aim. Converts the correction from degrees
    * into raw mouse counts with the vanilla sensitivity curve
    * ({@link AimMouseMath}) and sends it as a real relative mouse move.
    *
    * The silent mode applies its delta through setAngles - which scales
    * BOTH axes by 0.15 and reads its pitch input as a MOUSE delta (positive
    * = up), the opposite sign of the degree correction. The direct silent
    * path therefore negates the pitch (see aimAtTarget) and this
    * conversion mirrors that corrected mapping: the camera change is the
    * same whichever path a tick takes.
    *
    * @return true when the move was handed to the helper (or the computed
    *         counts were zero - nothing to move), false when the caller
    *         must use the direct rotation instead
    */
   private boolean aimExternal(float yawDelta, float pitchDelta) {
      if (!CloudesConfig.aimHelperAim) {
         return false;
      }
      // a dead or failing helper is not re-asked per tick: for two seconds
      // every correction goes straight to the direct rotation instead
      long now = System.currentTimeMillis();
      if (now < this.externalBlockedUntil) {
         return false;
      }
      // the cinematic camera's smoothing filter spreads one input over many
      // ticks - the counts would not land as computed. The direct rotation
      // (which bypasses the filter) keeps the built-in behavior there.
      if (this.mc.gameSettings.smoothCamera
            || !AimMouseMath.isConvertible(this.mc.gameSettings.mouseSensitivity)) {
         return false;
      }
      int dx = AimMouseMath.yawCounts(this.mc.gameSettings.mouseSensitivity,
            yawDelta * (CloudesConfig.aimSilent ? 0.15F : 1.0F));
      int dy = AimMouseMath.pitchCounts(this.mc.gameSettings.mouseSensitivity,
            this.mc.gameSettings.invertMouse,
            pitchDelta * (CloudesConfig.aimSilent ? 0.15F : 1.0F));
      if (dx == 0 && dy == 0) {
         return true;   // correction smaller than one mouse count this tick
      }
      try {
         net.zaminmc.armorrepair.helper.BridgeLink.INSTANCE.mouseMoveRelative(dx, dy);
         DebugLog.log("aim", "external aim: MLOOK " + dx + " " + dy);
         return true;
      } catch (net.zaminmc.armorrepair.helper.HelperLink.Failure e) {
         // dead helper / refused (ERR FOCUS = alt-tabbed, ERR SEND,
         // ERR MODULE = the aim module restarted): the direct rotation
         // covers this tick - the assist never skips a beat
         this.externalBlockedUntil = System.currentTimeMillis() + 2000;
         DebugLog.log("aim", "external aim unavailable (" + e.getMessage()
               + ") - direct rotation for the next 2 s");
         return false;
      }
   }
}
