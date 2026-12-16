package com.realisticwind.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.realisticwind.RealisticWindMod;
import com.realisticwind.client.ClientWindState;
import com.realisticwind.client.WindShelterAnalyzer;
import com.realisticwind.config.WindClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;

/**
 * Renders silky, gently undulating 3D translucent wind ribbons drifting past the player
 * in open air during breezes, strong winds, and gusts (completely hidden deep underground).
 */
public class WindStreakRenderer {
    private static final ResourceLocation STREAK_TEX =
        new ResourceLocation(RealisticWindMod.MOD_ID, "textures/environment/wind_streak.png");

    private static final int MAX_STREAKS = 36;
    private static final int SEGMENTS = 10;

    private static final double[] SX = new double[MAX_STREAKS];
    private static final double[] SY = new double[MAX_STREAKS];
    private static final double[] SZ = new double[MAX_STREAKS];
    private static final float[] AGE = new float[MAX_STREAKS];
    private static final float[] LIFE = new float[MAX_STREAKS];
    private static final float[] LEN = new float[MAX_STREAKS];
    private static final float[] AMP = new float[MAX_STREAKS];
    private static final float[] PHASE = new float[MAX_STREAKS];
    private static final float[] WIDTH = new float[MAX_STREAKS];
    private static long lastTick = -1L;

    public static void clear() {
        for (int i = 0; i < MAX_STREAKS; i++) {
            LIFE[i] = 0.0F;
            AGE[i] = 0.0F;
        }
        lastTick = -1L;
    }

