package com.realisticrain.weather;

import com.realisticrain.block.ModBlocks;
import com.realisticrain.block.RainPuddleBlock;
import com.realisticrain.config.RainCommonConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.Map;

public final class PuddleManager {
    private static final Direction[] HORIZONTAL = {
        Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST
    };

    private static final Map<String, ChunkCountEntry> CHUNK_COUNTS = new HashMap<>();

    private record ChunkCountEntry(int count, long gameTime) {}

    /**
     * Checks whether a block position is genuinely exposed to falling rain.
     * Unlike Level.canSeeSky(), MOTION_BLOCKING properly counts glass roofs, slabs, stairs, trapdoors, and leaves as cover.
     */
    public static boolean isExposedToRain(LevelReader level, BlockPos pos) {
        return pos.getY() >= level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
    }

    public static void tickForPlayer(ServerLevel level, ServerPlayer player, WeatherSavedData data) {
        if (!RainCommonConfig.ENABLE_PUDDLES.get()) {
            return;
        }
        boolean activelyRaining = data.getIntensity() > 0.14F && level.getLevelData().isRaining();

        // When completely dry and clear, only run a tiny lazy cleanup pass to keep dry-day CPU near zero
        if (!activelyRaining && data.getWetness() <= 0.01F && (level.getGameTime() % 10L) != 0L) {
            return;
        }

        int radius = RainCommonConfig.PUDDLE_SPAWN_RADIUS.get();
        int attempts = RainCommonConfig.PUDDLE_ATTEMPTS_PER_TICK.get();
        RandomSource rand = level.random;
        BlockPos origin = player.blockPosition();

        float formSpeed = RainCommonConfig.PUDDLE_FORMATION_SPEED.get().floatValue() * data.getStage().puddleRate;
        float evapSpeed = RainCommonConfig.PUDDLE_EVAPORATION_SPEED.get().floatValue();
        int totalAttempts = activelyRaining ? attempts : Math.max(2, attempts - 1);
        BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();

        for (int i = 0; i < totalAttempts; i++) {
            double angle = rand.nextDouble() * Math.PI * 2.0;
            double dist = Math.sqrt(rand.nextDouble()) * radius;
            int x = origin.getX() + (int) Math.round(Math.cos(angle) * dist);
            int z = origin.getZ() + (int) Math.round(Math.sin(angle) * dist);
            if (!level.isLoaded(check.set(x, origin.getY(), z))) {
                continue;
            }

            int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (topY <= level.getMinBuildHeight() + 1 || topY >= level.getMaxBuildHeight() - 1) {
                continue;
            }
            BlockPos pos = new BlockPos(x, topY, z);
            BlockState current = level.getBlockState(pos);

            if (!current.is(ModBlocks.RAIN_PUDDLE.get()) && level.getBlockState(pos.below()).is(ModBlocks.RAIN_PUDDLE.get())) {
                pos = pos.below();
                current = level.getBlockState(pos);
            }

            boolean exposed = isExposedToRain(level, pos);
            Biome biome = level.getBiome(pos).value();
            boolean rainAllowed = activelyRaining && exposed && biome.getPrecipitationAt(pos) == Biome.Precipitation.RAIN;

            if (current.is(ModBlocks.RAIN_PUDDLE.get())) {
                updateExistingPuddle(level, pos, current, rainAllowed, data, formSpeed, evapSpeed, rand);
            } else if (rainAllowed && current.isAir()) {
                tryFormNewPuddle(level, pos, formSpeed, rand);
            }
        }
    }

