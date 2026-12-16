package com.realisticwind.weather;

import com.realisticwind.config.WindCommonConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Applies physical, shelter-aware, non-destructive wind forces around active players:
 * - Tumbles exposed dropped items in moderate+ wind
 * - Gently nudges exposed walking players & mobs in strong+ wind (sneaking strongly resists)
 * - Boosts downwind boats & gives realistic tailwind/headwind feel to gliding elytra
 * - Adds subtle realistic crosswind drift to airborne arrows
 */
public final class WindPhysicsManager {

    public static void tickForPlayer(ServerLevel level, ServerPlayer player, float speed, float angle, float gust) {
        if (speed < 0.28F) {
            return;
        }
        float dirX = Mth.cos(angle);
        float dirZ = Mth.sin(angle);
        float effective = speed * (1.0F + gust * 0.55F);

        // 1. Player (walking, boat sailing, or elytra gliding)
        if (!player.isSpectator() && !player.getAbilities().flying && !player.isInWaterOrBubble()) {
            Entity vehicle = player.getVehicle();
            if (vehicle instanceof Boat boat) {
                if (WindCommonConfig.AFFECT_BOATS_AND_ELYTRA.get() && isExposedToWind(level, boat.blockPosition(), dirX, dirZ) > 0.3F) {
                    double boost = Mth.clamp((effective - 0.30F) * 0.012, 0.0, 0.028);
                    boat.setDeltaMovement(boat.getDeltaMovement().add(dirX * boost, 0.0, dirZ * boost));
                    boat.hurtMarked = true;
                }
            } else if (player.isFallFlying()) {
                if (WindCommonConfig.AFFECT_BOATS_AND_ELYTRA.get() && isExposedToWind(level, player.blockPosition(), dirX, dirZ) > 0.25F) {
                    Vec3 v = player.getDeltaMovement();
                    double push = Mth.clamp((effective - 0.28F) * 0.016, 0.0, 0.036);
                    player.setDeltaMovement(v.x + dirX * push, v.y, v.z + dirZ * push);
                    player.hurtMarked = true;
                }
            } else if (WindCommonConfig.PUSH_ENTITIES.get() && effective >= 0.78F) {
                float exp = isExposedToWind(level, player.blockPosition(), dirX, dirZ);
                if (exp > 0.25F) {
                    double push = Mth.clamp((effective - 0.76F) * 0.022, 0.0, 0.042) * exp;
                    if (player.isShiftKeyDown()) push *= 0.20;
                    if (!player.onGround()) push *= 1.15;
                    player.setDeltaMovement(player.getDeltaMovement().add(dirX * push, 0.0, dirZ * push));
                    player.hurtMarked = true;
                }
            }
        }

        // 2. Nearby dropped items, mobs, and airborne arrows (every 2 ticks per player for lightweight perf)
        if (((level.getGameTime() + player.getId()) & 1L) != 0L) {
            return;
        }
        AABB box = player.getBoundingBox().inflate(22.0, 12.0, 22.0);
        List<Entity> entities = level.getEntities(player, box, e ->
            e.isAlive() && !e.isSpectator() && !e.isInWaterOrBubble()
                && (e instanceof ItemEntity || e instanceof LivingEntity || e instanceof AbstractArrow));

        boolean blowItems = WindCommonConfig.BLOW_DROPPED_ITEMS.get();
        boolean pushMobs = WindCommonConfig.PUSH_ENTITIES.get() && effective >= 0.84F;
        boolean arrowDrift = WindCommonConfig.ARROW_CROSSWIND.get() && effective >= 0.62F;

        for (Entity e : entities) {
            BlockPos bp = e.blockPosition();
            if (e instanceof ItemEntity) {
                if (!blowItems) continue;
                float exp = isExposedToWind(level, bp, dirX, dirZ);
                if (exp <= 0.2F) continue;
                double push = Mth.clamp((effective - 0.30F) * 0.026, 0.004, 0.062) * exp;
                double lift = (effective > 1.25F && e.onGround() && level.random.nextFloat() < 0.08F) ? 0.06 : 0.0;
                e.setDeltaMovement(e.getDeltaMovement().add(dirX * push, lift, dirZ * push));
            } else if (e instanceof AbstractArrow arrow) {
                if (!arrowDrift || arrow.onGround()) continue;
                float exp = isExposedToWind(level, bp, dirX, dirZ);
                if (exp <= 0.25F) continue;
                double drift = Mth.clamp((effective - 0.60F) * 0.011, 0.0, 0.022) * exp;
                arrow.setDeltaMovement(arrow.getDeltaMovement().add(dirX * drift, 0.0, dirZ * drift));
            } else if (e instanceof LivingEntity living && !(living instanceof ServerPlayer)) {
                if (!pushMobs) continue;
                float exp = isExposedToWind(level, bp, dirX, dirZ);
                if (exp <= 0.3F) continue;
                double massFactor = living.getBbWidth() > 1.3F ? 0.45 : 1.0;
                double push = Mth.clamp((effective - 0.82F) * 0.019, 0.0, 0.036) * exp * massFactor;
                living.setDeltaMovement(living.getDeltaMovement().add(dirX * push, 0.0, dirZ * push));
            }
        }
    }

    /**
     * Quick upwind windbreak check: returns 0.0 when sheltered under a roof or right behind a solid upwind wall,
     * and up to 1.0 when open to the blowing wind (plus small altitude boost).
     */
    public static float isExposedToWind(ServerLevel level, BlockPos pos, float dirX, float dirZ) {
        if (!level.isLoaded(pos)) return 0.0F;
        int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
        if (pos.getY() + 1 < topY) {
            return 0.0F;
        }
        float blocked = 0.0F;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int step = 1; step <= 6; step++) {
            int ux = Mth.floor(pos.getX() + 0.5 - dirX * step);
            int uz = Mth.floor(pos.getZ() + 0.5 - dirZ * step);
            m.set(ux, pos.getY() + 1, uz);
            if (!level.isLoaded(m)) break;
            if (level.getBlockState(m).isSolidRender(level, m)) {
                blocked += (7 - step) * 0.22F;
                if (blocked >= 1.0F) return 0.0F;
            }
        }
        float altBoost = pos.getY() > 96 ? Mth.clamp((pos.getY() - 96) / 100.0F * 0.35F, 0.0F, 0.35F) : 0.0F;
        return Mth.clamp(1.0F - blocked, 0.0F, 1.0F) * (1.0F + altBoost);
    }

    private WindPhysicsManager() {}
}
