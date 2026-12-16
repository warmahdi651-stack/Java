package com.realisticrain.config;

import net.minecraftforge.common.ForgeConfigSpec;

public final class RainClientConfig {
    public enum QualityPreset {
        LOW(10, 0.45F, 12, false, 14, false),
        MEDIUM(14, 0.78F, 16, true, 24, true),
        HIGH(18, 1.05F, 20, true, 34, true),
        ULTRA(22, 1.50F, 24, true, 48, true);

        public final int rainRadius;
        public final float particleScale;
        public final int wetnessRadius;
        public final boolean renderStormCurtains;
        public final int maxLensDroplets;
        public final boolean renderStormClouds;

        QualityPreset(int rainRadius, float particleScale, int wetnessRadius,
                      boolean renderStormCurtains, int maxLensDroplets, boolean renderStormClouds) {
            this.rainRadius = rainRadius;
            this.particleScale = particleScale;
            this.wetnessRadius = wetnessRadius;
            this.renderStormCurtains = renderStormCurtains;
            this.maxLensDroplets = maxLensDroplets;
            this.renderStormClouds = renderStormClouds;
        }
    }

    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.EnumValue<QualityPreset> QUALITY_PRESET;
    public static final ForgeConfigSpec.BooleanValue REPLACE_VANILLA_RAIN;
    public static final ForgeConfigSpec.BooleanValue ENABLE_STORM_CLOUDS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_WETNESS_SHEEN;
    public static final ForgeConfigSpec.DoubleValue WETNESS_SHEEN_STRENGTH;
    public static final ForgeConfigSpec.BooleanValue ENABLE_RAIN_FOG;
    public static final ForgeConfigSpec.DoubleValue RAIN_FOG_STRENGTH;
    public static final ForgeConfigSpec.BooleanValue ENABLE_RAINBOW;
    public static final ForgeConfigSpec.BooleanValue ENABLE_LIGHTNING_FLASH;
    public static final ForgeConfigSpec.BooleanValue ENABLE_SHEET_LIGHTNING;
    public static final ForgeConfigSpec.BooleanValue ENABLE_THUNDER_SHAKE;

    public static final ForgeConfigSpec.BooleanValue ENABLE_CUSTOM_PARTICLES;
    public static final ForgeConfigSpec.BooleanValue ENABLE_GROUND_MIST;
    public static final ForgeConfigSpec.BooleanValue ENABLE_ROOF_DRIPS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_EAVE_STREAMS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_WIND_LEAVES;
    public static final ForgeConfigSpec.BooleanValue ENABLE_HAIL;
    public static final ForgeConfigSpec.BooleanValue ENABLE_FIREFLIES;
    public static final ForgeConfigSpec.BooleanValue ENABLE_ENTITY_DRIPS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_COLD_BREATH;
    public static final ForgeConfigSpec.BooleanValue ENABLE_SCREEN_DROPLETS;
    public static final ForgeConfigSpec.DoubleValue SCREEN_DROPLET_OPACITY;
    public static final ForgeConfigSpec.BooleanValue ENABLE_WATER_EXIT_DROPLETS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_STORM_VIGNETTE;

    public static final ForgeConfigSpec.BooleanValue ENABLE_CUSTOM_AUDIO;
    public static final ForgeConfigSpec.DoubleValue AUDIO_VOLUME_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue ENABLE_ROOF_AUDIO;
    public static final ForgeConfigSpec.BooleanValue ENABLE_DRIP_SOUNDS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_DISTANT_THUNDER;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.comment("Graphics, Sky & Performance Settings").push("graphics");
        QUALITY_PRESET = b
            .comment("Overall visual quality preset: LOW, MEDIUM, HIGH, ULTRA.")
            .defineEnum("qualityPreset", QualityPreset.HIGH);
        REPLACE_VANILLA_RAIN = b
            .comment("Replace flat vanilla rain columns with multi-layer wind-slanted rain, squall waves, and rain shadows.")
            .define("replaceVanillaRain", true);
        ENABLE_STORM_CLOUDS = b
            .comment("Render dramatic billowing overhead storm clouds, sheet lightning glows, and distant horizon rain shafts.")
            .define("enableStormClouds", true);
        ENABLE_WETNESS_SHEEN = b
            .comment("Render seamless organic wet-surface darkening, Fresnel sky reflections, and warm torch glints (shaderless).")
            .define("enableWetnessSheen", true);
        WETNESS_SHEEN_STRENGTH = b
            .comment("Intensity multiplier for wet surface sheen and darkening (0.0 - 2.0).")
            .defineInRange("wetnessSheenStrength", 1.0, 0.0, 2.0);
        ENABLE_RAIN_FOG = b
            .comment("Dynamically adjust atmospheric fog density and tint during rain and post-rain drying.")
            .define("enableRainFog", true);
        RAIN_FOG_STRENGTH = b
            .comment("How strongly rain pulls atmospheric fog closer (0.0 - 1.5).")
            .defineInRange("rainFogStrength", 0.85, 0.0, 1.5);
        ENABLE_RAINBOW = b
            .comment("Render an anti-solar double rainbow (with Alexander's dark band) after daytime rain, and rare silver moonbows on full-moon nights.")
            .define("enableRainbow", true);
        ENABLE_LIGHTNING_FLASH = b
            .comment("Illuminate falling rain sheets, fog, storm clouds, and wet surfaces during lightning strikes.")
            .define("enableLightningFlash", true);
        ENABLE_SHEET_LIGHTNING = b
            .comment("Pulse subtle intra-cloud sheet lightning inside overhead storm clouds during heavy rain and storms.")
            .define("enableSheetLightning", true);
        ENABLE_THUNDER_SHAKE = b
            .comment("Subtle brief camera tremor when lightning strikes very close.")
            .define("enableThunderShake", true);
        b.pop();

