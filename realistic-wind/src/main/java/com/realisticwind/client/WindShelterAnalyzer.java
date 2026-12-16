package com.realisticwind.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Periodically samples the player's local environment every 6 ticks for realistic wind acoustics & particles:
 * - Sky exposure & surface proximity (silences wind deep underground)
 * - Upwind windbreak occlusion (standing behind a wall/cliff cuts wind & audio immediately)
 * - Doorway / window / narrow-gap whistling factor
 * - Surrounding foliage (broadleaf vs pine/spruce), tall grass/crops, wood/logs, sand, snow, and water
 */
public final class WindShelterAnalyzer {
    private static float exposure = 1.0F, targetExposure = 1.0F;
    private static float windExposure = 1.0F, targetWindExposure = 1.0F;
    private static float surfaceProximity = 1.0F, targetSurfaceProximity = 1.0F;
    private static float whistleFactor = 0.0F, targetWhistleFactor = 0.0F;

    private static float leaves = 0.0F, targetLeaves = 0.0F;
    private static float pine = 0.0F, targetPine = 0.0F;
    private static float grass = 0.0F, targetGrass = 0.0F;
    private static float wood = 0.0F, targetWood = 0.0F;
    private static float sand = 0.0F, targetSand = 0.0F;
    private static float snow = 0.0F, targetSnow = 0.0F;
    private static float water = 0.0F, targetWater = 0.0F;

    private static int tickCounter = 0;

    public static void tick(ClientLevel level, Player player) {
        exposure = Mth.lerp(0.08F, exposure, targetExposure);
        windExposure = Mth.lerp(0.09F, windExposure, targetWindExposure);
        surfaceProximity = Mth.lerp(0.06F, surfaceProximity, targetSurfaceProximity);
        whistleFactor = Mth.lerp(0.07F, whistleFactor, targetWhistleFactor);

        leaves = Mth.lerp(0.06F, leaves, targetLeaves);
        pine = Mth.lerp(0.06F, pine, targetPine);
        grass = Mth.lerp(0.06F, grass, targetGrass);
        wood = Mth.lerp(0.06F, wood, targetWood);
        sand = Mth.lerp(0.06F, sand, targetSand);
        snow = Mth.lerp(0.06F, snow, targetSnow);
        water = Mth.lerp(0.06F, water, targetWater);

        if ((tickCounter++ % 6) != 0) {
            return;
        }
        BlockPos eye = BlockPos.containing(player.getX(), player.getEyeY(), player.getZ());
        if (!level.hasChunkAt(eye)) return;

        // 1. Sky exposure & surface proximity
        int topHere = level.getHeight(Heightmap.Types.MOTION_BLOCKING, eye.getX(), eye.getZ());
        int depth = Math.max(0, topHere - eye.getY());
        targetSurfaceProximity = Mth.clamp(1.0F - (depth - 3.0F) / 14.0F, 0.0F, 1.0F);

        int openCols = 0;
        int totalCols = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -4; dx <= 4; dx += 2) {
            for (int dz = -4; dz <= 4; dz += 2) {
                m.set(eye.getX() + dx, eye.getY(), eye.getZ() + dz);
                if (!level.hasChunkAt(m)) continue;
                totalCols++;
                int t = level.getHeight(Heightmap.Types.MOTION_BLOCKING, m.getX(), m.getZ());
                if (t <= eye.getY() + 1) {
                    openCols++;
                }
            }
        }
        targetExposure = totalCols > 0 ? openCols / (float) totalCols : 1.0F;

        // 2. Upwind windbreak ray-march (10 blocks upwind)
        float dirX = ClientWindState.getDirX(1.0F);
        float dirZ = ClientWindState.getDirZ(1.0F);
        float blocked = 0.0F;
        for (int step = 1; step <= 10; step++) {
            int ux = Mth.floor(player.getX() - dirX * step);
            int uz = Mth.floor(player.getZ() - dirZ * step);
            m.set(ux, eye.getY(), uz);
            if (!level.hasChunkAt(m)) break;
            BlockState s = level.getBlockState(m);
            if (s.isSolidRender(level, m)) {
                blocked += (11 - step) * 0.14F;
                if (blocked >= 1.0F) break;
            } else if (s.is(BlockTags.LEAVES)) {
                blocked += 0.06F;
            }
        }
        float upwindClear = Mth.clamp(1.0F - blocked, 0.0F, 1.0F);
        targetWindExposure = Mth.clamp((0.25F * targetExposure + 0.75F * upwindClear) * targetSurfaceProximity
            * (targetExposure < 0.08F ? 0.18F : 1.0F), 0.0F, 1.0F);

