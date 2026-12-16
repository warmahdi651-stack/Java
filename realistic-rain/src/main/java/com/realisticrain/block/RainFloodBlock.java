package com.realisticrain.block;

import com.realisticrain.client.ClientWeatherState;
import com.realisticrain.config.RainClientConfig;
import com.realisticrain.config.RainCommonConfig;
import com.realisticrain.particle.ModParticles;
import com.realisticrain.sound.ModSounds;
import com.realisticrain.weather.FloodManager;
import com.realisticrain.weather.PuddleManager;
import com.realisticrain.weather.WeatherSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Temporary, self-draining, build-safe shallow flash-flood water (levels 1..8, 2/16..16/16 tall).
 * Never turns into permanent infinite water, never breaks torches/redstone/crops, slows wading entities,
 * gently carries items/mobs/players along the current, floats boats, and recedes back into puddles after the storm.
 */
public class RainFloodBlock extends Block {
    public static final int MAX_LEVEL = 8;
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 1, MAX_LEVEL);

    private static final VoxelShape[] SHAPES = new VoxelShape[MAX_LEVEL + 1];
    static {
        SHAPES[0] = Shapes.empty();
        for (int i = 1; i <= MAX_LEVEL; i++) {
            SHAPES[i] = Block.box(0.0, 0.0, 0.0, 16.0, i * 2.0, 16.0);
        }
    }

    public RainFloodBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(LEVEL, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LEVEL);
    }

    public static double surfaceHeight(int level) {
        return Mth.clamp(level, 1, MAX_LEVEL) * 2.0 / 16.0;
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
        if (below.is(Blocks.AIR) || !below.getFluidState().isEmpty()) {
            return false;
        }
        return below.isFaceSturdy(level, belowPos, Direction.UP)
            || (below.is(this) && below.getValue(LEVEL) == MAX_LEVEL);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighborState,
                                  LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir == Direction.DOWN && !state.canSurvive(level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, dir, neighborState, level, pos, neighborPos);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (!level.isClientSide && !newState.is(this) && level instanceof ServerLevel sl) {
            FloodManager.adjustChunkCount(sl, new ChunkPos(pos), -1);
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!RainCommonConfig.ENABLE_FLASH_FLOODS.get()) {
            level.removeBlock(pos, false);
            return;
        }
        WeatherSavedData data = WeatherSavedData.get(level);
        boolean active = data.getFloodIntensity() > 0.15F && PuddleManager.isExposedToRain(level, pos);
        if (!active || PuddleManager.hasSpongeNearby(level, pos) || PuddleManager.hasHeatSourceNearby(level, pos)) {
            int lvl = state.getValue(LEVEL);
            if (lvl <= 1) {
                if (RainCommonConfig.ENABLE_PUDDLES.get() && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
                    BlockState puddle = RainPuddleBlock.withConnections(level, pos,
                        ModBlocks.RAIN_PUDDLE.get().defaultBlockState().setValue(RainPuddleBlock.LEVEL, 3));
                    level.setBlock(pos, puddle, Block.UPDATE_CLIENTS);
                } else {
                    level.removeBlock(pos, false);
                }
            } else {
                level.setBlock(pos, state.setValue(LEVEL, lvl - 1), Block.UPDATE_CLIENTS);
            }
        }
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!RainClientConfig.ENABLE_CUSTOM_PARTICLES.get()) {
            return;
        }
        int lvl = state.getValue(LEVEL);
        double sy = pos.getY() + surfaceHeight(lvl) + 0.015;
        float angle = ClientWeatherState.getFloodAngle();
        double fx = Mth.cos(angle) * 0.045;
        double fz = Mth.sin(angle) * 0.045;

        if (random.nextInt(3) == 0) {
            level.addParticle(ModParticles.WATER_RIPPLE.get(),
                pos.getX() + random.nextDouble(), sy, pos.getZ() + random.nextDouble(), 0, 0, 0);
        }
        if (lvl >= 3 && random.nextInt(5) == 0) {
            level.addParticle(ParticleTypes.SPLASH,
                pos.getX() + random.nextDouble(), sy + 0.02, pos.getZ() + random.nextDouble(),
                fx, 0.04, fz);
        }
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (entity.isSpectator()) {
            return;
        }
        int lvl = state.getValue(LEVEL);
        float depth = lvl / (float) MAX_LEVEL; // 0.125 .. 1.0

        // Extinguish fire on entities immediately
        if (!level.isClientSide && entity.isOnFire() && RainCommonConfig.EXTINGUISH_BURNING_ENTITIES.get()) {
            entity.clearFire();
            level.playSound(null, pos, ModSounds.SIZZLE_RAIN.get(), SoundSource.BLOCKS, 0.6F, 1.0F);
        }

        // Reset fall damage when landing in deep floodwater
        if (lvl >= 5 && entity.fallDistance > 2.5F) {
            entity.fallDistance *= 0.25F;
        }

        Vec3 vel = entity.getDeltaMovement();
        // Realistic wading drag for walking/living entities (disabled while creative flying)
        boolean flying = entity instanceof Player p && p.getAbilities().flying;
        if (!flying) {
            double drag = 1.0 - depth * 0.24;
            double vx = vel.x * drag;
            double vy = vel.y;
            double vz = vel.z * drag;

            // Gentle current push along flood direction
            if (RainCommonConfig.ENABLE_FLASH_FLOODS.get() && RainCommonConfig.FLOOD_PUSH_ENTITIES.get() && lvl >= 2) {
                float angle;
                if (level instanceof ServerLevel sl) {
                    angle = WeatherSavedData.get(sl).getFloodAngle();
                } else {
                    angle = ClientWeatherState.getFloodAngle();
                }
                double push = (entity instanceof ItemEntity ? 0.036 : (entity instanceof Boat ? 0.028 : 0.015)) * depth;
                if (entity.isShiftKeyDown()) {
                    push *= 0.25;
                }
                vx += Mth.cos(angle) * push;
                vz += Mth.sin(angle) * push;
            }

            // Gentle buoyancy for boats and deep water
            if (entity instanceof Boat && lvl >= 4 && entity.getY() < pos.getY() + surfaceHeight(lvl) - 0.1) {
                vy = Math.max(vy, 0.06);
            } else if (entity instanceof LivingEntity && lvl >= 6 && vy < -0.14) {
                vy *= 0.72;
            }
            entity.setDeltaMovement(vx, vy, vz);
        }

        if (level.isClientSide && RainClientConfig.ENABLE_CUSTOM_PARTICLES.get()) {
            double spd = Math.hypot(vel.x, vel.z);
            if (spd > 0.04 && level.random.nextInt(3) == 0) {
                double sy = pos.getY() + surfaceHeight(lvl) + 0.015;
                level.addParticle(ModParticles.WATER_RIPPLE.get(), entity.getX(), sy, entity.getZ(), 0, 0, 0);
                level.addParticle(ModParticles.SPRAY_DROP.get(), entity.getX(), sy + 0.03, entity.getZ(),
                    (level.random.nextDouble() - 0.5) * 0.08, 0.07 + level.random.nextDouble() * 0.06,
                    (level.random.nextDouble() - 0.5) * 0.08);
            }
        }
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        if (RainCommonConfig.PUDDLE_BOTTLE_SCOOP.get() && stack.is(Items.GLASS_BOTTLE)) {
            if (!level.isClientSide) {
                ItemStack waterBottle = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER);
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, waterBottle));
                level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 0.85F, 1.0F);
                int lvl = state.getValue(LEVEL);
                if (lvl <= 1) {
                    level.removeBlock(pos, false);
                } else {
                    level.setBlock(pos, state.setValue(LEVEL, lvl - 1), Block.UPDATE_ALL);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    @Override
    public boolean skipRendering(BlockState state, BlockState adjacentState, Direction direction) {
        if (adjacentState.is(this)) {
            if (direction == Direction.UP || direction == Direction.DOWN) {
                return true;
            }
            return adjacentState.getValue(LEVEL) >= state.getValue(LEVEL);
        }
        return super.skipRendering(state, adjacentState, direction);
    }
}
