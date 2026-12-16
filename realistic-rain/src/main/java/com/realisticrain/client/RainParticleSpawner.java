package com.realisticrain.client;

import com.realisticrain.block.ModBlocks;
import com.realisticrain.block.RainPuddleBlock;
import com.realisticrain.config.RainClientConfig;
import com.realisticrain.particle.ModParticles;
import com.realisticrain.sound.ModSounds;
import com.realisticrain.weather.PuddleManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * Spawns all ambient weather particles around the player:
 * - Crisp raindrop splashes flush on solid blocks/slabs/paths & flat concentric ripples on water/puddles/cauldrons
 * - Sizzle/smoke on exposed lava, magma, and lit campfires (never ripples on lava or smoke on unlit campfires!)
 * - Hanging drips strictly beneath roof eaves (no solid-ceiling leaks!) & thick multi-layer leaf canopies
 * - Shimmering cascading eave water streams pouring off roof edges during heavy rain/storms
 * - Biome-tinted wind-blown tumbling leaves during gusty storms
 * - Bouncing icy hailstones during hailstorms (or high-altitude storms)
 * - Soft drifting ground mist during rain & rising evaporation steam afterward
 * - Glowing post-rain fireflies over damp grass and water at dusk/night
 * - Delicate cold-weather breath puffs and dripping water off wet entities/players
 */
public final class RainParticleSpawner {
    private static final Direction[] HORIZONTAL = {
        Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST
    };