        // 3. Aperture / doorway / narrow gap detection for wind whistling
        int gapHits = 0;
        for (int dx = -5; dx <= 5; dx += 2) {
            for (int dz = -5; dz <= 5; dz += 2) {
                for (int dy = 0; dy <= 1; dy++) {
                    m.set(eye.getX() + dx, eye.getY() + dy, eye.getZ() + dz);
                    if (!level.hasChunkAt(m)) continue;
                    BlockState s = level.getBlockState(m);
                    if (s.isAir() || s.is(BlockTags.DOORS) || s.is(BlockTags.TRAPDOORS) || s.is(BlockTags.FENCE_GATES) || s.is(Blocks.IRON_BARS)) {
                        boolean nsPinch = isSolid(level, m.relative(Direction.NORTH)) && isSolid(level, m.relative(Direction.SOUTH));
                        boolean ewPinch = isSolid(level, m.relative(Direction.EAST)) && isSolid(level, m.relative(Direction.WEST));
                        if ((nsPinch && !ewPinch) || (ewPinch && !nsPinch)) {
                            gapHits++;
                        }
                    }
                }
            }
        }
        // Whistling is strongest near partially sheltered thresholds (indoors/doorways/ravines), not wide-open plains
        float sheltered = Mth.clamp(1.0F - targetExposure * 0.65F, 0.2F, 1.0F);
        targetWhistleFactor = Mth.clamp(gapHits / 6.0F, 0.0F, 1.0F) * sheltered * targetSurfaceProximity;

        // 4. Local biome & surface material scan for layered ambient sound
        int leafCnt = 0, pineCnt = 0, grassCnt = 0, woodCnt = 0, sandCnt = 0, snowCnt = 0, waterCnt = 0;
        for (int dx = -8; dx <= 8; dx += 2) {
            for (int dz = -8; dz <= 8; dz += 2) {
                m.set(eye.getX() + dx, eye.getY(), eye.getZ() + dz);
                if (!level.hasChunkAt(m)) continue;
                for (int dy = -2; dy <= 6; dy += 2) {
                    m.setY(eye.getY() + dy);
                    BlockState s = level.getBlockState(m);
                    if (s.isAir()) continue;
                    if (s.is(Blocks.SPRUCE_LEAVES)) {
                        pineCnt++;
                    } else if (s.is(BlockTags.LEAVES)) {
                        leafCnt++;
                    } else if (s.is(Blocks.GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN)
                        || s.is(Blocks.LARGE_FERN) || s.is(BlockTags.CROPS) || s.is(BlockTags.FLOWERS)) {
                        grassCnt++;
                    } else if (s.is(BlockTags.LOGS) || s.is(BlockTags.PLANKS)) {
                        woodCnt++;
                    } else if (s.is(BlockTags.SAND) || s.is(BlockTags.TERRACOTTA)) {
                        sandCnt++;
                    } else if (s.is(BlockTags.SNOW) || s.is(BlockTags.ICE)) {
                        snowCnt++;
                    } else if (s.getFluidState().is(FluidTags.WATER)) {
                        waterCnt++;
                    }
                }
            }
        }
        Biome biome = level.getBiome(eye).value();
        boolean coldBiome = biome.getPrecipitationAt(eye) == Biome.Precipitation.SNOW;

        targetLeaves = Mth.clamp(leafCnt / 18.0F, 0.0F, 1.0F);
        targetPine = Mth.clamp(pineCnt / 16.0F, 0.0F, 1.0F);
        targetGrass = Mth.clamp(grassCnt / 10.0F, 0.0F, 1.0F);
        targetWood = Mth.clamp(woodCnt / 18.0F, 0.0F, 1.0F);
        targetSand = Mth.clamp(sandCnt / 14.0F, 0.0F, 1.0F);
        targetSnow = Mth.clamp((snowCnt / 12.0F) + (coldBiome ? 0.35F : 0.0F), 0.0F, 1.0F);
        targetWater = Mth.clamp(waterCnt / 14.0F, 0.0F, 1.0F);
    }

    private static boolean isSolid(ClientLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBlockState(pos).isSolidRender(level, pos);
    }

    public static void reset() {
        exposure = targetExposure = 1.0F;
        windExposure = targetWindExposure = 1.0F;
        surfaceProximity = targetSurfaceProximity = 1.0F;
        whistleFactor = targetWhistleFactor = 0.0F;
        leaves = targetLeaves = pine = targetPine = grass = targetGrass = 0.0F;
        wood = targetWood = sand = targetSand = snow = targetSnow = water = targetWater = 0.0F;
        tickCounter = 0;
    }

    public static float getExposure() { return exposure; }
    public static float getWindExposure() { return windExposure; }
    public static float getSurfaceProximity() { return surfaceProximity; }
    public static float getWhistleFactor() { return whistleFactor; }
    public static float getLeaves() { return leaves; }
    public static float getPine() { return pine; }
    public static float getGrass() { return grass; }
    public static float getWood() { return wood; }
    public static float getSand() { return sand; }
    public static float getSnow() { return snow; }
    public static float getWater() { return water; }

    private WindShelterAnalyzer() {}
}
