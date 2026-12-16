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
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Physically oriented anti-solar double spectral rainbow rendered in the sky
 * after daytime rain showers (or during light sunshowers).
 * Primary arc sits at ~42 degrees around the anti-solar axis (red outside -> violet inside),
 * accompanied by a delicate inverted secondary arc at ~51 degrees.
 */
public final class RainbowRenderer {
    // 7 spectral stops from outer (red) to inner (violet)
    private static final float[][] SPECTRUM = {
        {1.00F, 0.18F, 0.16F},
        {1.00F, 0.54F, 0.14F},
        {1.00F, 0.92F, 0.22F},
        {0.22F, 0.90F, 0.36F},
        {0.18F, 0.78F, 0.98F},
        {0.28F, 0.42F, 1.00F},
        {0.64F, 0.24F, 0.96F}
    };

    private static final int SEGMENTS = 72;
    private static final float DIST = 190.0F;

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) {
            return;
        }
        if (!RainClientConfig.ENABLE_RAINBOW.get()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || !level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return;
        }

        float strength = ClientWeatherState.getRainbow();
        if (strength <= 0.01F) {
            return;
        }
        float pt = event.getPartialTick();
        float rain = ClientWeatherState.getEffectiveRainIntensity(pt);
        float exposure = ShelterAnalyzer.getExposure();
        if (exposure <= 0.08F) {
            return;
        }

        // Sun direction in Minecraft sky: sunAngle=0 is noon (+Y), 0.5*PI is sunset (-X), 1.5*PI is sunrise (+X)
        float sunAngle = level.getSunAngle(pt);
        float sunX = -Mth.sin(sunAngle);
        float sunY = Mth.cos(sunAngle);

        // Rainbow requires sun above horizon and below ~52 degrees (above ~42° primary drops below horizon)
        float sunElevDeg = (float) Math.toDegrees(Math.asin(Mth.clamp(sunY, -1.0F, 1.0F)));
        if (sunElevDeg < 2.0F || sunElevDeg > 48.0F) {
            return;
        }
        float elevFade = Mth.clamp((sunElevDeg - 2.0F) / 8.0F, 0.0F, 1.0F)
            * Mth.clamp((48.0F - sunElevDeg) / 14.0F, 0.0F, 1.0F);
        float rainFade = Mth.clamp(1.0F - rain * 1.45F, 0.15F, 1.0F);
        float masterAlpha = strength * elevFade * rainFade * Mth.clamp(exposure * 1.35F, 0.0F, 1.0F);
        if (masterAlpha <= 0.015F) {
            return;
        }

        // Anti-solar axis & orthonormal basis (u = horizontal tangent, v = upward tangent)
        Vector3f axis = new Vector3f(-sunX, -sunY, 0.0F).normalize();
        Vector3f u = new Vector3f(0.0F, 0.0F, 1.0F);
        Vector3f v = new Vector3f(u).cross(axis).normalize();
        if (v.y < 0.0F) {
            v.negate();
        }

        Matrix4f mat = event.getPoseStack().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        // Primary rainbow (outer 43.2 deg -> inner 40.0 deg)
        drawBow(mat, axis, u, v, 43.2F, 40.0F, masterAlpha * 0.34F, false);
        // Subtle inverted secondary rainbow (outer 53.2 deg violet -> inner 49.4 deg red)
        drawBow(mat, axis, u, v, 53.2F, 49.4F, masterAlpha * 0.13F, true);

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static void drawBow(Matrix4f mat, Vector3f axis, Vector3f u, Vector3f v,
                                float outerDeg, float innerDeg, float peakAlpha, boolean invertColors) {
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        boolean any = false;

        int bands = SPECTRUM.length - 1;
        Vector3f p00 = new Vector3f();
        Vector3f p10 = new Vector3f();
        Vector3f p11 = new Vector3f();
        Vector3f p01 = new Vector3f();

        for (int b = 0; b < bands; b++) {
            float t0 = (float) b / bands;
            float t1 = (float) (b + 1) / bands;
            float rad0 = Mth.lerp(t0, outerDeg, innerDeg) * Mth.DEG_TO_RAD;
            float rad1 = Mth.lerp(t1, outerDeg, innerDeg) * Mth.DEG_TO_RAD;

            // Soft feathered edges at outer red & inner violet borders
            float edge0 = Mth.sin(t0 * Mth.PI);
            float edge1 = Mth.sin(t1 * Mth.PI);
            edge0 = (float) Math.pow(Math.max(edge0, 0.0F), 0.72);
            edge1 = (float) Math.pow(Math.max(edge1, 0.0F), 0.72);

            float[] c0 = SPECTRUM[invertColors ? (bands - b) : b];
            float[] c1 = SPECTRUM[invertColors ? (bands - b - 1) : (b + 1)];

            for (int s = 0; s < SEGMENTS; s++) {
                float phi0 = Mth.lerp((float) s / SEGMENTS, -Mth.HALF_PI * 1.15F, Mth.HALF_PI * 1.15F);
                float phi1 = Mth.lerp((float) (s + 1) / SEGMENTS, -Mth.HALF_PI * 1.15F, Mth.HALF_PI * 1.15F);

                conePoint(axis, u, v, rad0, phi0, p00);
                conePoint(axis, u, v, rad0, phi1, p10);
                conePoint(axis, u, v, rad1, phi1, p11);
                conePoint(axis, u, v, rad1, phi0, p01);

                // Smoothly dissolve below/near the horizon so the arc rises softly out of the mist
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
