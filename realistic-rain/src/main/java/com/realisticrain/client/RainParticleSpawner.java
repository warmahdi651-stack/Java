package com.realisticrain.client;

import com.realisticrain.block.ModBlocks;
import com.realisticrain.block.RainPuddleBlock;
import com.realisticrain.config.RainClientConfig;
import com.realisticrain.particle.ModParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Spawns all ambient rain particles around the player:
 * - Crisp raindrop splashes on solid ground & roofs (angled slightly by wind)
 * - Flat concentric ripples on lakes, rivers, oceans, water cauldrons, and rain puddles
 * - Hanging & falling drips under wet roof eaves, overhangs, and leaves (lingers after rain!)
 * - Soft drifting ground mist during rain & rising evaporation steam when drying in sunlight
 * - Fine dripping droplets off wet players and nearby mobs when sheltering indoors
 */
public final class RainParticleSpawner {
    public static void tick(Minecraft mc, ClientLevel level, Player player) {
        if (mc.isPaused() || player.isUnderWater()) {
            return;
        }
        ParticleStatus status = mc.options.particles().get();
        if (status == ParticleStatus.MINIMAL) {
            return;
        }
        float statusMul = (status == ParticleStatus.DECREASED) ? 0.5F : 1.0F;
        float scale = RainClientConfig.QUALITY_PRESET.get().particleScale * statusMul;
        float rain = ClientWeatherState.getEffectiveRainIntensity(1.0F);
        float wetness = ClientWeatherState.getWetness(1.0F);
        if (rain <= 0.02F && wetness <= 0.08F && ClientWeatherState.getPlayerWetness() <= 0.08F) {
            return;
        }

        RandomSource rand = level.random;
        BlockPos origin = player.blockPosition();
        float windX = ClientWeatherState.getWindX(1.0F);
        float windZ = ClientWeatherState.getWindZ(1.0F);
        boolean customParticles = RainClientConfig.ENABLE_CUSTOM_PARTICLES.get();

        // 1. Raindrop impacts: splashes on solid surfaces, flat ripples on water/puddles/cauldrons
        if (rain > 0.04F) {
            int impactCount = Math.round((8.0F + 28.0F * rain) * scale);
            int radius = 14;
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (int i = 0; i < impactCount; i++) {
                int dx = rand.nextInt(radius * 2 + 1) - radius;
                int dz = rand.nextInt(radius * 2 + 1) - radius;
                if (dx * dx + dz * dz > radius * radius) {
                    continue;
                }
                int x = origin.getX() + dx;
                int z = origin.getZ() + dz;
                int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                if (Math.abs(topY - origin.getY()) > 12) {
                    continue;
                }
                m.set(x, topY, z);
                Biome biome = level.getBiome(m).value();
                if (biome.getPrecipitationAt(m) != Biome.Precipitation.RAIN) {
                    continue;
                }

                double px = x + rand.nextDouble();
                double pz = z + rand.nextDouble();
                BlockState atTop = level.getBlockState(m);
                BlockState below = level.getBlockState(m.setY(topY - 1));
                FluidState fluidBelow = below.getFluidState();

                if (!customParticles) {
                    level.addParticle(ParticleTypes.RAIN, px, topY + 0.02, pz, 0, 0, 0);
                    continue;
                }

                if (atTop.is(ModBlocks.RAIN_PUDDLE.get())) {
                    double sy = topY + RainPuddleBlock.surfaceHeight(atTop) + 0.014;
                    level.addParticle(ModParticles.WATER_RIPPLE.get(), px, sy, pz, 0, 0, 0);
                    if (rand.nextFloat() < 0.40F) {
                        level.addParticle(ModParticles.RAIN_SPLASH.get(), px, sy, pz, windX * 0.02, 0.02, windZ * 0.02);
                    }
                } else if (below.is(ModBlocks.RAIN_PUDDLE.get())) {
                    double sy = (topY - 1) + RainPuddleBlock.surfaceHeight(below) + 0.014;
                    level.addParticle(ModParticles.WATER_RIPPLE.get(), px, sy, pz, 0, 0, 0);
                } else if (!fluidBelow.isEmpty()) {
                    double sy = (topY - 1) + fluidBelow.getHeight(level, m) + 0.015;
                    level.addParticle(ModParticles.WATER_RIPPLE.get(), px, sy, pz, 0, 0, 0);
                    if (rand.nextFloat() < 0.25F) {
                        level.addParticle(ModParticles.RAIN_SPLASH.get(), px, sy, pz, 0, 0.015, 0);
                    }
                } else if (below.is(Blocks.WATER_CAULDRON)) {
                    int lvl = below.getValue(LayeredCauldronBlock.LEVEL);
                    double sy = (topY - 1) + (0.37 + lvl * 0.19);
                    level.addParticle(ModParticles.WATER_RIPPLE.get(), x + 0.25 + rand.nextDouble() * 0.5, sy, z + 0.25 + rand.nextDouble() * 0.5, 0, 0, 0);
                } else if (below.is(Blocks.MAGMA_BLOCK) || below.is(Blocks.LAVA) || below.is(Blocks.CAMPFIRE)) {
                    level.addParticle(ParticleTypes.SMOKE, px, topY + 0.08, pz, windX * 0.015, 0.035, windZ * 0.015);
                } else if (below.isFaceSturdy(level, m, Direction.UP) || below.is(BlockTags.LEAVES)) {
                    level.addParticle(ModParticles.RAIN_SPLASH.get(), px, topY + 0.03, pz,
                        windX * 0.025, 0.018 + rand.nextDouble() * 0.018, windZ * 0.025);
                    if (rain > 0.72F && rand.nextFloat() < 0.14F) {
                        level.addParticle(ModParticles.SPRAY_DROP.get(), px, topY + 0.06, pz,
                            (rand.nextDouble() - 0.5) * 0.05 + windX * 0.04,
                            0.045 + rand.nextDouble() * 0.05,
                            (rand.nextDouble() - 0.5) * 0.05 + windZ * 0.04);
                    }
                }
            }
        }

        // 2. Hanging & falling drips under wet roof eaves, overhangs, and leaves (continues while drying!)
        if (customParticles && RainClientConfig.ENABLE_ROOF_DRIPS.get() && wetness > 0.18F) {
            float dripFactor = Math.max(rain * 0.9F, wetness * 0.85F);
            int tries = Math.max(1, Math.round((3.0F + 9.0F * dripFactor) * scale));
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (int i = 0; i < tries; i++) {
                int x = origin.getX() + rand.nextInt(19) - 9;
                int z = origin.getZ() + rand.nextInt(19) - 9;
                int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                int roofY = topY - 1;
                if (roofY < origin.getY() || roofY > origin.getY() + 9) {
                    continue;
                }
                m.set(x, roofY, z);
                BlockState roof = level.getBlockState(m);
                if (roof.isAir() || !roof.getFluidState().isEmpty()) {
                    continue;
                }
                // Underneath must be air so the droplet actually drips off an overhang/leaf!
                if (!level.getBlockState(m.setY(roofY - 1)).isAir()) {
                    continue;
                }
                boolean isLeaves = roof.is(BlockTags.LEAVES);
                boolean isEdge = isLeaves || isRoofEdge(level, x, roofY, z);
                if (!isEdge && rand.nextFloat() < 0.88F) {
                    continue;
                }
                if (level.getBiome(m.setY(topY)).value().getPrecipitationAt(m) != Biome.Precipitation.RAIN) {
                    continue;
                }
                level.addParticle(ModParticles.ROOF_DRIP.get(),
                    x + 0.12 + rand.nextDouble() * 0.76,
                    roofY - 0.02,
                    z + 0.12 + rand.nextDouble() * 0.76,
                    0, 0, 0);
            }
        }

        // 3. Low rolling ground mist during rain & gentle rising post-rain evaporation steam in sunlight
        if (customParticles && RainClientConfig.ENABLE_GROUND_MIST.get() && (level.getGameTime() % 2 == 0)) {
            boolean postRainSteam = rain < 0.10F && wetness > 0.25F && level.isDay();
            float mistDriver = postRainSteam ? (wetness * 0.65F) : Mth.clamp((rain - 0.30F) / 0.70F, 0.0F, 1.0F);
            if (mistDriver > 0.08F) {
                int count = Math.max(1, Math.round(mistDriver * 2.8F * scale));
                for (int i = 0; i < count; i++) {
                    if (rand.nextFloat() > 0.65F) continue;
                    int x = origin.getX() + rand.nextInt(33) - 16;
                    int z = origin.getZ() + rand.nextInt(33) - 16;
                    int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    if (Math.abs(topY - origin.getY()) > 10) continue;
                    BlockPos p = new BlockPos(x, topY, z);
                    if (!level.canSeeSky(p)) continue;
                    if (level.getBiome(p).value().getPrecipitationAt(p) != Biome.Precipitation.RAIN) continue;

                    double vx = windX * (postRainSteam ? 0.010 : 0.045) + (rand.nextDouble() - 0.5) * 0.01;
                    double vy = postRainSteam ? (0.010 + rand.nextDouble() * 0.010) : (0.002 + rand.nextDouble() * 0.005);
                    double vz = windZ * (postRainSteam ? 0.010 : 0.045) + (rand.nextDouble() - 0.5) * 0.01;
                    level.addParticle(ModParticles.RAIN_MIST.get(),
                        x + rand.nextDouble(), topY + 0.35 + rand.nextDouble() * 0.6, z + rand.nextDouble(),
                        vx, vy, vz);
                }
            }
        }

        // 4. Wet players & nearby living mobs dripping water after coming indoors
        if (customParticles && RainClientConfig.ENABLE_ENTITY_DRIPS.get() && level.getGameTime() % 4 == 0) {
            float pw = ClientWeatherState.getPlayerWetness();
            if (pw > 0.15F && !ShelterAnalyzer.isDirectlyUnderSky() && rand.nextFloat() < pw * 0.85F) {
                spawnEntityDrip(level, player, rand);
            }
            if (rain > 0.25F || wetness > 0.45F) {
                AABB box = player.getBoundingBox().inflate(10.0);
                List<LivingEntity> entities = level.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e != player && !e.isUnderWater() && !e.isSpectator()
                        && (e.isInWaterRainOrBubble() || level.canSeeSky(e.blockPosition().above())));
                for (LivingEntity e : entities) {
                    if (rand.nextFloat() < 0.22F * Math.max(rain, wetness * 0.4F)) {
                        spawnEntityDrip(level, e, rand);
                    }
                }
            }
        }
    }

    private static boolean isRoofEdge(ClientLevel level, int x, int y, int z) {
        return level.getBlockState(new BlockPos(x + 1, y, z)).isAir()
            || level.getBlockState(new BlockPos(x - 1, y, z)).isAir()
            || level.getBlockState(new BlockPos(x, y, z + 1)).isAir()
            || level.getBlockState(new BlockPos(x, y, z - 1)).isAir();
    }

    private static void spawnEntityDrip(ClientLevel level, LivingEntity entity, RandomSource rand) {
        double w = entity.getBbWidth() * 0.42;
        double h = entity.getBbHeight();
        level.addParticle(ModParticles.SPRAY_DROP.get(),
            entity.getX() + (rand.nextDouble() * 2.0 - 1.0) * w,
            entity.getY() + h * (0.25 + rand.nextDouble() * 0.65),
            entity.getZ() + (rand.nextDouble() * 2.0 - 1.0) * w,
            (rand.nextDouble() - 0.5) * 0.008,
            -0.02,
            (rand.nextDouble() - 0.5) * 0.008);
    }

    private RainParticleSpawner() {}
}
