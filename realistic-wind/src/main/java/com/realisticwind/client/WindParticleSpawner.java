package com.realisticwind.client;

import com.realisticwind.config.WindClientConfig;
import com.realisticwind.particle.ModParticles;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Spawns rich, world-grounded wind particles around the player:
 * - Biome-tinted leaves shaking free from real outdoor tree canopies
 * - Pink cherry petals from cherry leaves
 * - Golden pollen motes drifting over flowers & grassy plains on calm/breezy days
 * - Swirling sand grains skimming windy deserts & badlands
 * - Horizontal snowdrifts in snowy biomes
 * - White sea spray whipped off open water in strong winds
 * - Extra angled smoke puffs from outdoor campfires & flicker sparks from exposed torches
 */
public final class WindParticleSpawner {

    public static void tick(ClientLevel level, Player player) {
        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return;
        }
        if (WindShelterAnalyzer.getSurfaceProximity() <= 0.15F) {
            return;
        }
        float spd = ClientWindState.getEffectiveSpeed(1.0F);
        float dx = ClientWindState.getDirX(1.0F);
        float dz = ClientWindState.getDirZ(1.0F);
        float density = Mth.clamp(WindClientConfig.PARTICLE_DENSITY.get().floatValue(), 0.2F, 2.5F);
        RandomSource rand = level.random;
        BlockPos origin = player.blockPosition();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

        if (WindClientConfig.ENABLE_PARTICLES.get()) {
            // 1. Blowing leaves & cherry petals from actual exposed tree canopies
            if (spd >= 0.18F) {
                int leafTries = Mth.clamp(Math.round((4 + spd * 14) * density), 3, 40);
                for (int i = 0; i < leafTries; i++) {
                    int x = origin.getX() + rand.nextInt(33) - 16 - Math.round(dx * 5.0F);
                    int z = origin.getZ() + rand.nextInt(33) - 16 - Math.round(dz * 5.0F);
                    int y = origin.getY() + rand.nextInt(15) - 1;
                    m.set(x, y, z);
                    if (!level.hasChunkAt(m)) continue;
                    BlockState s = level.getBlockState(m);
                    if (!s.is(BlockTags.LEAVES)) continue;
                    if (!level.getBlockState(m.below()).isAir() && !level.getBlockState(m.east()).isAir()) continue;
                    if (rand.nextFloat() > Mth.clamp((spd - 0.12F) * 0.52F, 0.08F, 0.72F)) continue;

                    double px = x + rand.nextDouble();
                    double py = y - 0.05;
                    double pz = z + rand.nextDouble();
                    if (s.is(Blocks.CHERRY_LEAVES)) {
                        level.addParticle(ModParticles.CHERRY_PETAL.get(), px, py, pz, dx * 0.08, -0.01, dz * 0.08);
                    } else {
                        int col = BiomeColors.getAverageFoliageColor(level, m);
                        if (s.is(Blocks.SPRUCE_LEAVES)) col = 0x567D52;
                        else if (s.is(Blocks.BIRCH_LEAVES)) col = 0x89AB61;
                        float r = ((col >> 16) & 0xFF) / 255.0F;
                        float g = ((col >> 8) & 0xFF) / 255.0F;
                        float b = (col & 0xFF) / 255.0F;
                        level.addParticle(ModParticles.BLOWN_LEAF.get(), px, py, pz, r, g, b);
                    }
                }
            }

            // 2. Golden sunlit pollen motes on dry calm/breezy daytime near grass/flowers
            boolean daytimeDry = level.isDay() && !level.isRaining() && spd >= 0.06F && spd <= 0.78F;
            if (daytimeDry && WindShelterAnalyzer.getGrass() > 0.15F) {
                int pollenTries = Mth.clamp(Math.round(3 * density), 1, 8);
                for (int i = 0; i < pollenTries; i++) {
                    double px = player.getX() + (rand.nextDouble() - 0.5) * 24.0;
                    double pz = player.getZ() + (rand.nextDouble() - 0.5) * 24.0;
                    int ix = Mth.floor(px), iz = Mth.floor(pz);
                    if (!level.hasChunkAt(m.set(ix, origin.getY(), iz))) continue;
                    int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, ix, iz);
                    if (Math.abs(topY - origin.getY()) > 10) continue;
                    level.addParticle(ModParticles.POLLEN_MOTE.get(), px, topY + 0.5 + rand.nextDouble() * 3.0, pz, 0, 0, 0);
                }
            }

