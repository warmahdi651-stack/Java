package com.realisticrain.config;

import net.minecraftforge.common.ForgeConfigSpec;

public final class RainClientConfig {
    public enum QualityPreset {
        LOW(10, 0.45F, 12, false, 14),
        MEDIUM(14, 0.75F, 16, true, 22),
        HIGH(18, 1.0F, 20, true, 32),
        ULTRA(22, 1.45F, 24, true, 46);

        public final int rainRadius;
        public final float particleScale;
        public final int wetnessRadius;
        public final boolean renderStormCurtains;
        public final int maxLensDroplets;

        QualityPreset(int rainRadius, float particleScale, int wetnessRadius,
                      boolean renderStormCurtains, int maxLensDroplets) {
            this.rainRadius = rainRadius;
            this.particleScale = particleScale;
            this.wetnessRadius = wetnessRadius;
            this.renderStormCurtains = renderStormCurtains;
            this.maxLensDroplets = maxLensDroplets;
        }
    }

    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.EnumValue<QualityPreset> QUALITY_PRESET;
    public static final ForgeConfigSpec.BooleanValue REPLACE_VANILLA_RAIN;
    public static final ForgeConfigSpec.BooleanValue ENABLE_WETNESS_SHEEN;
    public static final ForgeConfigSpec.DoubleValue WETNESS_SHEEN_STRENGTH;
    public static final ForgeConfigSpec.BooleanValue ENABLE_RAIN_FOG;
    public static final ForgeConfigSpec.DoubleValue RAIN_FOG_STRENGTH;
    public static final ForgeConfigSpec.BooleanValue ENABLE_SCREEN_DROPLETS;
    public static final ForgeConfigSpec.DoubleValue SCREEN_DROPLET_OPACITY;
    public static final ForgeConfigSpec.BooleanValue ENABLE_STORM_VIGNETTE;
    public static final ForgeConfigSpec.BooleanValue ENABLE_RAINBOW;
    public static final ForgeConfigSpec.BooleanValue ENABLE_CUSTOM_PARTICLES;
    public static final ForgeConfigSpec.BooleanValue ENABLE_GROUND_MIST;
    public static final ForgeConfigSpec.BooleanValue ENABLE_ROOF_DRIPS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_ENTITY_DRIPS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_LIGHTNING_FLASH;
    public static final ForgeConfigSpec.BooleanValue ENABLE_THUNDER_SHAKE;
    public static final ForgeConfigSpec.BooleanValue ENABLE_CUSTOM_AUDIO;
    public static final ForgeConfigSpec.DoubleValue AUDIO_VOLUME_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue ENABLE_ROOF_AUDIO;
    public static final ForgeConfigSpec.BooleanValue ENABLE_DRIP_SOUNDS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_DISTANT_THUNDER;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.comment("Graphics & Performance Settings").push("graphics");
        QUALITY_PRESET = b
            .comment("Overall visual quality preset: LOW, MEDIUM, HIGH, ULTRA.")
            .defineEnum("qualityPreset", QualityPreset.HIGH);
        REPLACE_VANILLA_RAIN = b
            .comment("Replace flat vanilla rain columns with multi-layer wind-slanted volumetric rain.")
            .define("replaceVanillaRain", true);
        ENABLE_WETNESS_SHEEN = b
            .comment("Render darkened, glossy Fresnel reflections and warm torch glints on exposed wet blocks.")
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
            .comment("Render a soft anti-solar double rainbow in the sky after daytime rain showers.")
            .define("enableRainbow", true);
        ENABLE_LIGHTNING_FLASH = b
            .comment("Illuminate falling rain sheets, fog, and wet surfaces during lightning strikes.")
            .define("enableLightningFlash", true);
        ENABLE_THUNDER_SHAKE = b
            .comment("Subtle brief screen tremor when lightning strikes very close.")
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
            .comment("Spawn hanging and falling water drips beneath wet eaves, overhangs, and leaves.")
            .define("enableRoofDrips", true);
        ENABLE_ENTITY_DRIPS = b
            .comment("Make wet players and mobs visibly drip water for a short time after coming inside.")
            .define("enableEntityDrips", true);
        ENABLE_SCREEN_DROPLETS = b
            .comment("Show subtle translucent sliding raindrops on the first-person camera lens when exposed to rain.")
            .define("enableScreenDroplets", true);
        SCREEN_DROPLET_OPACITY = b
            .comment("Opacity multiplier for camera lens raindrops (0.1 - 1.5).")
            .defineInRange("screenDropletOpacity", 0.9, 0.1, 1.5);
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
            .comment("Play distinct rain-patter acoustics based on the roof material overhead (wood, metal, glass, leaves, stone).")
            .define("enableRoofAudio", true);
        ENABLE_DRIP_SOUNDS = b
            .comment("Play occasional subtle droplet plink sounds when roof/leaf drips land nearby.")
            .define("enableDripSounds", true);
        ENABLE_DISTANT_THUNDER = b
            .comment("Play deep rolling distant thunder rumbles during heavy rain and storms.")
            .define("enableDistantThunder", true);
        b.pop();

        SPEC = b.build();
    }

    private RainClientConfig() {}
}