    @SubscribeEvent
    public void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            return;
        }
        if (!WindClientConfig.ENABLE_WIND_STREAKS.get()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || !level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return;
        }
        if (event.getCamera().getFluidInCamera() != FogType.NONE) {
            return;
        }
        float pt = event.getPartialTick();
        float spd = ClientWindState.getEffectiveSpeed(pt);
        float surf = WindShelterAnalyzer.getSurfaceProximity();
        if (spd < 0.30F || surf < 0.15F) {
            return;
        }

        Vec3 cam = event.getCamera().getPosition();
        float dirX = ClientWindState.getDirX(pt);
        float dirZ = ClientWindState.getDirZ(pt);
        float perpX = -dirZ;
        float perpZ = dirX;

        // Advance active ribbon positions once per game tick
        long gt = level.getGameTime();
        if (!mc.isPaused() && gt != lastTick) {
            lastTick = gt;
            int activeCap = Mth.clamp(Math.round((spd - 0.24F) * 26.0F), 4, MAX_STREAKS);
            float moveStep = 0.24F + spd * 0.42F;
            BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
            for (int i = 0; i < MAX_STREAKS; i++) {
                if (LIFE[i] > 0.0F) {
                    AGE[i] += 1.0F;
                    SX[i] += dirX * moveStep;
                    SZ[i] += dirZ * moveStep;
                    if (AGE[i] >= LIFE[i]) {
                        LIFE[i] = 0.0F;
                    }
                } else if (i < activeCap && level.random.nextFloat() < 0.22F) {
                    double ox = (level.random.nextDouble() - 0.5) * 34.0 - dirX * 10.0;
                    double oz = (level.random.nextDouble() - 0.5) * 34.0 - dirZ * 10.0;
                    double oy = (level.random.nextDouble() - 0.2) * 11.0;
                    double nx = cam.x + ox;
                    double ny = cam.y + oy;
                    double nz = cam.z + oz;
                    int ix = Mth.floor(nx), iz = Mth.floor(nz);
                    if (!level.hasChunkAt(mp.set(ix, Mth.floor(ny), iz))) continue;
                    int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, ix, iz);
                    if (ny < topY + 0.6) ny = topY + 0.8 + level.random.nextDouble() * 4.5;
                    SX[i] = nx;
                    SY[i] = ny;
                    SZ[i] = nz;
                    AGE[i] = 0.0F;
                    LIFE[i] = 22.0F + level.random.nextFloat() * 20.0F;
                    LEN[i] = 4.5F + spd * 3.2F + level.random.nextFloat() * 3.0F;
                    AMP[i] = 0.22F + level.random.nextFloat() * 0.36F;
                    PHASE[i] = level.random.nextFloat() * Mth.TWO_PI;
                    WIDTH[i] = 0.14F + level.random.nextFloat() * 0.14F;
                }
            }
        }

        // Biome tint: crisp white/silver, warm gold in sandstorms, icy pale blue in snow
        float sand = WindShelterAnalyzer.getSand();
        float snow = WindShelterAnalyzer.getSnow();
        float tr = Mth.lerp(sand, Mth.lerp(snow, 0.94F, 0.90F), 0.96F);
        float tg = Mth.lerp(sand, Mth.lerp(snow, 0.97F, 0.96F), 0.85F);
        float tb = Mth.lerp(sand, Mth.lerp(snow, 1.00F, 1.00F), 0.64F);

        // Gently dim streaks at night so they never glow unnaturally
        float skyDark = level.getSkyDarken(pt);
        float bright = Mth.clamp(0.42F + skyDark * 0.58F, 0.36F, 1.0F);
        tr *= bright;
        tg *= bright;
        tb *= bright;

        float baseAlpha = Mth.clamp((spd - 0.28F) * 0.22F, 0.0F, 0.34F) * surf
            * (0.78F + Math.max(sand, snow) * 0.32F);
        if (baseAlpha <= 0.01F) return;

        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        Matrix4f mat = pose.last().pose();

        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, STREAK_TEX);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);

        float moveStep = 0.24F + spd * 0.42F;
        for (int i = 0; i < MAX_STREAKS; i++) {
            if (LIFE[i] <= 0.0F) continue;
            float p = (AGE[i] + (mc.isPaused() ? 0.0F : pt)) / LIFE[i];
            if (p <= 0.0F || p >= 1.0F) continue;
            float env = Mth.sin(p * Mth.PI);
            float a = baseAlpha * env * env;
            if (a <= 0.008F) continue;

            double headX = SX[i] + (mc.isPaused() ? 0.0 : dirX * moveStep * pt) - cam.x;
            double headY = SY[i] - cam.y;
            double headZ = SZ[i] + (mc.isPaused() ? 0.0 : dirZ * moveStep * pt) - cam.z;

            // Fade streaks very close to camera to avoid harsh clipping
            double distSq = headX * headX + headY * headY + headZ * headZ;
            if (distSq < 9.0) {
                a *= (float) (distSq / 9.0);
            }
            if (a <= 0.006F) continue;

            float len = LEN[i];
            float amp = AMP[i];
            float ph = PHASE[i];
            float hw = WIDTH[i];

            for (int s = 0; s < SEGMENTS; s++) {
                float u0 = s / (float) SEGMENTS;
                float u1 = (s + 1) / (float) SEGMENTS;

                float d0 = (u0 - 0.5F) * len;
                float d1 = (u1 - 0.5F) * len;
                float w0 = Mth.sin(u0 * Mth.TWO_PI + ph + p * 3.0F) * amp;
                float w1 = Mth.sin(u1 * Mth.TWO_PI + ph + p * 3.0F) * amp;
                float y0 = Mth.cos(u0 * Mth.PI * 1.5F + ph) * amp * 0.45F;
                float y1 = Mth.cos(u1 * Mth.PI * 1.5F + ph) * amp * 0.45F;

                float x0 = (float) headX + dirX * d0 + perpX * w0;
                float z0 = (float) headZ + dirZ * d0 + perpZ * w0;
                float cy0 = (float) headY + y0;

                float x1 = (float) headX + dirX * d1 + perpX * w1;
                float z1 = (float) headZ + dirZ * d1 + perpZ * w1;
                float cy1 = (float) headY + y1;

                // Vertical ribbon + slight tilted cross thickness for clear 3D readability from any angle
                buf.vertex(mat, x0, cy0 - hw, z0).uv(u0, 1.0F).color(tr, tg, tb, a).endVertex();
                buf.vertex(mat, x1, cy1 - hw, z1).uv(u1, 1.0F).color(tr, tg, tb, a).endVertex();
                buf.vertex(mat, x1, cy1 + hw, z1).uv(u1, 0.0F).color(tr, tg, tb, a).endVertex();
                buf.vertex(mat, x0, cy0 + hw, z0).uv(u0, 0.0F).color(tr, tg, tb, a).endVertex();
            }
        }

        tess.end();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        pose.popPose();
    }
}
