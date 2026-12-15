package net.zaminmc.armorrepair.aim;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent.ClientTickEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent.Phase;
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

   @SubscribeEvent
   public void onClientTick(ClientTickEvent event) {
      if (event.phase != Phase.END) {
         return;
      }
      Minecraft mc = this.mc;
      if (mc.theWorld == null || mc.thePlayer == null) {
         return;
      }
      // v4.6.3: one chat line when the load migrated a pre-4.6.2
      // config to the new targeting (both-off -> players-only)
      if (AimAssistConfig.consumeTargetingNotice()) {
         mc.thePlayer.addChatMessage(new ChatComponentText(
               EnumChatFormatting.AQUA + "[AR] " + EnumChatFormatting.WHITE
               + "AimHelper targeting updated: players only now - villagers"
               + " and NPCs are never targeted. Press H to adjust."));
      }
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
      if (!AimHelper.aimAssistEnabled) {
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
      this.selectTarget();
      boolean attacking = mc.gameSettings.keyBindAttack.isKeyDown();
      if (this.target != null && !this.targetFrozen
            && (attacking || !AimHelper.config.requireClick)) {
         this.aimAtTarget();
      }
   }

   /** The player the engine state was built for (world-change reset). */
   private EntityPlayerSP lastPlayer;

   /**
    * v4.7.0: one tick of target selection through the engine. The host
    * only computes the line-of-sight ray for the candidates that can
    * actually matter this tick - a strict-cone/range candidate (a possible
    * acquisition or the meaningful-switch check) or the currently retained
    * target (its retention check) - so a crowd outside the cone never pays
    * a ray each.
    */
   private void selectTarget() {
      double maxDistance = AimHelper.config.maxDistance;
      double halfCone = AimHelper.config.fov / 2.0;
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
               || !((AimHelper.config.onlyPlayers && realPlayer)
                     || (AimHelper.config.onlyMobs && hostileMob))
               || (realPlayer
                     && AimHelper.config.isIgnored(((EntityPlayer) living).getName()))) {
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
            maxDistance, AimHelper.config.fov);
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
         float strength = AimHelper.config.strength;
         float horizontalStr = AimHelper.config.horizontalStrength;
         float verticalStr = AimHelper.config.verticalStrength;
         if (AimHelper.config.smoothAim) {
            float smoothFactor = AimHelper.config.smoothFactor;
            yawDiff *= smoothFactor;
            pitchDiff *= smoothFactor;
         }

         float newYaw = currentYaw + yawDiff * strength * horizontalStr;
         float newPitch = currentPitch + pitchDiff * strength * verticalStr;
         if (!AimHelper.config.silent) {
            this.mc.thePlayer.rotationYaw = newYaw;
            this.mc.thePlayer.rotationPitch = newPitch;
         } else {
            this.mc.thePlayer.setAngles(yawDiff * strength * horizontalStr, pitchDiff * strength * verticalStr);
         }
      }
   }
}
