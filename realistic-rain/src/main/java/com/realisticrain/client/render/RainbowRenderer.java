package com.realisticrain.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.realisticrain.client.ClientWeatherState;
import com.realisticrain.client.ShelterAnalyzer;
import com.realisticrain.config.RainClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Physically oriented anti-solar double spectral rainbow (with subtle Alexander's dark band
 * between the primary and secondary arcs) plus rare pearlescent silver moonbows on bright
 * full-moon nights after rain.
 * Saves/disables shader fog and renders at DIST=96 so it stays vivid at any render distance.
 */
public final class RainbowRenderer {
    // Smooth 12-stop visible spectrum from outer (deep red) to inner (soft violet)
    private static final float[][] SPECTRUM = {
        {0.96F, 0.14F, 0.14F},
        {1.00F, 0.34F, 0.12F},
        {1.00F, 0.58F, 0.12F},
        {1.00F, 0.82F, 0.16F},
        {0.82F, 0.96F, 0.22F},
        {0.34F, 0.92F, 0.32F},
        {0.16F, 0.88F, 0.62F},
        {0.14F, 0.78F, 0.96F},
        {0.20F, 0.56F, 1.00F},
        {0.34F, 0.36F, 1.00F},
        {0.56F, 0.24F, 0.96F},
        {0.68F, 0.18F, 0.86F}
    };

    // Delicate pearlescent monochrome stops for rare full-moon moonbows
    private static final float[][] MOONBOW = {
        {0.82F, 0.88F, 0.96F},
        {0.90F, 0.95F, 1.00F},
        {0.84F, 0.94F, 1.00F},
        {0.78F, 0.86F, 0.98F}
    };