    private static void tryFormNewPuddle(ServerLevel level, BlockPos pos, float formSpeed, RandomSource rand) {
        BlockPos belowPos = pos.below();
        BlockState below = level.getBlockState(belowPos);
        if (!below.isFaceSturdy(level, belowPos, Direction.UP) || !below.getFluidState().isEmpty()) {
            return;
        }
        float retention = surfaceRetention(below);
        if (retention <= 0.0F) {
            return;
        }
        if (hasHeatSourceNearby(level, pos) || hasSpongeNearby(level, pos)) {
            return;
        }

        int higherWalls = 0;
        int puddleNeighbors = 0;
        for (Direction dir : HORIZONTAL) {
            BlockPos np = pos.relative(dir);
            if (!level.isLoaded(np)) continue;
            BlockState ns = level.getBlockState(np);
            if (ns.is(ModBlocks.RAIN_PUDDLE.get())) {
                puddleNeighbors++;
            } else if (ns.isFaceSturdy(level, np, dir.getOpposite())) {
                higherWalls++;
            }
        }

        float chance = 0.095F * formSpeed * retention;
        if (higherWalls > 0) {
            chance *= (1.0F + higherWalls * 0.72F);
        }
        if (puddleNeighbors > 0) {
            chance *= (1.0F + puddleNeighbors * 1.18F);
        }

        if (rand.nextFloat() >= Math.min(0.88F, chance)) {
            return;
        }

        ChunkPos cp = new ChunkPos(pos);
        if (getChunkPuddleCount(level, cp) >= RainCommonConfig.MAX_PUDDLES_PER_CHUNK.get()) {
            return;
        }

        BlockState puddle = RainPuddleBlock.withConnections(level, pos, ModBlocks.RAIN_PUDDLE.get().defaultBlockState());
        level.setBlock(pos, puddle, Block.UPDATE_ALL);
        adjustChunkCount(level, cp, 1);
    }