    public static void tick(Minecraft mc, ClientLevel level, Player player) {
        if (mc.isPaused() || player.isUnderWater()
            || !level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return;
        }
        ParticleStatus status = mc.options.particles().get();
        if (status == ParticleStatus.MINIMAL) {
            return;
        }
        float statusMul = (status == ParticleStatus.DECREASED) ? 0.5F : 1.0F;
        float scale = RainClientConfig.QUALITY_PRESET.get().particleScale * statusMul;
        float rawIntensity = ClientWeatherState.getIntensity(1.0F);
        float rain = ClientWeatherState.getEffectiveRainIntensity(1.0F);
        float rawWetness = ClientWeatherState.getRawWetness(1.0F);
        float wetness = ClientWeatherState.getWetness(1.0F);

        RandomSource rand = level.random;
        BlockPos origin = player.blockPosition();
        float windX = ClientWeatherState.getWindX(1.0F);
        float windZ = ClientWeatherState.getWindZ(1.0F);
        float windSpd = ClientWeatherState.getWindSpeed(1.0F);
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos n = new BlockPos.MutableBlockPos();

        // 1. Raindrop impacts (gated on rawIntensity so impacts show across biome borders!)
        if (rawIntensity > 0.04F) {
            boolean customParticles = RainClientConfig.ENABLE_CUSTOM_PARTICLES.get();
            int impactCount = Math.round((8.0F + 28.0F * rawIntensity) * scale);
            int radius = 14;
            for (int i = 0; i < impactCount; i++) {
                int dx = rand.nextInt(radius * 2 + 1) - radius;
                int dz = rand.nextInt(radius * 2 + 1) - radius;
                if (dx * dx + dz * dz > radius * radius) continue;
                int x = origin.getX() + dx;
                int z = origin.getZ() + dz;
                if (!level.hasChunkAt(m.set(x, origin.getY(), z))) continue;
                int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                if (topY <= minY + 1 || topY >= maxY - 1 || Math.abs(topY - origin.getY()) > 14) continue;

                m.set(x, topY, z);
                if (level.getBiome(m).value().getPrecipitationAt(m) != Biome.Precipitation.RAIN) continue;

                double px = x + rand.nextDouble();
                double pz = z + rand.nextDouble();
                BlockState atTop = level.getBlockState(m);
                BlockState below = level.getBlockState(m.setY(topY - 1));
                FluidState fluidBelow = below.getFluidState();

                if (!customParticles) {
                    level.addParticle(ParticleTypes.RAIN, px, topY + 0.02, pz, 0, 0, 0);
                    continue;
                }

                // Hot surfaces first: lava & magma & lit campfires sizzle instead of splashing water ripples!
                if (fluidBelow.is(FluidTags.LAVA)) {
                    if (rand.nextFloat() < 0.30F) {
                        double sy = (topY - 1) + fluidBelow.getHeight(level, m) + 0.05;
                        level.addParticle(ParticleTypes.SMOKE, px, sy, pz, 0, 0.04, 0);
                        if (rand.nextInt(26) == 0 && RainClientConfig.ENABLE_CUSTOM_AUDIO.get()) {
                            float vol = 0.14F * RainClientConfig.AUDIO_VOLUME_MULTIPLIER.get().floatValue();
                            if (vol > 0.01F) {
                                level.playLocalSound(px, sy, pz, ModSounds.SIZZLE_RAIN.get(), SoundSource.BLOCKS, vol, 1.0F + rand.nextFloat() * 0.25F, false);
                            }
                        }
                    }
                    continue;
                }
                if (below.is(Blocks.MAGMA_BLOCK)
                    || (below.is(BlockTags.CAMPFIRES) && below.hasProperty(CampfireBlock.LIT) && below.getValue(CampfireBlock.LIT))) {
                    if (rand.nextFloat() < 0.42F) {
                        level.addParticle(ParticleTypes.SMOKE, px, topY - 0.12, pz, windX * 0.015, 0.045, windZ * 0.015);
                    }
                    continue;
                }

                if (atTop.is(ModBlocks.RAIN_PUDDLE.get())) {
                    double sy = topY + RainPuddleBlock.surfaceHeight(atTop) + 0.014;
                    level.addParticle(ModParticles.WATER_RIPPLE.get(), px, sy, pz, 0, 0, 0);
                    if (rand.nextFloat() < 0.40F) {
                        level.addParticle(ModParticles.RAIN_SPLASH.get(), px, sy, pz, windX * 0.02, 0.022, windZ * 0.02);
                    }
                } else if (atTop.is(ModBlocks.FLOOD_WATER.get())) {
                    double sy = topY + com.realisticrain.block.RainFloodBlock.surfaceHeight(atTop.getValue(com.realisticrain.block.RainFloodBlock.LEVEL)) + 0.015;
                    level.addParticle(ModParticles.WATER_RIPPLE.get(), px, sy, pz, 0, 0, 0);
                    if (rand.nextFloat() < 0.45F) {
                        level.addParticle(ModParticles.RAIN_SPLASH.get(), px, sy, pz, windX * 0.022, 0.024, windZ * 0.022);
                    }
                } else if (fluidBelow.is(FluidTags.WATER)) {
                    double sy = (topY - 1) + fluidBelow.getHeight(level, m) + 0.016;
                    level.addParticle(ModParticles.WATER_RIPPLE.get(), px, sy, pz, 0, 0, 0);
                    if (rand.nextFloat() < 0.28F) {
                        level.addParticle(ModParticles.RAIN_SPLASH.get(), px, sy, pz, windX * 0.018, 0.02, windZ * 0.018);
                    }
                } else if (below.is(Blocks.WATER_CAULDRON)) {
                    int lvl = below.getValue(LayeredCauldronBlock.LEVEL);
                    double sy = (topY - 1) + (6.0 + lvl * 3.0) / 16.0 + 0.012;
                    level.addParticle(ModParticles.WATER_RIPPLE.get(), x + 0.25 + rand.nextDouble() * 0.5, sy, z + 0.25 + rand.nextDouble() * 0.5, 0, 0, 0);
                } else if (!below.isAir()) {
                    VoxelShape shape = below.getShape(level, m);
                    double surfaceY = shape.isEmpty() ? topY : ((topY - 1) + shape.max(Direction.Axis.Y));
                    level.addParticle(ModParticles.RAIN_SPLASH.get(), px, surfaceY + 0.02, pz, windX * 0.022, 0.026, windZ * 0.022);
                }
            }
        }

        // 2. Roof eave drips (strictly edge-only for solid roofs, no leaks!), thick-canopy leaf drips, & eave streams
        if ((RainClientConfig.ENABLE_ROOF_DRIPS.get() || RainClientConfig.ENABLE_EAVE_STREAMS.get())
            && (rawIntensity > 0.06F || rawWetness > 0.14F)) {
            float dripDriver = Math.max(rawIntensity, rawWetness * 0.65F);
            int samples = Math.round((6.0F + 14.0F * dripDriver) * scale);
            boolean doStreams = RainClientConfig.ENABLE_EAVE_STREAMS.get() && rawIntensity >= 0.68F;
            boolean doDrips = RainClientConfig.ENABLE_ROOF_DRIPS.get();
            int radius = 12;

            for (int i = 0; i < samples; i++) {
                int x = origin.getX() + rand.nextInt(radius * 2 + 1) - radius;
                int z = origin.getZ() + rand.nextInt(radius * 2 + 1) - radius;
                if (!level.hasChunkAt(m.set(x, origin.getY(), z))) continue;
                int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                if (topY <= minY + 2 || topY >= maxY - 1) continue;
                if (topY < origin.getY() || topY > origin.getY() + 14) continue;

                m.set(x, topY, z);
                if (level.getBiome(m).value().getPrecipitationAt(m) != Biome.Precipitation.RAIN) continue;

                int roofY = topY - 1;
                BlockState roofState = level.getBlockState(m.set(x, roofY, z));
                if (roofState.isAir() || !roofState.getFluidState().isEmpty()) continue;

                boolean isLeaves = roofState.is(BlockTags.LEAVES);
                if (isLeaves) {
                    // Scan down through thick canopies (up to 8 blocks) to drip from the underside!
                    for (int step = 0; step < 8 && roofY - 1 > minY; step++) {
                        BlockState under = level.getBlockState(m.set(x, roofY - 1, z));
                        if (under.is(BlockTags.LEAVES)) {
                            roofY--;
                        } else {
                            break;
                        }
                    }
                    if (!level.getBlockState(m.set(x, roofY - 1, z)).isAir()) continue;
                    if (doDrips && rand.nextFloat() < 0.45F * dripDriver) {
                        level.addParticle(ModParticles.ROOF_DRIP.get(),
                            x + 0.1 + rand.nextDouble() * 0.8, roofY - 0.04, z + 0.1 + rand.nextDouble() * 0.8, 0, 0, 0);
                    }
                    continue;
                }

                // Solid roof / overhang: must have open air directly below AND be a true exposed edge
                if (!level.getBlockState(m.set(x, roofY - 1, z)).isAir()) continue;
                Direction openDir = null;
                int openSides = 0;
                for (Direction d : HORIZONTAL) {
                    n.set(x + d.getStepX(), roofY, z + d.getStepZ());
                    if (level.hasChunkAt(n) && level.getBlockState(n).isAir()) {
                        openSides++;
                        if (openDir == null || rand.nextBoolean()) {
                            openDir = d;
                        }
                    }
                }
                if (openSides == 0 || openDir == null) continue; // Zero drips leaking through solid ceilings!

                double edgeX = x + 0.5 + openDir.getStepX() * 0.44 + (openDir.getStepZ() != 0 ? (rand.nextDouble() - 0.5) * 0.72 : 0.0);
                double edgeZ = z + 0.5 + openDir.getStepZ() * 0.44 + (openDir.getStepX() != 0 ? (rand.nextDouble() - 0.5) * 0.72 : 0.0);
                double edgeY = roofY - 0.04;

                if (doStreams && rand.nextFloat() < (openSides >= 2 ? 0.55F : 0.30F) * rawIntensity) {
                    level.addParticle(ModParticles.EAVE_STREAM.get(), edgeX, edgeY, edgeZ, 0, 0, 0);
                } else if (doDrips && rand.nextFloat() < 0.68F * dripDriver) {
                    level.addParticle(ModParticles.ROOF_DRIP.get(), edgeX, edgeY, edgeZ, 0, 0, 0);
                }
            }
        }

        // 3. Wind-blown biome-tinted tumbling leaves torn from nearby canopies in gusty rain/storms
        if (RainClientConfig.ENABLE_WIND_LEAVES.get() && windSpd >= 0.40F && rawIntensity >= 0.25F) {
            int leafAttempts = Math.max(1, Math.round((2.0F + windSpd * 4.5F) * scale));
            for (int i = 0; i < leafAttempts; i++) {
                int x = origin.getX() + rand.nextInt(25) - 12;
                int z = origin.getZ() + rand.nextInt(25) - 12;
                if (!level.hasChunkAt(m.set(x, origin.getY(), z))) continue;
                int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                if (topY <= minY + 1 || topY >= maxY - 1 || Math.abs(topY - origin.getY()) > 12) continue;
                BlockState top = level.getBlockState(m.set(x, topY - 1, z));
                if (top.is(BlockTags.LEAVES) && rand.nextFloat() < 0.42F) {
                    level.addParticle(ModParticles.WIND_LEAF.get(),
                        x + rand.nextDouble(), topY - 0.3 - rand.nextDouble() * 1.2, z + rand.nextDouble(),
                        0, 0, 0);
                }
            }
        }

        // 4. Bouncing icy hailstones during HAIL storms (or intense high-altitude storms above Y=140)
        boolean hailActive = ClientWeatherState.getStage().hasHail()
            || (ClientWeatherState.getStage().isStormy() && origin.getY() > 140);
        if (RainClientConfig.ENABLE_HAIL.get() && hailActive && rawIntensity > 0.35F) {
            int hailCount = Math.round((ClientWeatherState.getStage().hasHail() ? 18.0F : 7.0F) * rawIntensity * scale);
            for (int i = 0; i < hailCount; i++) {
                double hx = player.getX() + (rand.nextDouble() - 0.5) * 26.0 - windX * 4.5;
                double hz = player.getZ() + (rand.nextDouble() - 0.5) * 26.0 - windZ * 4.5;
                double hy = player.getY() + 10.0 + rand.nextDouble() * 8.0;
                int ix = Mth.floor(hx), iz = Mth.floor(hz);
                if (!level.hasChunkAt(m.set(ix, Mth.floor(hy), iz))) continue;
                if (Mth.floor(hy) < level.getHeight(Heightmap.Types.MOTION_BLOCKING, ix, iz)) continue;
                if (level.getBiome(m).value().getPrecipitationAt(m) == Biome.Precipitation.NONE) continue;
                level.addParticle(ModParticles.HAIL.get(), hx, hy, hz,
                    windX * 0.24 + (rand.nextDouble() - 0.5) * 0.04,
                    -0.78 - rand.nextDouble() * 0.28,
                    windZ * 0.24 + (rand.nextDouble() - 0.5) * 0.04);
            }
        }

        // 5. Soft drifting low ground mist during rain & rising evaporation haze when drying
        if (RainClientConfig.ENABLE_GROUND_MIST.get() && (rain > 0.28F || wetness > 0.24F)) {
            float mistDriver = rain > 0.28F ? rain * 0.85F : wetness * 0.55F;
            if (rand.nextFloat() < mistDriver * 0.45F * scale) {
                int x = origin.getX() + rand.nextInt(33) - 16;
                int z = origin.getZ() + rand.nextInt(33) - 16;
                if (level.hasChunkAt(m.set(x, origin.getY(), z))) {
                    int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                    if (topY > minY + 1 && Math.abs(topY - origin.getY()) <= 10) {
                        m.set(x, topY, z);
                        if (PuddleManager.isExposedToRain(level, m)
                            && level.getBiome(m).value().getPrecipitationAt(m) == Biome.Precipitation.RAIN) {
                            double rise = rain > 0.28F ? 0.004 : 0.014;
                            level.addParticle(ModParticles.RAIN_MIST.get(),
                                x + rand.nextDouble(), topY + 0.35 + rand.nextDouble() * 0.8, z + rand.nextDouble(),
                                windX * 0.018, rise, windZ * 0.018);
                        }
                    }
                }
            }
        }

        // 6. Glowing warm fireflies drifting over damp grass/puddles at dusk & night after rain clears
        float sunY = Mth.cos(level.getSunAngle(1.0F));
        if (RainClientConfig.ENABLE_FIREFLIES.get() && sunY < -0.02F && rain < 0.08F
            && wetness >= 0.22F && ShelterAnalyzer.getSurfaceProximity() > 0.35F
            && ClientWeatherState.getBiomeTemperature() >= 0.35F) {
            if (rand.nextFloat() < 0.42F * scale * Mth.clamp(wetness * 1.4F, 0.0F, 1.0F)) {
                int x = origin.getX() + rand.nextInt(33) - 16;
                int z = origin.getZ() + rand.nextInt(33) - 16;
                if (level.hasChunkAt(m.set(x, origin.getY(), z))) {
                    int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                    if (topY > minY + 1 && Math.abs(topY - origin.getY()) <= 10) {
                        BlockState below = level.getBlockState(m.set(x, topY - 1, z));
                        BlockState at = level.getBlockState(m.set(x, topY, z));
                        if (below.is(Blocks.GRASS_BLOCK) || below.is(BlockTags.DIRT) || below.is(BlockTags.LEAVES)
                            || at.is(ModBlocks.RAIN_PUDDLE.get()) || below.getFluidState().is(FluidTags.WATER)) {
                            level.addParticle(ModParticles.FIREFLY.get(),
                                x + rand.nextDouble(), topY + 0.6 + rand.nextDouble() * 2.2, z + rand.nextDouble(),
                                0, 0, 0);
                        }
                    }
                }
            }
        }

        // 7. Delicate cold breath puffs in freezing/chilly biomes during rain/snow (or high peaks)
        boolean coldAir = ClientWeatherState.getBiomeTemperature() <= 0.28F || origin.getY() > 130;
        if (RainClientConfig.ENABLE_COLD_BREATH.get() && coldAir && ShelterAnalyzer.getSurfaceProximity() > 0.35F
            && (rawIntensity > 0.10F || wetness > 0.20F) && !player.isSpectator()) {
            long phase = level.getGameTime() % 64L;
            if ((phase == 0L || phase == 3L) && rand.nextFloat() < 0.72F) {
                Vec3 look = player.getLookAngle();
                double fwd = mc.options.getCameraType().isFirstPerson() ? 0.78 : 0.36;
                double bx = player.getX() + look.x * fwd;
                double by = player.getEyeY() - 0.24 + look.y * fwd * 0.45;
                double bz = player.getZ() + look.z * fwd;
                level.addParticle(ParticleTypes.CLOUD, bx, by, bz,
                    look.x * 0.022 + windX * 0.008, 0.009, look.z * 0.022 + windZ * 0.008);
            }
        }

        // 8. Fine drips off wet player & nearby mobs when sheltering indoors (and steam near fire!)
        if (RainClientConfig.ENABLE_ENTITY_DRIPS.get()) {
            float pw = ClientWeatherState.getPlayerWetness();
            if (pw > 0.14F && !player.isSpectator() && !ShelterAnalyzer.isDirectlyUnderSky() && rand.nextFloat() < pw * 0.42F) {
                float w = player.getBbWidth() * 0.55F;
                float h = player.getBbHeight();
                boolean fp = mc.options.getCameraType().isFirstPerson();
                double ang = rand.nextDouble() * Math.PI * 2.0;
                double r = fp ? (w * (0.75 + rand.nextDouble() * 0.45)) : (rand.nextDouble() * w);
                double dy = fp ? (h * (0.14 + rand.nextDouble() * 0.42)) : (h * (0.20 + rand.nextDouble() * 0.65));
                if (ShelterAnalyzer.isNearHeat() && rand.nextFloat() < 0.35F) {
                    level.addParticle(ParticleTypes.CLOUD,
                        player.getX() + Math.cos(ang) * r, player.getY() + dy, player.getZ() + Math.sin(ang) * r,
                        0, 0.018, 0);
                } else {
                    level.addParticle(ModParticles.SPRAY_DROP.get(),
                        player.getX() + Math.cos(ang) * r, player.getY() + dy, player.getZ() + Math.sin(ang) * r,
                        (rand.nextDouble() - 0.5) * 0.015, -0.04, (rand.nextDouble() - 0.5) * 0.015);
                }
            }

            if ((rain > 0.15F || wetness > 0.30F) && (level.getGameTime() % 6L == 0L)) {
                AABB box = player.getBoundingBox().inflate(10.0);
                List<LivingEntity> mobs = level.getEntitiesOfClass(LivingEntity.class, box,
                    e -> e != player && !e.isUnderWater() && !e.isSpectator());
                for (LivingEntity mob : mobs) {
                    BlockPos mp = mob.blockPosition();
                    if (!level.hasChunkAt(mp)) continue;
                    boolean mobExposed = PuddleManager.isExposedToRain(level, mp.above())
                        || level.getBrightness(net.minecraft.world.level.LightLayer.SKY, mp.above()) >= 11;
                    if (!mobExposed) continue;
                    if (rand.nextFloat() < 0.30F * scale) {
                        double mx = mob.getX() + (rand.nextDouble() - 0.5) * mob.getBbWidth();
                        double my = mob.getY() + mob.getBbHeight() * (0.25 + rand.nextDouble() * 0.55);
                        double mz = mob.getZ() + (rand.nextDouble() - 0.5) * mob.getBbWidth();
                        level.addParticle(ModParticles.SPRAY_DROP.get(), mx, my, mz, 0, -0.05, 0);
                    }
                }
            }
        }
    }

    private RainParticleSpawner() {}
}
