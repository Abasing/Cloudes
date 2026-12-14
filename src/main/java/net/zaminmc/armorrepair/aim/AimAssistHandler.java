package net.zaminmc.armorrepair.aim;

import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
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
 * The original aim-assist tick handler - with two additions on top of the
 * original logic: players on the ignore list
 * ({@code /aimhelper add|remove <player-name>}) are never targeted (v4.4.0),
 * and the assist only runs with NO screen open (v4.4.1) - inventory, chests
 * and every other container menu included. A camera rotation behind an open
 * GUI happens invisibly in the container view and visibly wrong in third
 * person; vanilla gates its own keybinds the same way. v4.4.6: the assist
 * also stands down while the repair flow's input lock holds the player - a
 * rotating camera and a moving-armor flow would fight for the mouse.
 * v4.6.1: the targeting requires a clear line of sight - the vanilla client
 * ray trace from the player's eyes to the target's; any block in between
 * (a wall, a floor) hides the target, so the assist never tracks anyone
 * through walls. v4.6.2: only real players and hostile mobs are ever
 * targeted - villagers, animals and the player-shaped server NPCs (lobby
 * dummies, shopkeepers) that pass the old instanceof check are filtered
 * out, and the mobs/players toggles now include their type instead of
 * restricting it (both off used to target EVERYTHING living).
 */
public class AimAssistHandler {
   private final Minecraft mc = Minecraft.getMinecraft();
   private Entity target = null;

   @SubscribeEvent
   public void onClientTick(ClientTickEvent event) {
      if (event.phase == Phase.END) {
         if (this.mc.theWorld != null && this.mc.thePlayer != null) {
            // v4.6.3: one chat line when the load migrated a pre-4.6.2
            // config to the new targeting (both-off -> players-only)
            if (AimAssistConfig.consumeTargetingNotice()) {
               this.mc.thePlayer.addChatMessage(new ChatComponentText(
                     EnumChatFormatting.AQUA + "[AR] " + EnumChatFormatting.WHITE
                     + "AimHelper targeting updated: players only now - villagers"
                     + " and NPCs are never targeted. Press H to adjust."));
            }
            if (AimHelper.aimAssistEnabled) {
               if (this.mc.currentScreen != null) {
                  return;
               }
               if (FlowInputLock.isActive()) {
                  return; // the repair flow owns the input while it grabs armor
               }
               if (this.mc.gameSettings.keyBindAttack.isKeyDown()
                     || !AimHelper.config.requireClick) {
                  this.findTarget();
                  if (this.target != null) {
                     this.aimAtTarget();
                  }
               }
            }
         }
      }
   }

   private void findTarget() {
      this.target = null;
      double closestDistance = AimHelper.config.maxDistance;

      for (Entity entity : this.mc.theWorld.loadedEntityList) {
         if (entity != this.mc.thePlayer && entity instanceof EntityLivingBase) {
            EntityLivingBase living = (EntityLivingBase)entity;
            boolean realPlayer = living instanceof EntityPlayer
                  && !this.isNpc((EntityPlayer)living);
            boolean hostileMob = living instanceof EntityMob;
            if (!living.isDead
               && ((AimHelper.config.onlyPlayers && realPlayer)
                  || (AimHelper.config.onlyMobs && hostileMob))
               && !(realPlayer
                  && AimHelper.config.isIgnored(((EntityPlayer)living).getName()))) {
               double distance = this.mc.thePlayer.getDistanceToEntity(entity);
               if (!(distance > AimHelper.config.maxDistance) && this.isInFOV(entity)
                     && distance < closestDistance && this.canSee(living)) {
                  closestDistance = distance;
                  this.target = entity;
               }
            }
         }
      }
   }

   private boolean isInFOV(Entity entity) {
      double deltaX = entity.posX - this.mc.thePlayer.posX;
      double deltaZ = entity.posZ - this.mc.thePlayer.posZ;
      double deltaY = entity.posY + entity.getEyeHeight() - (this.mc.thePlayer.posY + this.mc.thePlayer.getEyeHeight());
      double distance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
      double yaw = Math.toDegrees(Math.atan2(-deltaX, deltaZ));
      double pitch = Math.toDegrees(Math.atan2(-deltaY, distance));
      double yawDiff = Math.abs(MathHelper.wrapAngleTo180_float(this.mc.thePlayer.rotationYaw - (float)yaw));
      double pitchDiff = Math.abs(MathHelper.wrapAngleTo180_float(this.mc.thePlayer.rotationPitch - (float)pitch));
      return yawDiff <= AimHelper.config.fov / 2.0F && pitchDiff <= AimHelper.config.fov / 2.0F;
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
