package com.realisticrain.block;

import com.realisticrain.client.render.ScreenDropletsRenderer;
import com.realisticrain.config.RainClientConfig;
import com.realisticrain.config.RainCommonConfig;
import com.realisticrain.particle.ModParticles;
import com.realisticrain.sound.ModSounds;
import com.realisticrain.weather.PuddleManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import java.util.HashMap;
import java.util.Map;

public class RainPuddleBlock extends Block {
    public static final int MAX_LEVEL = 4;
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 1, MAX_LEVEL);
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;

    private static final VoxelShape[] SHAPES = new VoxelShape[] {
        Shapes.empty(),
        Block.box(3.0, 0.0, 3.0, 13.0, 0.4, 13.0),
        Block.box(1.5, 0.0, 1.5, 14.5, 0.7, 14.5),
        Block.box(0.4, 0.0, 0.4, 15.6, 1.05, 15.6),
        Block.box(0.0, 0.0, 0.0, 16.0, 1.4, 16.0)
    };

    // Deduplicate client splash SFX/particles when an entity straddles 2 adjacent puddle blocks
    private static final Map<Integer, Long> LAST_SPLASH_TICK = new HashMap<>();

    public RainPuddleBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
            .setValue(LEVEL, 1)
            .setValue(NORTH, false)
            .setValue(EAST, false)
            .setValue(SOUTH, false)
            .setValue(WEST, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LEVEL, NORTH, EAST, SOUTH, WEST);
    }

    public static double surfaceHeight(BlockState state) {
        int lvl = state.getValue(LEVEL);
        return switch (lvl) {
            case 1 -> 0.36 / 16.0;
            case 2 -> 0.66 / 16.0;
            case 3 -> 1.01 / 16.0;
            default -> 1.36 / 16.0;
        };
    }

    public static float insetFraction(int level) {
        return switch (level) {
            case 1 -> 3.0F / 16.0F;
            case 2 -> 1.5F / 16.0F;
            case 3 -> 0.4F / 16.0F;
            default -> 0.0F;
        };
    }

    public static BlockState withConnections(LevelReader level, BlockPos pos, BlockState state) {
        return state
            .setValue(NORTH, connectsTo(level, pos.north()))
            .setValue(EAST, connectsTo(level, pos.east()))
            .setValue(SOUTH, connectsTo(level, pos.south()))
            .setValue(WEST, connectsTo(level, pos.west()));
    }

    private static boolean connectsTo(LevelReader level, BlockPos neighborPos) {
        BlockState ns = level.getBlockState(neighborPos);
        return ns.is(ModBlocks.RAIN_PUDDLE.get()) || ns.is(ModBlocks.FLOOD_WATER.get()) || ns.getFluidState().is(FluidTags.WATER);
    }

    public static void clearClientSplashCache() {
        LAST_SPLASH_TICK.clear();
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(LEVEL)];
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos belowPos = pos.below();
        BlockState below = level.getBlockState(belowPos);
        if (below.is(this) || below.is(Blocks.AIR) || !below.getFluidState().isEmpty()) {
            return false;
        }
        return below.isFaceSturdy(level, belowPos, Direction.UP)
            && !PuddleManager.isHotOrAbsorbent(below);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                  LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (direction == Direction.DOWN && !state.canSurvive(level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return switch (direction) {
            case NORTH -> state.setValue(NORTH, connectsTo(level, neighborPos));
            case EAST -> state.setValue(EAST, connectsTo(level, neighborPos));
            case SOUTH -> state.setValue(SOUTH, connectsTo(level, neighborPos));
            case WEST -> state.setValue(WEST, connectsTo(level, neighborPos));
            default -> state;
        };
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (!level.isClientSide && !newState.is(this) && level instanceof ServerLevel sl) {
            PuddleManager.adjustChunkCount(sl, new ChunkPos(pos), -1);
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!RainCommonConfig.ENABLE_PUDDLES.get()) {
            level.removeBlock(pos, false);
            return;
        }

        // Heightmap-based check properly detects glass roofs, slabs, stairs, and leaves overhead
        boolean exposed = PuddleManager.isExposedToRain(level, pos);
        Biome biome = level.getBiome(pos).value();
        boolean rainingHere = level.getLevelData().isRaining() && exposed && biome.getPrecipitationAt(pos) == Biome.Precipitation.RAIN;
        boolean warmNearby = PuddleManager.hasHeatSourceNearby(level, pos);

        if (!rainingHere || warmNearby || PuddleManager.hasSpongeNearby(level, pos)) {
            float evapChance = warmNearby ? 0.92F : (level.isDay() && exposed ? 0.72F : 0.42F);
            evapChance *= RainCommonConfig.PUDDLE_EVAPORATION_SPEED.get().floatValue();
            if (random.nextFloat() < evapChance) {
                int lvl = state.getValue(LEVEL);
                if (lvl <= 1) {
                    level.removeBlock(pos, false);
                } else {
                    level.setBlock(pos, state.setValue(LEVEL, lvl - 1), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(4) != 0) {
            return;
        }
        if (!RainClientConfig.ENABLE_CUSTOM_PARTICLES.get()) {
            return;
        }
        if (PuddleManager.hasHeatSourceNearby(level, pos)) {
            double y = pos.getY() + surfaceHeight(state) + 0.04;
            level.addParticle(ParticleTypes.CLOUD,
                pos.getX() + 0.25 + random.nextDouble() * 0.5,
                y,
                pos.getZ() + 0.25 + random.nextDouble() * 0.5,
                0.0, 0.025, 0.0);
        }
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (entity.isSpectator() || entity.isUnderWater()) {
            return;
        }
        int lvl = state.getValue(LEVEL);
        Vec3 vel = entity.getDeltaMovement();
        double horizSpeed = Math.hypot(vel.x, vel.z);

        // Extinguish fire on entities stepping into a puddle
        if (!level.isClientSide && entity.isOnFire() && RainCommonConfig.EXTINGUISH_BURNING_ENTITIES.get()) {
            entity.clearFire();
            level.playSound(null, pos, ModSounds.SIZZLE_RAIN.get(), SoundSource.BLOCKS, 0.65F, 0.95F + level.random.nextFloat() * 0.2F);
            if (level instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.CLOUD, entity.getX(), pos.getY() + 0.2, entity.getZ(), 6, 0.25, 0.1, 0.25, 0.03);
            }
            if (lvl > 1) {
                level.setBlock(pos, state.setValue(LEVEL, lvl - 1), Block.UPDATE_CLIENTS);
            } else {
                level.removeBlock(pos, false);
            }
            return;
        }

        // Axolotls stay hydrated in deep puddles
        if (!level.isClientSide && entity instanceof Axolotl axolotl && lvl >= 2) {
            if (axolotl.getAirSupply() < axolotl.getMaxAirSupply()) {
                axolotl.setAirSupply(Math.min(axolotl.getMaxAirSupply(), axolotl.getAirSupply() + 8));
            }
        }

        // Subtle slip impulse when sprinting through deep puddles
        if (RainCommonConfig.PUDDLE_SLIPPERINESS.get() && lvl >= 3 && entity.onGround()
            && entity instanceof LivingEntity living && living.isSprinting() && horizSpeed > 0.18 && horizSpeed < 0.34) {
            entity.setDeltaMovement(vel.x * 1.04, vel.y, vel.z * 1.04);
        }

        if (level.isClientSide) {
            handleClientSplash(state, level, pos, entity, lvl, vel, horizSpeed);
        }
    }

    private static void handleClientSplash(BlockState state, Level level, BlockPos pos, Entity entity,
                                           int lvl, Vec3 vel, double horizSpeed) {
        boolean landing = vel.y < -0.22 || (vel.y < -0.14 && entity.fallDistance > 0.45F);
        boolean jumping = vel.y > 0.32;
        boolean moving = horizSpeed > 0.045 && entity.onGround();
        if (!landing && !jumping && !moving) {
            return;
        }

        long now = level.getGameTime();
        Long last = LAST_SPLASH_TICK.get(entity.getId());
        if (last != null) {
            long minGap = (landing || jumping) ? 4L : (entity.isSprinting() ? 4L : (entity.isShiftKeyDown() ? 11L : 7L));
            if (now - last < minGap) {
                return;
            }
        }
        if (LAST_SPLASH_TICK.size() > 256) {
            LAST_SPLASH_TICK.clear();
        }
        LAST_SPLASH_TICK.put(entity.getId(), now);

        RandomSource rand = level.random;
        double surfaceY = pos.getY() + surfaceHeight(state) + 0.015;
        SoundSource source = entity.getSoundSource();
        float volMul = RainClientConfig.AUDIO_VOLUME_MULTIPLIER.get().floatValue();

        if (landing || jumping) {
            if (RainClientConfig.ENABLE_CUSTOM_PARTICLES.get()) {
                level.addParticle(ModParticles.WATER_RIPPLE.get(), entity.getX(), surfaceY, entity.getZ(), 0.0, 0.0, 0.0);
                int count = (landing ? 7 : 4) + lvl * 2;
                for (int i = 0; i < count; i++) {
                    double ang = rand.nextDouble() * Math.PI * 2.0;
                    double spd = (landing ? 0.055 : 0.035) + rand.nextDouble() * (landing ? 0.11 : 0.06);
                    level.addParticle(ModParticles.SPRAY_DROP.get(),
                        entity.getX(), surfaceY + 0.03, entity.getZ(),
                        Math.cos(ang) * spd, (landing ? 0.10 : 0.07) + rand.nextDouble() * 0.12, Math.sin(ang) * spd);
                }
            }
            float vol = Math.min(0.88F, (landing ? 0.34F : 0.22F) + lvl * 0.10F) * volMul;
            if (vol > 0.02F) {
                level.playLocalSound(entity.getX(), surfaceY, entity.getZ(),
                    landing ? ModSounds.PUDDLE_SPLASH.get() : ModSounds.PUDDLE_STEP.get(),
                    source, vol, 0.90F + rand.nextFloat() * 0.20F, false);
            }
            // Splash a couple tiny beads onto the local player's lens on big landings
            if (landing && lvl >= 2) {
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                    if (entity == Minecraft.getInstance().player) {
                        ScreenDropletsRenderer.addSplashBurst(2 + lvl);
                    }
                });
            }
            return;
        }

        boolean sprinting = entity.isSprinting();
        boolean sneaking = entity.isShiftKeyDown();
        if (RainClientConfig.ENABLE_CUSTOM_PARTICLES.get()) {
            level.addParticle(ModParticles.WATER_RIPPLE.get(),
                entity.getX() + (rand.nextDouble() - 0.5) * 0.28,
                surfaceY,
                entity.getZ() + (rand.nextDouble() - 0.5) * 0.28,
                0.0, 0.0, 0.0);
            int droplets = sprinting ? (3 + lvl) : (sneaking ? 1 : 2);
            for (int i = 0; i < droplets; i++) {
                double ang = rand.nextDouble() * Math.PI * 2.0;
                double spd = (sprinting ? 0.06 : 0.03) + rand.nextDouble() * 0.04;
                level.addParticle(ModParticles.SPRAY_DROP.get(),
                    entity.getX() + (rand.nextDouble() - 0.5) * 0.25,
                    surfaceY + 0.02,
                    entity.getZ() + (rand.nextDouble() - 0.5) * 0.25,
                    Math.cos(ang) * spd - vel.x * 0.35,
                    (sprinting ? 0.08 : 0.04) + rand.nextDouble() * 0.06,
                    Math.sin(ang) * spd - vel.z * 0.35);
            }
        }
        float vol = (sprinting ? 0.42F : (sneaking ? 0.12F : 0.26F)) * (0.65F + lvl * 0.10F) * volMul;
        if (vol > 0.02F) {
            level.playLocalSound(entity.getX(), surfaceY, entity.getZ(),
                ModSounds.PUDDLE_STEP.get(), source, vol, 0.90F + rand.nextFloat() * 0.24F, false);
        }
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        int lvl = state.getValue(LEVEL);
        if (RainCommonConfig.PUDDLE_BOTTLE_SCOOP.get() && lvl >= 3 && stack.is(Items.GLASS_BOTTLE)) {
            if (!level.isClientSide) {
                ItemStack waterBottle = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER);
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, waterBottle));
                level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 0.85F, 1.05F);
                int remaining = lvl - 2;
                if (remaining <= 0) {
                    level.removeBlock(pos, false);
                } else {
                    level.setBlock(pos, state.setValue(LEVEL, remaining), Block.UPDATE_ALL);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Override
    public boolean skipRendering(BlockState state, BlockState adjacentState, Direction direction) {
        return adjacentState.is(this) && direction.getAxis().isHorizontal()
            && adjacentState.getValue(LEVEL).equals(state.getValue(LEVEL));
    }
}