    private static final int SEGMENTS = 84;
    private static final float DIST = 84.0F;

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) {
            return;
        }
        if (!RainClientConfig.ENABLE_RAINBOW.get()) {
            return;
        }
        if (event.getCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || !level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return;
        }

        float pt = event.getPartialTick();
        float strength = ClientWeatherState.getRainbow(pt);
        if (strength <= 0.01F) {
            return;
        }
        float exposure = ShelterAnalyzer.getExposure();
        if (exposure <= 0.08F || ShelterAnalyzer.getSurfaceProximity() <= 0.15F) {
            return;
        }

        float sunAngle = level.getSunAngle(pt);
        float sunX = -Mth.sin(sunAngle);
        float sunY = Mth.cos(sunAngle);
        float sunElevDeg = (float) Math.toDegrees(Math.asin(Mth.clamp(sunY, -1.0F, 1.0F)));

        boolean isMoonbow = false;
        float lightX = sunX;
        float lightY = sunY;
        float elevDeg = sunElevDeg;
        float moonGain = 1.0F;

        if (sunElevDeg < -4.0F) {
            float moonBright = level.getMoonBrightness();
            if (moonBright < 0.70F) {
                return;
            }
            isMoonbow = true;
            lightX = -sunX;
            lightY = -sunY;
            elevDeg = -sunElevDeg;
            moonGain = Mth.clamp((moonBright - 0.65F) / 0.35F, 0.0F, 1.0F) * 0.55F;
        }

        if (elevDeg < 2.0F || elevDeg > 49.0F) {
            return;
        }

        float elevFade = Mth.clamp((elevDeg - 2.0F) / 8.0F, 0.0F, 1.0F)
            * Mth.clamp((49.0F - elevDeg) / 14.0F, 0.0F, 1.0F);
        float rain = ClientWeatherState.getEffectiveRainIntensity(pt);
        boolean sunshower = ClientWeatherState.getStage().isSunshower();
        float rainFade = sunshower ? Mth.clamp(1.0F - rain * 0.55F, 0.55F, 1.0F)
            : Mth.clamp(1.0F - rain * 1.40F, 0.16F, 1.0F);
        float masterAlpha = strength * elevFade * rainFade * moonGain
            * Mth.clamp(exposure * 1.35F, 0.0F, 1.0F);
        if (masterAlpha <= 0.015F) {
            return;
        }

        Vector3f axis = new Vector3f(-lightX, -lightY, 0.0F).normalize();
        Vector3f u = new Vector3f(0.0F, 0.0F, 1.0F);
        Vector3f v = new Vector3f(u).cross(axis).normalize();
        if (v.y < 0.0F) {
            v.negate();
        }

        Matrix4f mat = event.getPoseStack().last().pose();
        float prevFogStart = RenderSystem.getShaderFogStart();
        float prevFogEnd = RenderSystem.getShaderFogEnd();

        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        RenderSystem.setShaderFogEnd(Float.MAX_VALUE);

        try {
            if (!isMoonbow) {
                // Subtle Alexander's dark band between the primary (43.2°) and secondary (49.6°) arcs
                RenderSystem.defaultBlendFunc();
                drawDarkBand(mat, axis, u, v, 49.6F, 43.2F, masterAlpha * 0.075F);
            }

            // Additive luminous arcs
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            if (isMoonbow) {
                drawBow(mat, axis, u, v, 43.4F, 39.8F, masterAlpha * 0.30F, MOONBOW, false);
            } else {
                drawBow(mat, axis, u, v, 43.3F, 39.9F, masterAlpha * 0.36F, SPECTRUM, false);
                drawBow(mat, axis, u, v, 53.5F, 49.5F, masterAlpha * 0.14F, SPECTRUM, true);
            }
        } finally {
            RenderSystem.setShaderFogStart(prevFogStart);
            RenderSystem.setShaderFogEnd(prevFogEnd);
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }

    private static void drawDarkBand(Matrix4f mat, Vector3f axis, Vector3f u, Vector3f v,
                                     float outerDeg, float innerDeg, float peakAlpha) {
        if (peakAlpha <= 0.004F) return;
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        boolean any = false;

        int bands = 4;
        Vector3f p00 = new Vector3f(), p10 = new Vector3f(), p11 = new Vector3f(), p01 = new Vector3f();
        for (int b = 0; b < bands; b++) {
            float t0 = (float) b / bands;
            float t1 = (float) (b + 1) / bands;
            float rad0 = Mth.lerp(t0, outerDeg, innerDeg) * Mth.DEG_TO_RAD;
            float rad1 = Mth.lerp(t1, outerDeg, innerDeg) * Mth.DEG_TO_RAD;
            float e0 = Mth.sin(t0 * Mth.PI);
            float e1 = Mth.sin(t1 * Mth.PI);

            for (int s = 0; s < SEGMENTS; s++) {
                float phi0 = Mth.lerp((float) s / SEGMENTS, -Mth.HALF_PI * 1.15F, Mth.HALF_PI * 1.15F);
                float phi1 = Mth.lerp((float) (s + 1) / SEGMENTS, -Mth.HALF_PI * 1.15F, Mth.HALF_PI * 1.15F);
                conePoint(axis, u, v, rad0, phi0, p00);
                conePoint(axis, u, v, rad0, phi1, p10);
                conePoint(axis, u, v, rad1, phi1, p11);
                conePoint(axis, u, v, rad1, phi0, p01);
                float h00 = Mth.clamp((p00.y / DIST - 0.01F) / 0.16F, 0.0F, 1.0F);
                float h10 = Mth.clamp((p10.y / DIST - 0.01F) / 0.16F, 0.0F, 1.0F);
                float h11 = Mth.clamp((p11.y / DIST - 0.01F) / 0.16F, 0.0F, 1.0F);
                float h01 = Mth.clamp((p01.y / DIST - 0.01F) / 0.16F, 0.0F, 1.0F);
                if (h00 <= 0.0F && h10 <= 0.0F && h11 <= 0.0F && h01 <= 0.0F) continue;

                buf.vertex(mat, p00.x, p00.y, p00.z).color(0.06F, 0.08F, 0.13F, peakAlpha * e0 * h00).endVertex();
                buf.vertex(mat, p10.x, p10.y, p10.z).color(0.06F, 0.08F, 0.13F, peakAlpha * e0 * h10).endVertex();
                buf.vertex(mat, p11.x, p11.y, p11.z).color(0.06F, 0.08F, 0.13F, peakAlpha * e1 * h11).endVertex();
                buf.vertex(mat, p01.x, p01.y, p01.z).color(0.06F, 0.08F, 0.13F, peakAlpha * e1 * h01).endVertex();
                any = true;
            }
        }
        if (any) {
            BufferUploader.drawWithShader(buf.end());
        } else {
            buf.end().release();
        }
    }

    private static void drawBow(Matrix4f mat, Vector3f axis, Vector3f u, Vector3f v,
                                float outerDeg, float innerDeg, float peakAlpha,
                                float[][] palette, boolean invertColors) {
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        boolean any = false;

        int bands = palette.length - 1;
        Vector3f p00 = new Vector3f(), p10 = new Vector3f(), p11 = new Vector3f(), p01 = new Vector3f();

        for (int b = 0; b < bands; b++) {
            float t0 = (float) b / bands;
            float t1 = (float) (b + 1) / bands;
            float rad0 = Mth.lerp(t0, outerDeg, innerDeg) * Mth.DEG_TO_RAD;
            float rad1 = Mth.lerp(t1, outerDeg, innerDeg) * Mth.DEG_TO_RAD;

            float edge0 = (float) Math.pow(Math.max(Mth.sin(t0 * Mth.PI), 0.0F), 0.72);
            float edge1 = (float) Math.pow(Math.max(Mth.sin(t1 * Mth.PI), 0.0F), 0.72);

            float[] c0 = palette[invertColors ? (bands - b) : b];
            float[] c1 = palette[invertColors ? (bands - b - 1) : (b + 1)];

            for (int s = 0; s < SEGMENTS; s++) {
                float phi0 = Mth.lerp((float) s / SEGMENTS, -Mth.HALF_PI * 1.15F, Mth.HALF_PI * 1.15F);
                float phi1 = Mth.lerp((float) (s + 1) / SEGMENTS, -Mth.HALF_PI * 1.15F, Mth.HALF_PI * 1.15F);

                conePoint(axis, u, v, rad0, phi0, p00);
                conePoint(axis, u, v, rad0, phi1, p10);
                conePoint(axis, u, v, rad1, phi1, p11);
                conePoint(axis, u, v, rad1, phi0, p01);

                float h00 = Mth.clamp((p00.y / DIST - 0.01F) / 0.16F, 0.0F, 1.0F);
                float h10 = Mth.clamp((p10.y / DIST - 0.01F) / 0.16F, 0.0F, 1.0F);
                float h11 = Mth.clamp((p11.y / DIST - 0.01F) / 0.16F, 0.0F, 1.0F);
                float h01 = Mth.clamp((p01.y / DIST - 0.01F) / 0.16F, 0.0F, 1.0F);
                if (h00 <= 0.0F && h10 <= 0.0F && h11 <= 0.0F && h01 <= 0.0F) {
                    continue;
                }

                buf.vertex(mat, p00.x, p00.y, p00.z).color(c0[0], c0[1], c0[2], peakAlpha * edge0 * h00).endVertex();
                buf.vertex(mat, p10.x, p10.y, p10.z).color(c0[0], c0[1], c0[2], peakAlpha * edge0 * h10).endVertex();
                buf.vertex(mat, p11.x, p11.y, p11.z).color(c1[0], c1[1], c1[2], peakAlpha * edge1 * h11).endVertex();
                buf.vertex(mat, p01.x, p01.y, p01.z).color(c1[0], c1[1], c1[2], peakAlpha * edge1 * h01).endVertex();
                any = true;
            }
        }
        if (any) {
            BufferUploader.drawWithShader(buf.end());
        } else {
            buf.end().release();
        }
    }

    private static void conePoint(Vector3f axis, Vector3f u, Vector3f v, float coneRad, float phi, Vector3f out) {
        float ca = Mth.cos(coneRad);
        float sa = Mth.sin(coneRad);
        float sp = Mth.sin(phi);
        float cp = Mth.cos(phi);
        out.set(
            (axis.x * ca + (u.x * sp + v.x * cp) * sa) * DIST,
            (axis.y * ca + (u.y * sp + v.y * cp) * sa) * DIST,
            (axis.z * ca + (u.z * sp + v.z * cp) * sa) * DIST
        );
    }

    private RainbowRenderer() {}
}