            // 3. Swirling sand grains in windy deserts & badlands
            if (spd >= 0.44F && WindShelterAnalyzer.getSand() > 0.25F) {
                int count = Mth.clamp(Math.round((spd - 0.35F) * 18 * WindShelterAnalyzer.getSand() * density), 2, 34);
                for (int i = 0; i < count; i++) {
                    double px = player.getX() + (rand.nextDouble() - 0.5) * 28.0 - dx * 6.0;
                    double pz = player.getZ() + (rand.nextDouble() - 0.5) * 28.0 - dz * 6.0;
                    int ix = Mth.floor(px), iz = Mth.floor(pz);
                    if (!level.hasChunkAt(m.set(ix, origin.getY(), iz))) continue;
                    int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, ix, iz);
                    if (Math.abs(topY - origin.getY()) > 12) continue;
                    BlockState ground = level.getBlockState(m.set(ix, topY - 1, iz));
                    if (!ground.is(BlockTags.SAND) && !ground.is(BlockTags.TERRACOTTA)) continue;
                    level.addParticle(ModParticles.SAND_GRAIN.get(),
                        px, topY + 0.12 + rand.nextDouble() * (1.2 + spd * 2.2), pz,
                        dx * spd * 0.28, 0.015 + rand.nextDouble() * 0.03, dz * spd * 0.28);
                }
            }

            // 4. Horizontal snowdrifts in windy snowy biomes
            if (spd >= 0.36F && WindShelterAnalyzer.getSnow() > 0.25F) {
                int count = Mth.clamp(Math.round((spd - 0.28F) * 16 * WindShelterAnalyzer.getSnow() * density), 2, 30);
                for (int i = 0; i < count; i++) {
                    double px = player.getX() + (rand.nextDouble() - 0.5) * 28.0 - dx * 6.0;
                    double pz = player.getZ() + (rand.nextDouble() - 0.5) * 28.0 - dz * 6.0;
                    int ix = Mth.floor(px), iz = Mth.floor(pz);
                    if (!level.hasChunkAt(m.set(ix, origin.getY(), iz))) continue;
                    int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, ix, iz);
                    if (Math.abs(topY - origin.getY()) > 14) continue;
                    level.addParticle(ModParticles.SNOW_DRIFT.get(),
                        px, topY + 0.2 + rand.nextDouble() * (2.5 + spd * 3.0), pz,
                        dx * spd * 0.24, -0.015, dz * spd * 0.24);
                }
            }

            // 5. Coastal sea spray whipped off water in strong wind
            if (spd >= 0.72F && WindShelterAnalyzer.getWater() > 0.20F) {
                int count = Mth.clamp(Math.round((spd - 0.60F) * 10 * density), 1, 18);
                for (int i = 0; i < count; i++) {
                    double px = player.getX() + (rand.nextDouble() - 0.5) * 26.0 - dx * 4.0;
                    double pz = player.getZ() + (rand.nextDouble() - 0.5) * 26.0 - dz * 4.0;
                    int ix = Mth.floor(px), iz = Mth.floor(pz);
                    if (!level.hasChunkAt(m.set(ix, origin.getY(), iz))) continue;
                    int topY = level.getHeight(Heightmap.Types.WORLD_SURFACE, ix, iz);
                    if (level.getFluidState(m.set(ix, topY - 1, iz)).is(FluidTags.WATER)) {
                        level.addParticle(ModParticles.SEA_SPRAY.get(),
                            px, topY + 0.08, pz, dx * spd * 0.18, 0.05 + rand.nextDouble() * 0.04, dz * spd * 0.18);
                    }
                }
            }
        }

        // 6. Angled campfire smoke & subtle torch sparks on exposed outdoor flames
        if (WindClientConfig.ENABLE_CAMPFIRE_SMOKE.get() && spd >= 0.26F) {
            for (int i = 0; i < 20; i++) {
                int x = origin.getX() + rand.nextInt(25) - 12;
                int y = origin.getY() + rand.nextInt(9) - 3;
                int z = origin.getZ() + rand.nextInt(25) - 12;
                m.set(x, y, z);
                if (!level.hasChunkAt(m)) continue;
                BlockState s = level.getBlockState(m);
                if ((s.is(Blocks.CAMPFIRE) || s.is(Blocks.SOUL_CAMPFIRE))
                    && s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT)
                    && level.canSeeSky(m.above())) {
                    level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                        x + 0.5 + (rand.nextDouble() - 0.5) * 0.25, y + 0.72, z + 0.5 + (rand.nextDouble() - 0.5) * 0.25,
                        dx * spd * 0.085, 0.045, dz * spd * 0.085);
                    if (spd >= 0.65F && rand.nextFloat() < 0.35F) {
                        level.addParticle(ParticleTypes.LAVA,
                            x + 0.5, y + 0.65, z + 0.5,
                            dx * spd * 0.12, 0.08, dz * spd * 0.12);
                    }
                } else if (spd >= 0.62F && (s.is(Blocks.TORCH) || s.is(Blocks.WALL_TORCH) || s.is(Blocks.SOUL_TORCH))
                    && level.canSeeSky(m) && rand.nextFloat() < 0.22F) {
                    level.addParticle(ParticleTypes.SMOKE,
                        x + 0.5, y + 0.72, z + 0.5,
                        dx * spd * 0.065, 0.012, dz * spd * 0.065);
                }
            }
        }
    }

    private WindParticleSpawner() {}
}
