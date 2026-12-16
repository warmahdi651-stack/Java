package com.realisticrain.weather;

import com.realisticrain.block.ModBlocks;
import com.realisticrain.block.RainFloodBlock;
import com.realisticrain.block.RainPuddleBlock;
import com.realisticrain.config.RainCommonConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.Map;

/**
 * Manages rare, dramatic, yet 100% build-safe temporary flash floods during prolonged severe storms.
 * Floodwater only fills exposed outdoor AIR or upgrades existing puddles, prefers low-lying basins,
 * valleys, and areas near rivers/water, caps block count per chunk, and recedes cleanly into puddles afterward.
 */
public final class FloodManager {
    private static final Direction[] HORIZONTAL = {
        Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST
    };

    private static final Map<String, ChunkCount> CHUNK_COUNTS = new HashMap<>();

    private record ChunkCount(int count, long gameTime) {}

    public static void tickDimension(ServerLevel level, WeatherSavedData data) {
        if (!RainCommonConfig.ENABLE_FLASH_FLOODS.get()) {
            if (data.getFloodTicks() > 0 || data.getFloodIntensity() > 0.0F) {
                data.setFloodTicks(0);
                data.setFloodIntensity(0.0F);
                data.setWasFlooding(false);
            }
            return;
        }

        RandomSource rand = level.random;
        boolean severeSoakedStorm = data.getStage().isStormy()
            && level.getLevelData().isRaining()
            && data.getIntensity() >= 0.85F
            && data.getWetness() >= 0.90F;

        if (data.getFloodTicks() > 0) {
            if (!level.getLevelData().isRaining() || data.getIntensity() < 0.35F) {
                // Rapidly wind down flood if rain stops
                data.setFloodTicks(Math.max(0, data.getFloodTicks() - 12));
            } else {
                data.setFloodTicks(data.getFloodTicks() - 1);
            }
        } else if (severeSoakedStorm) {
            int cd = data.getFloodCheckCooldown();
            if (cd <= 0) {
                data.setFloodCheckCooldown(200); // Check once every 10 seconds
                double chance = RainCommonConfig.FLOOD_CHANCE_PER_CHECK.get();
                if (chance > 0.0 && rand.nextDouble() < chance) {
                    startFlood(level, data, RainCommonConfig.FLOOD_DURATION_SECONDS.get() * 20);
                }
            } else {
                data.setFloodCheckCooldown(cd - 1);
            }
        }

        float target = data.getFloodTicks() > 0 ? 1.0F : 0.0F;
        float cur = data.getFloodIntensity();
        float rate = target > cur ? 0.0045F : 0.0055F;
        float next = Mth.approach(cur, target, rate);
        data.setFloodIntensity(next);

        boolean activeNow = data.getFloodTicks() > 0 && next > 0.08F;
        if (data.wasFlooding() && !activeNow && data.getFloodTicks() == 0) {
            data.setWasFlooding(false);
            if (RainCommonConfig.FLOOD_ANNOUNCE_WARNING.get()) {
                Component msg = Component.translatable("realisticrain.flood.receding").withStyle(ChatFormatting.AQUA);
                for (ServerPlayer p : level.players()) {
                    p.displayClientMessage(msg, true);
                }
            }
        }
    }

    public static void startFlood(ServerLevel level, WeatherSavedData data, int durationTicks) {
        data.setFloodTicks(Math.max(200, durationTicks));
        data.setFloodAngle(data.getWindAngle() + (level.random.nextFloat() - 0.5F) * 0.65F);
        data.setFloodIntensity(Math.max(data.getFloodIntensity(), 0.20F));
        if (!data.wasFlooding()) {
            data.setWasFlooding(true);
            if (RainCommonConfig.FLOOD_ANNOUNCE_WARNING.get()) {
                Component msg = Component.translatable("realisticrain.flood.warning").withStyle(ChatFormatting.GOLD);
                for (ServerPlayer p : level.players()) {
                    p.displayClientMessage(msg, true);
                }
            }
        }
    }

    public static void stopFlood(WeatherSavedData data) {
        data.setFloodTicks(0);
    }