        b.comment("Particles & Camera Effects").push("effects");
        ENABLE_CUSTOM_PARTICLES = b
            .comment("Spawn custom raindrop splashes, flat concentric water ripples, and spray particles.")
            .define("enableCustomParticles", true);
        ENABLE_GROUND_MIST = b
            .comment("Spawn soft wind-drifting low mist during rain and rising evaporation steam afterward.")
            .define("enableGroundMist", true);
        ENABLE_ROOF_DRIPS = b
            .comment("Spawn hanging and falling water drips beneath wet roof eaves, overhangs, and tree canopies.")
            .define("enableRoofDrips", true);
        ENABLE_EAVE_STREAMS = b
            .comment("Spawn shimmering cascading water streams pouring off roof corners and edges during heavy rain and storms.")
            .define("enableEaveStreams", true);
        ENABLE_WIND_LEAVES = b
            .comment("Tear occasional biome-tinted wet leaves off nearby trees to tumble through the air during gusty storms.")
            .define("enableWindLeaves", true);
        ENABLE_HAIL = b
            .comment("Spawn bouncing icy hailstones with soft tapping sounds during hailstorms or high-altitude storms.")
            .define("enableHail", true);
        ENABLE_FIREFLIES = b
            .comment("Spawn soft glowing fireflies drifting over damp grass and water on warm nights after rain clears.")
            .define("enableFireflies", true);
        ENABLE_ENTITY_DRIPS = b
            .comment("Make wet players and mobs visibly drip water for a short time after coming inside (and steam gently near fire).")
            .define("enableEntityDrips", true);
        ENABLE_COLD_BREATH = b
            .comment("Emit delicate visible breath puffs in cold/high-altitude rainy or snowy weather.")
            .define("enableColdBreath", true);
        ENABLE_SCREEN_DROPLETS = b
            .comment("Show translucent sliding, merging raindrops on the first-person camera lens when exposed to rain.")
            .define("enableScreenDroplets", true);
        SCREEN_DROPLET_OPACITY = b
            .comment("Opacity multiplier for camera lens raindrops (0.1 - 1.5).")
            .defineInRange("screenDropletOpacity", 0.9, 0.1, 1.5);
        ENABLE_WATER_EXIT_DROPLETS = b
            .comment("Briefly splash lens beads when emerging from swimming underwater.")
            .define("enableWaterExitDroplets", true);
        ENABLE_STORM_VIGNETTE = b
            .comment("Show a faint misty edge vignette during heavy rain and storms.")
            .define("enableStormVignette", true);
        b.pop();

        b.comment("Acoustic Rain & Weather Audio").push("audio");
        ENABLE_CUSTOM_AUDIO = b
            .comment("Use Realistic Rain's layered, shelter-occluded weather audio engine (replaces flat vanilla rain sound).")
            .define("enableCustomAudio", true);
        AUDIO_VOLUME_MULTIPLIER = b
            .comment("Master multiplier for Realistic Rain sounds (0.0 - 2.0, also scaled by Minecraft's Weather slider).")
            .defineInRange("audioVolumeMultiplier", 1.0, 0.0, 2.0);
        ENABLE_ROOF_AUDIO = b
            .comment("Play distinct rain-patter acoustics based on the roof material overhead (wood, metal, glass, leaves, wool, stone).")
            .define("enableRoofAudio", true);
        ENABLE_DRIP_SOUNDS = b
            .comment("Play occasional subtle droplet plink sounds when roof/leaf drips land nearby.")
            .define("enableDripSounds", true);
        ENABLE_DISTANT_THUNDER = b
            .comment("Play deep rolling distant thunder rumbles and crisp close thunder cracks during storms.")
            .define("enableDistantThunder", true);
        b.pop();

        SPEC = b.build();
    }

    private RainClientConfig() {}
}