    private static void updateExistingPuddle(ServerLevel level, BlockPos pos, BlockState state,
                                             boolean rainAllowed, WeatherSavedData data,
                                             float formSpeed, float evapSpeed, RandomSource rand) {
        int lvl = state.getValue(RainPuddleBlock.LEVEL);
        boolean warm = hasHeatSourceNearby(level, pos);
        if (warm || hasSpongeNearby(level, pos) || !rainAllowed) {
            float chance = warm ? 0.55F : (level.isDay() ? 0.14F : 0.075F);
            chance *= evapSpeed;
            if (rand.nextFloat() < Math.min(0.95F, chance)) {
                shrinkOrRemove(level, pos, state, lvl);
            }
            return;
        }

        BlockState below = level.getBlockState(pos.below());
        float retention = surfaceRetention(below);
        int higherWalls = 0;
        int puddleNeighbors = 0;
        for (Direction dir : HORIZONTAL) {
            BlockPos np = pos.relative(dir);
            if (!level.isLoaded(np)) continue;
            BlockState ns = level.getBlockState(np);
            if (ns.is(ModBlocks.RAIN_PUDDLE.get())) {
                puddleNeighbors++;
            } else if (ns.isFaceSturdy(level, np, dir.getOpposite())) {
                higherWalls++;
            }
        }

        int maxDesired = (higherWalls >= 2 || (retention >= 1.2F && puddleNeighbors >= 2)) ? 4
            : (retention >= 0.85F ? 3 : 2);

        if (lvl < maxDesired) {
            float growChance = 0.06F * formSpeed * retention * (1.0F + higherWalls * 0.45F);
            if (rand.nextFloat() < Math.min(0.75F, growChance)) {
                level.setBlock(pos, state.setValue(RainPuddleBlock.LEVEL, lvl + 1), Block.UPDATE_ALL);
            }
        } else if (lvl >= 3 && RainCommonConfig.PUDDLE_RUNOFF.get() && rand.nextFloat() < 0.065F * formSpeed) {
            // Safe slope runoff: validate surface, heat, sponge, loaded state, and chunk puddle cap
            Direction dir = HORIZONTAL[rand.nextInt(4)];
            BlockPos side = pos.relative(dir);
            if (level.isLoaded(side) && level.getBlockState(side).isAir()) {
                BlockPos lower = side.below();
                BlockPos lowerSupport = lower.below();
                BlockState lowerState = level.getBlockState(lower);
                BlockState supportState = level.getBlockState(lowerSupport);
                if (lowerState.isAir()
                    && isExposedToRain(level, lower)
                    && supportState.isFaceSturdy(level, lowerSupport, Direction.UP)
                    && supportState.getFluidState().isEmpty()
                    && surfaceRetention(supportState) > 0.0F
                    && !hasHeatSourceNearby(level, lower)
                    && !hasSpongeNearby(level, lower)) {
                    ChunkPos targetCp = new ChunkPos(lower);
                    if (getChunkPuddleCount(level, targetCp) < RainCommonConfig.MAX_PUDDLES_PER_CHUNK.get()) {
                        BlockState spilled = RainPuddleBlock.withConnections(level, lower, ModBlocks.RAIN_PUDDLE.get().defaultBlockState());
                        level.setBlock(lower, spilled, Block.UPDATE_ALL);
                        level.setBlock(pos, state.setValue(RainPuddleBlock.LEVEL, lvl - 1), Block.UPDATE_ALL);
                        adjustChunkCount(level, targetCp, 1);
                        return;
                    }
                }
            }
        }

        // Optional enclosed basin water-fill during intense prolonged storms
        if (lvl == 4 && higherWalls == 4 && data.getStage().isStormy()
            && RainCommonConfig.FILL_ENCLOSED_BASINS_WITH_WATER.get() && rand.nextFloat() < 0.008F) {
            level.setBlock(pos, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
            adjustChunkCount(level, new ChunkPos(pos), -1);
            return;
        }

        // Gradually soften plain dirt beneath deep puddles into mud during heavy rain/storms
        if (lvl == 4 && data.getIntensity() >= 0.80F && below.is(Blocks.DIRT)
            && RainCommonConfig.SOFTEN_DIRT_TO_MUD.get() && rand.nextFloat() < 0.0045F) {
            level.setBlock(pos.below(), Blocks.MUD.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    private static void shrinkOrRemove(ServerLevel level, BlockPos pos, BlockState state, int lvl) {
        if (lvl <= 1) {
            level.removeBlock(pos, false); // RainPuddleBlock.onRemove decrements chunk count
        } else {
            level.setBlock(pos, state.setValue(RainPuddleBlock.LEVEL, lvl - 1), Block.UPDATE_ALL);
        }
    }

    public static float surfaceRetention(BlockState state) {
        if (isHotOrAbsorbent(state)) {
            return 0.0F;
        }
        if (state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT_PATH) || state.is(Blocks.ICE)
            || state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE) || state.is(Blocks.FROSTED_ICE)
            || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW) || state.is(BlockTags.LEAVES)) {
            return 0.0F;
        }
        String id = state.getBlock().getDescriptionId();
        if (state.is(Blocks.COBBLESTONE) || state.is(Blocks.MOSSY_COBBLESTONE)
            || state.is(Blocks.STONE) || state.is(Blocks.SMOOTH_STONE) || state.is(Blocks.ANDESITE)
            || state.is(Blocks.GRANITE) || state.is(Blocks.DIORITE) || state.is(Blocks.DEEPSLATE)
            || state.is(Blocks.COBBLED_DEEPSLATE) || state.is(Blocks.BRICKS) || state.is(Blocks.PACKED_MUD)
            || state.is(Blocks.MUD_BRICKS) || state.is(Blocks.BLACKSTONE) || state.is(BlockTags.STONE_BRICKS)
            || state.is(BlockTags.TERRACOTTA) || state.is(BlockTags.IMPERMEABLE)
            || id.contains("concrete") || id.contains("polished")) {
            return 1.35F;
        }
        if (state.is(Blocks.MUD) || state.is(Blocks.CLAY)) {
            return 1.25F;
        }
        if (state.is(Blocks.GRASS_BLOCK) || state.is(BlockTags.DIRT) || state.is(Blocks.GRAVEL)
            || state.is(BlockTags.PLANKS) || state.is(BlockTags.LOGS)) {
            return 0.78F;
        }
        if (state.is(BlockTags.SAND) || state.is(Blocks.SOUL_SAND) || state.is(Blocks.SOUL_SOIL)) {
            return 0.14F;
        }
        return 0.65F;
    }

    public static boolean isHotOrAbsorbent(BlockState state) {
        if (state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.SPONGE) || state.is(Blocks.WET_SPONGE)
            || state.is(Blocks.LAVA) || state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)
            || state.is(BlockTags.WOOL) || state.is(Blocks.HAY_BLOCK)
            || state.is(Blocks.MOSS_BLOCK) || state.is(Blocks.GLOWSTONE)) {
            return true;
        }
        if (isThermalLitBlock(state)) {
            return true;
        }
        return state.is(BlockTags.CAMPFIRES) && state.hasProperty(CampfireBlock.LIT) && state.getValue(CampfireBlock.LIT);
    }

    private static boolean isThermalLitBlock(BlockState state) {
        if (!state.hasProperty(BlockStateProperties.LIT) || !state.getValue(BlockStateProperties.LIT)) {
            return false;
        }
        return !state.is(Blocks.REDSTONE_ORE) && !state.is(Blocks.DEEPSLATE_REDSTONE_ORE)
            && !state.is(Blocks.REDSTONE_TORCH) && !state.is(Blocks.REDSTONE_WALL_TORCH);
    }

    public static boolean hasHeatSourceNearby(LevelReader level, BlockPos pos) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int px = pos.getX(), py = pos.getY(), pz = pos.getZ();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx * dx + dz * dz > 4) continue;
                for (int dy = -1; dy <= 1; dy++) {
                    m.set(px + dx, py + dy, pz + dz);
                    if (!level.hasChunkAt(m)) continue;
                    BlockState s = level.getBlockState(m);
                    if (s.is(Blocks.LAVA) || s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE)
                        || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.TORCH) || s.is(Blocks.WALL_TORCH)
                        || s.is(Blocks.LANTERN) || s.is(Blocks.SOUL_LANTERN)
                        || isThermalLitBlock(s)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static boolean hasSpongeNearby(LevelReader level, BlockPos pos) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int px = pos.getX(), py = pos.getY(), pz = pos.getZ();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (dx * dx + dz * dz > 10) continue;
                m.set(px + dx, py - 1, pz + dz);
                if (!level.hasChunkAt(m)) continue;
                if (level.getBlockState(m).is(Blocks.SPONGE)) return true;
                if (level.getBlockState(m.setY(py)).is(Blocks.SPONGE)) return true;
            }
        }
        return false;
    }

    public static int countPuddlesNear(ServerLevel level, BlockPos center, int radius) {
        int count = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int x = center.getX() + dx;
                int z = center.getZ() + dz;
                if (!level.isLoaded(m.set(x, center.getY(), z))) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                m.set(x, y, z);
                if (level.getBlockState(m).is(ModBlocks.RAIN_PUDDLE.get())
                    || level.getBlockState(m.setY(y - 1)).is(ModBlocks.RAIN_PUDDLE.get())) {
                    count++;
                }
            }
        }
        return count;
    }

    public static int clearPuddles(ServerLevel level, BlockPos center, int radius) {
        int removed = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int x = center.getX() + dx;
                int z = center.getZ() + dz;
                if (!level.isLoaded(m.set(x, center.getY(), z))) continue;
                int topY = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                int minY = Math.max(level.getMinBuildHeight(), center.getY() - 24);
                int maxY = Math.min(level.getMaxBuildHeight() - 1, Math.max(topY + 2, center.getY() + 24));
                for (int y = minY; y <= maxY; y++) {
                    m.set(x, y, z);
                    if (level.getBlockState(m).is(ModBlocks.RAIN_PUDDLE.get())) {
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
        return level.dimension().location() + ":" + cp.toLong();
    }

    private static int getChunkPuddleCount(ServerLevel level, ChunkPos cp) {
        String key = chunkKey(level, cp);
        long now = level.getGameTime();
        ChunkCountEntry entry = CHUNK_COUNTS.get(key);
        if (entry != null && now - entry.gameTime < 200L) {
            return entry.count;
        }
        int count = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int bx = cp.getMinBlockX();
        int bz = cp.getMinBlockZ();
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx + dx, bz + dz);
                m.set(bx + dx, y, bz + dz);
                if (level.getBlockState(m).is(ModBlocks.RAIN_PUDDLE.get())
                    || level.getBlockState(m.setY(y - 1)).is(ModBlocks.RAIN_PUDDLE.get())) {
                    count++;
                }
            }
        }
        if (CHUNK_COUNTS.size() > 512) {
            CHUNK_COUNTS.clear();
        }
        CHUNK_COUNTS.put(key, new ChunkCountEntry(count, now));
        return count;
    }

    public static void adjustChunkCount(ServerLevel level, ChunkPos cp, int delta) {
        String key = chunkKey(level, cp);
        ChunkCountEntry entry = CHUNK_COUNTS.get(key);
        if (entry != null) {
            CHUNK_COUNTS.put(key, new ChunkCountEntry(Math.max(0, entry.count + delta), entry.gameTime));
        }
    }

    public static void clearCache() {
        CHUNK_COUNTS.clear();
    }

    private PuddleManager() {}
}