    public static void tickForPlayer(ServerLevel level, ServerPlayer player, WeatherSavedData data) {
        if (!RainCommonConfig.ENABLE_FLASH_FLOODS.get()) {
            return;
        }
        float flood = data.getFloodIntensity();
        boolean rising = data.getFloodTicks() > 0 && flood > 0.05F && level.getLevelData().isRaining();

        // When no flood is active, run a very light lazy drain pass so stray flood blocks never linger
        if (!rising && flood <= 0.01F && (level.getGameTime() % 12L) != 0L) {
            return;
        }

        int radius = RainCommonConfig.FLOOD_RADIUS.get();
        int maxDepth = RainCommonConfig.FLOOD_MAX_DEPTH.get();
        int maxPerChunk = RainCommonConfig.FLOOD_MAX_BLOCKS_PER_CHUNK.get();
        int attempts = rising ? 10 : 8;
        int seaLevel = level.getSeaLevel();
        RandomSource rand = level.random;
        BlockPos origin = player.blockPosition();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

        for (int i = 0; i < attempts; i++) {
            double ang = rand.nextDouble() * Math.PI * 2.0;
            double dist = Math.sqrt(rand.nextDouble()) * radius;
            int x = origin.getX() + (int) Math.round(Math.cos(ang) * dist);
            int z = origin.getZ() + (int) Math.round(Math.sin(ang) * dist);
            if (!level.isLoaded(m.set(x, origin.getY(), z))) continue;

            int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (topY <= level.getMinBuildHeight() + 2 || topY >= level.getMaxBuildHeight() - 2) continue;

            BlockPos pos = new BlockPos(x, topY, z);
            BlockState state = level.getBlockState(pos);
            boolean exposed = PuddleManager.isExposedToRain(level, pos);
            Biome biome = level.getBiome(pos).value();
            boolean rainBiome = biome.getPrecipitationAt(pos) == Biome.Precipitation.RAIN;

            if (state.is(ModBlocks.FLOOD_WATER.get())) {
                int lvl = state.getValue(RainFloodBlock.LEVEL);
                boolean drain = !rising || !exposed || !rainBiome
                    || PuddleManager.hasSpongeNearby(level, pos) || PuddleManager.hasHeatSourceNearby(level, pos);
                if (drain) {
                    if (rand.nextFloat() < 0.42F) {
                        drainBlock(level, pos, state, lvl);
                    }
                    continue;
                }

                // Rise toward target depth based on flood intensity & terrain confinement
                int desired = Mth.clamp(Math.round(maxDepth * flood), 1, maxDepth);
                int walls = 0;
                int floodNeighbors = 0;
                for (Direction d : HORIZONTAL) {
                    BlockPos np = pos.relative(d);
                    if (!level.isLoaded(np)) continue;
                    BlockState ns = level.getBlockState(np);
                    if (ns.is(ModBlocks.FLOOD_WATER.get()) || ns.getFluidState().is(FluidTags.WATER)) {
                        floodNeighbors++;
                    } else if (ns.isFaceSturdy(level, np, d.getOpposite())) {
                        walls++;
                    }
                }
                if (walls >= 2) desired = Math.min(maxDepth, desired + 1);

                if (lvl < desired && rand.nextFloat() < 0.28F) {
                    level.setBlock(pos, state.setValue(RainFloodBlock.LEVEL, lvl + 1), Block.UPDATE_ALL);
                } else if (lvl >= 2 && rand.nextFloat() < 0.36F) {
                    // Spread into adjacent exposed low/flat air or puddle
                    Direction d = HORIZONTAL[rand.nextInt(4)];
                    trySpreadTo(level, pos.relative(d), Math.max(1, lvl - 1), maxPerChunk, seaLevel);
                    if (floodNeighbors >= 2 && lvl >= 4 && rand.nextFloat() < 0.35F) {
                        Direction d2 = HORIZONTAL[rand.nextInt(4)];
                        trySpreadTo(level, pos.relative(d2).below(), Math.max(1, lvl - 1), maxPerChunk, seaLevel);
                    }
                }
            } else if (rising && exposed && rainBiome
                && (state.isAir() || state.is(ModBlocks.RAIN_PUDDLE.get()))) {
                trySeedFlood(level, pos, state, seaLevel, maxPerChunk, flood, rand);
            }
        }
    }

    private static void trySeedFlood(ServerLevel level, BlockPos pos, BlockState current,
                                     int seaLevel, int maxPerChunk, float flood, RandomSource rand) {
        // Favor low-lying valleys, near sea level, or enclosed hollows (never floods mountain tips)
        if (pos.getY() > seaLevel + 28) {
            return;
        }
        BlockPos belowPos = pos.below();
        BlockState below = level.getBlockState(belowPos);
        if (!below.isFaceSturdy(level, belowPos, Direction.UP) || !below.getFluidState().isEmpty()) {
            return;
        }
        if (PuddleManager.isHotOrAbsorbent(below) || PuddleManager.hasSpongeNearby(level, pos) || PuddleManager.hasHeatSourceNearby(level, pos)) {
            return;
        }

        int walls = 0;
        int waterAdj = 0;
        for (Direction d : HORIZONTAL) {
            BlockPos np = pos.relative(d);
            if (!level.isLoaded(np)) continue;
            BlockState ns = level.getBlockState(np);
            if (ns.is(ModBlocks.FLOOD_WATER.get()) || ns.getFluidState().is(FluidTags.WATER)) {
                waterAdj++;
            } else if (ns.isFaceSturdy(level, np, d.getOpposite())) {
                walls++;
            }
        }

        float chance = 0.08F * flood;
        if (current.is(ModBlocks.RAIN_PUDDLE.get())) chance += 0.24F;
        if (waterAdj > 0) chance += 0.32F * waterAdj;
        if (walls > 0) chance += 0.16F * walls;
        if (pos.getY() <= seaLevel + 4) chance *= 1.45F;

        if (rand.nextFloat() >= Math.min(0.92F, chance)) {
            return;
        }

        ChunkPos cp = new ChunkPos(pos);
        if (getChunkFloodCount(level, cp) >= maxPerChunk) {
            return;
        }

        int startLvl = current.is(ModBlocks.RAIN_PUDDLE.get()) ? 2 : 1;
        level.setBlock(pos, ModBlocks.FLOOD_WATER.get().defaultBlockState().setValue(RainFloodBlock.LEVEL, startLvl), Block.UPDATE_ALL);
        adjustChunkCount(level, cp, 1);
    }

