package com.realisticrain.config;

import net.minecraftforge.common.ForgeConfigSpec;

public final class RainCommonConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLE_DYNAMIC_INTENSITY;
    public static final ForgeConfigSpec.BooleanValue ALLOW_NATURAL_SUNSHOWER;
    public static final ForgeConfigSpec.BooleanValue ALLOW_NATURAL_HAIL;
    public static final ForgeConfigSpec.DoubleValue WIND_STRENGTH_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue ENABLE_WIND_PUSH;
    public static final ForgeConfigSpec.IntValue DRYING_DURATION_SECONDS;

    public static final ForgeConfigSpec.BooleanValue ENABLE_PUDDLES;
    public static final ForgeConfigSpec.IntValue PUDDLE_SPAWN_RADIUS;
    public static final ForgeConfigSpec.IntValue PUDDLE_ATTEMPTS_PER_TICK;
    public static final ForgeConfigSpec.IntValue MAX_PUDDLES_PER_CHUNK;
    public static final ForgeConfigSpec.DoubleValue PUDDLE_FORMATION_SPEED;
    public static final ForgeConfigSpec.DoubleValue PUDDLE_EVAPORATION_SPEED;
    public static final ForgeConfigSpec.BooleanValue PUDDLE_RUNOFF;
    public static final ForgeConfigSpec.BooleanValue FILL_ENCLOSED_BASINS_WITH_WATER;
    public static final ForgeConfigSpec.BooleanValue PUDDLE_SLIPPERINESS;
    public static final ForgeConfigSpec.BooleanValue PUDDLE_BOTTLE_SCOOP;

    public static final ForgeConfigSpec.BooleanValue FASTER_CAULDRON_FILL;
    public static final ForgeConfigSpec.BooleanValue BOOST_CROP_GROWTH;
    public static final ForgeConfigSpec.BooleanValue SOFTEN_DIRT_TO_MUD;
    public static final ForgeConfigSpec.BooleanValue ACCELERATE_COPPER_OXIDATION;
    public static final ForgeConfigSpec.BooleanValue SOAK_EXPOSED_SPONGES;
    public static final ForgeConfigSpec.BooleanValue EXTINGUISH_CAMPFIRES_IN_STORM;
    public static final ForgeConfigSpec.BooleanValue EXTINGUISH_TORCHES_IN_STORM;
    public static final ForgeConfigSpec.BooleanValue EXTINGUISH_BURNING_ENTITIES;
    public static final ForgeConfigSpec.BooleanValue COORDINATE_WITH_REALISTIC_WIND;

    public static final ForgeConfigSpec.BooleanValue ENABLE_FLASH_FLOODS;
    public static final ForgeConfigSpec.DoubleValue FLOOD_CHANCE_PER_CHECK;
    public static final ForgeConfigSpec.IntValue FLOOD_DURATION_SECONDS;
    public static final ForgeConfigSpec.IntValue FLOOD_MAX_DEPTH;
    public static final ForgeConfigSpec.IntValue FLOOD_MAX_BLOCKS_PER_CHUNK;
    public static final ForgeConfigSpec.IntValue FLOOD_RADIUS;
    public static final ForgeConfigSpec.BooleanValue FLOOD_PUSH_ENTITIES;
    public static final ForgeConfigSpec.BooleanValue FLOOD_ANNOUNCE_WARNING;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.comment("Dynamic Weather & Wind Simulation").push("weather");
        ENABLE_DYNAMIC_INTENSITY = b
            .comment("Automatically vary rainfall between drizzle, sunshower, light, moderate, heavy, storm, and hail intensities.")
            .define("enableDynamicIntensity", true);
        ALLOW_NATURAL_SUNSHOWER = b
            .comment("Allow occasional warm daytime sunshowers with live rainbows.")
            .define("allowNaturalSunshower", true);
        ALLOW_NATURAL_HAIL = b
            .comment("Allow occasional brief hailstorms during severe thunderstorms.")
            .define("allowNaturalHail", true);
        WIND_STRENGTH_MULTIPLIER = b
            .comment("Global multiplier for wind speed and rain slant angle (0.0 - 2.0).")
            .defineInRange("windStrengthMultiplier", 1.0, 0.0, 2.0);
        ENABLE_WIND_PUSH = b
            .comment("During severe storm/hail gusts, gently push exposed dropped items and lightly tug exposed players (never pushes while sneaking, flying, or indoors).")
            .define("enableWindPush", true);
        DRYING_DURATION_SECONDS = b
            .comment("Approximate seconds for wet ground and humidity to dry completely after rain stops (sunlight dries faster).")
            .defineInRange("dryingDurationSeconds", 150, 20, 900);
        b.pop();

        b.comment("Physical Rain Puddles").push("puddles");
        ENABLE_PUDDLES = b
            .comment("Form real connected rainwater puddles on exposed solid surfaces during rain.")
            .define("enablePuddles", true);
        PUDDLE_SPAWN_RADIUS = b
            .comment("Horizontal radius (blocks) around each player where puddles form and evaporate.")
            .defineInRange("puddleSpawnRadius", 38, 12, 72);
        PUDDLE_ATTEMPTS_PER_TICK = b
            .comment("Random block samples per player per tick for puddle updates (higher = faster coverage, tiny CPU cost).")
            .defineInRange("puddleAttemptsPerTick", 5, 1, 24);
        MAX_PUDDLES_PER_CHUNK = b
            .comment("Maximum number of rain puddle blocks permitted inside a single chunk.")
            .defineInRange("maxPuddlesPerChunk", 52, 4, 180);
        PUDDLE_FORMATION_SPEED = b
            .comment("Multiplier for how quickly puddles appear and deepen (0.1 - 3.0).")
            .defineInRange("puddleFormationSpeed", 1.0, 0.1, 3.0);
        PUDDLE_EVAPORATION_SPEED = b
            .comment("Multiplier for how quickly puddles shrink and dry up after rain (0.1 - 3.0).")
            .defineInRange("puddleEvaporationSpeed", 1.0, 0.1, 3.0);
        PUDDLE_RUNOFF = b
            .comment("Allow deep puddles (level 3-4) to gently spill over into adjacent 1-block-lower air spaces.")
            .define("puddleRunoff", true);
        FILL_ENCLOSED_BASINS_WITH_WATER = b
            .comment("Optional: during prolonged storms, deep puddles completely surrounded by 4 solid walls can turn into a shallow water source. Disabled by default to protect player builds.")
            .define("fillEnclosedBasinsWithWater", false);
        PUDDLE_SLIPPERINESS = b
            .comment("Subtle extra sprint momentum while dashing through deep puddles (level 3-4).")
            .define("puddleSlipperiness", true);
        PUDDLE_BOTTLE_SCOOP = b
            .comment("Right-clicking a deep puddle (level 3-4) with an empty glass bottle fills a water bottle.")
            .define("puddleBottleScoop", true);
        b.pop();

        b.comment("World & Gameplay Interactions").push("world");
        FASTER_CAULDRON_FILL = b
            .comment("Sky-exposed cauldrons fill noticeably faster during heavy rain and storms.")
            .define("fasterCauldronFill", true);
        BOOST_CROP_GROWTH = b
            .comment("Hydrate farmland quickly and gently accelerate nearby crop growth during moderate/heavy rain.")
            .define("boostCropGrowth", true);
        SOFTEN_DIRT_TO_MUD = b
            .comment("Very gradually turn plain dirt directly beneath a deep level-4 puddle into mud during heavy storms.")
            .define("softenDirtToMud", true);
        ACCELERATE_COPPER_OXIDATION = b
            .comment("Gently accelerate oxidation on exposed unwaxed copper blocks during heavy rain and storms.")
            .define("accelerateCopperOxidation", true);
        SOAK_EXPOSED_SPONGES = b
            .comment("Dry sponges left uncovered outdoors in heavy rain or storms gradually turn into wet sponges.")
            .define("soakExposedSponges", true);
        EXTINGUISH_CAMPFIRES_IN_STORM = b
            .comment("Unprotected sky-exposed campfires slowly hiss and can be extinguished during downpour storms.")
            .define("extinguishCampfiresInStorm", true);
        EXTINGUISH_TORCHES_IN_STORM = b
            .comment("Hardcore realism: unprotected sky-exposed standing torches can be put out during storms (drops the torch).")
            .define("extinguishTorchesInStorm", false);
        EXTINGUISH_BURNING_ENTITIES = b
            .comment("Puddles immediately extinguish entities walking through them, with steam and hiss.")
            .define("extinguishBurningEntities", true);
        COORDINATE_WITH_REALISTIC_WIND = b
            .comment("When the Realistic Wind companion mod (by Warmahdi) is installed, soften duplicate wind audio and push so both mods blend seamlessly.")
            .define("coordinateWithRealisticWind", true);
        b.pop();

        b.comment("Rare Flash Floods (Safe, Temporary & Self-Draining)").push("floods");
        ENABLE_FLASH_FLOODS = b
            .comment("Allow very rare temporary flash floods during prolonged heavy thunderstorms/hailstorms. Only fills exposed outdoor air/puddles and cleanly recedes afterward.")
            .define("enableFlashFloods", true);
        FLOOD_CHANCE_PER_CHECK = b
            .comment("Probability (checked once every 10 seconds during a fully soaked STORM/HAIL) that a flash flood starts. Default 0.004 (~1 per 40 minutes of continuous severe storm).")
            .defineInRange("floodChancePerCheck", 0.004, 0.0, 0.5);
        FLOOD_DURATION_SECONDS = b
            .comment("How long (seconds) an active flash flood persists before receding.")
            .defineInRange("floodDurationSeconds", 180, 30, 900);
        FLOOD_MAX_DEPTH = b
            .comment("Maximum floodwater depth in layers (2..8; 8 = 1 full block).")
            .defineInRange("floodMaxDepth", 7, 2, 8);
        FLOOD_MAX_BLOCKS_PER_CHUNK = b
            .comment("Maximum temporary floodwater blocks allowed per chunk (keeps performance smooth).")
            .defineInRange("floodMaxBlocksPerChunk", 96, 16, 256);
        FLOOD_RADIUS = b
            .comment("Horizontal radius (blocks) around each player where flash floodwater rises and recedes.")
            .defineInRange("floodRadius", 36, 16, 64);
        FLOOD_PUSH_ENTITIES = b
            .comment("Gently push items, mobs, boats, and wading players along the flood current.")
            .define("floodPushEntities", true);
        FLOOD_ANNOUNCE_WARNING = b
            .comment("Show a brief actionbar atmospheric warning when a rare flash flood begins or begins receding.")
            .define("floodAnnounceWarning", true);
        b.pop();

        SPEC = b.build();
    }

    private RainCommonConfig() {}
}