    private static void trySpreadTo(ServerLevel level, BlockPos target, int levelVal, int maxPerChunk, int seaLevel) {
        if (target.getY() > seaLevel + 30 || !level.isLoaded(target)) return;
        if (!PuddleManager.isExposedToRain(level, target)) return;
        BlockState cur = level.getBlockState(target);
        if (cur.is(ModBlocks.FLOOD_WATER.get())) {
            int existing = cur.getValue(RainFloodBlock.LEVEL);
            if (existing < levelVal) {
                level.setBlock(target, cur.setValue(RainFloodBlock.LEVEL, existing + 1), Block.UPDATE_ALL);
            }
            return;
        }
        if (!cur.isAir() && !cur.is(ModBlocks.RAIN_PUDDLE.get())) return;
        BlockPos below = target.below();
        BlockState bs = level.getBlockState(below);
        if (!bs.isFaceSturdy(level, below, Direction.UP) || !bs.getFluidState().isEmpty() || PuddleManager.isHotOrAbsorbent(bs)) {
            return;
        }
        if (PuddleManager.hasSpongeNearby(level, target) || PuddleManager.hasHeatSourceNearby(level, target)) return;

        ChunkPos cp = new ChunkPos(target);
        if (getChunkFloodCount(level, cp) >= maxPerChunk) return;

        level.setBlock(target, ModBlocks.FLOOD_WATER.get().defaultBlockState().setValue(RainFloodBlock.LEVEL, Mth.clamp(levelVal, 1, RainFloodBlock.MAX_LEVEL)), Block.UPDATE_ALL);
        adjustChunkCount(level, cp, 1);
    }

    private static void drainBlock(ServerLevel level, BlockPos pos, BlockState state, int lvl) {
        if (lvl <= 1) {
            if (RainCommonConfig.ENABLE_PUDDLES.get() && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
                BlockState puddle = RainPuddleBlock.withConnections(level, pos,
                    ModBlocks.RAIN_PUDDLE.get().defaultBlockState().setValue(RainPuddleBlock.LEVEL, 4));
                level.setBlock(pos, puddle, Block.UPDATE_ALL);
            } else {
                level.removeBlock(pos, false);
            }
        } else {
            level.setBlock(pos, state.setValue(RainFloodBlock.LEVEL, lvl - 1), Block.UPDATE_ALL);
        }
    }

    public static int clearFlood(ServerLevel level, BlockPos center, int radius) {
        int removed = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int x = center.getX() + dx;
                int z = center.getZ() + dz;
                if (!level.isLoaded(m.set(x, center.getY(), z))) continue;
                int topY = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                int minY = Math.max(level.getMinBuildHeight(), center.getY() - 28);
                int maxY = Math.min(level.getMaxBuildHeight() - 1, Math.max(topY + 2, center.getY() + 28));
                for (int y = minY; y <= maxY; y++) {
                    m.set(x, y, z);
                    if (level.getBlockState(m).is(ModBlocks.FLOOD_WATER.get())) {
                        level.removeBlock(m, false);
                        removed++;
                    }
                }
            }
        }
        CHUNK_COUNTS.clear();
        return removed;
    }

    private static String chunkKey(ServerLevel level, ChunkPos cp) {
        return level.dimension().location() + ":f:" + cp.toLong();
    }

    private static int getChunkFloodCount(ServerLevel level, ChunkPos cp) {
        String key = chunkKey(level, cp);
        long now = level.getGameTime();
        ChunkCount entry = CHUNK_COUNTS.get(key);
        if (entry != null && now - entry.gameTime < 120L) {
            return entry.count;
        }
        int count = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int bx = cp.getMinBlockX();
        int bz = cp.getMinBlockZ();
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx + dx, bz + dz);
                if (level.getBlockState(m.set(bx + dx, y, bz + dz)).is(ModBlocks.FLOOD_WATER.get())) {
                    count++;
                }
            }
        }
        if (CHUNK_COUNTS.size() > 512) CHUNK_COUNTS.clear();
        CHUNK_COUNTS.put(key, new ChunkCount(count, now));
        return count;
    }

    public static void adjustChunkCount(ServerLevel level, ChunkPos cp, int delta) {
        String key = chunkKey(level, cp);
        ChunkCount entry = CHUNK_COUNTS.get(key);
        if (entry != null) {
            CHUNK_COUNTS.put(key, new ChunkCount(Math.max(0, entry.count + delta), entry.gameTime));
        }
    }

    public static void clearCache() {
        CHUNK_COUNTS.clear();
    }

    private FloodManager() {}
}
