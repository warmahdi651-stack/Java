package com.realisticrain.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.realisticrain.RealisticRainMod;
import com.realisticrain.client.ClientWeatherState;
import com.realisticrain.client.ShelterAnalyzer;
import com.realisticrain.config.RainClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Subtle, cinematic first-person camera-lens raindrop overlay:
 * - Droplets catch while exposed to rain (more heavily when looking upward!).
 * - Sliding droplets leave tiny micro-trail beads and coalesce/merge when they collide.
 * - Emerging from water or jumping into a puddle triggers a brief natural splash burst.
 * - Crosshair center stays gently clear so combat/building readability is never hurt.
 * - Lightning softly brightens lens bead rims; storms add a faint misty edge vignette.
 */
public final class ScreenDropletsRenderer {
    private static final ResourceLocation[] DROP_TEX = {
        RealisticRainMod.id("textures/gui/lens_drop_0.png"),
        RealisticRainMod.id("textures/gui/lens_drop_1.png"),
        RealisticRainMod.id("textures/gui/lens_drop_2.png")
    };
    private static final ResourceLocation VIGNETTE_TEX = RealisticRainMod.id("textures/gui/rain_vignette.png");

    private static final class Droplet {
        float x;       // normalized 0..1
        float y;       // normalized 0..1
        float vx;
        float vy;
        float size;    // pixels at 1x GUI scale
        float alpha;
        float maxLife;
        float age;
        int variant;
        float stickPhase;
        float trailAccum;
        boolean isTrail;
    }

    private static final List<Droplet> DROPLETS = new ArrayList<>(64);
    private static final List<Droplet> PENDING_TRAILS = new ArrayList<>(8);
    private static float vignetteAlpha = 0.0F;
    private static float lastYaw = 0.0F;
    private static boolean wasUnderwater = false;
    private static int pendingBurst = 0;

    public static void addSplashBurst(int count) {
        if (RainClientConfig.ENABLE_SCREEN_DROPLETS.get()) {
            pendingBurst = Math.min(18, pendingBurst + Math.max(0, count));
        }
    }

    public static void tick(Minecraft mc, Player player) {
        boolean submerged = player.isUnderWater() || mc.gameRenderer.getMainCamera().getFluidInCamera() != FogType.NONE;
        if (mc.isPaused() || player.isSpectator()) {
            vignetteAlpha = Mth.lerp(0.08F, vignetteAlpha, 0.0F);
            return;
        }
        if (submerged) {
            DROPLETS.clear();
            pendingBurst = 0;
            wasUnderwater = true;
            vignetteAlpha = Mth.lerp(0.14F, vignetteAlpha, 0.0F);
            return;
        }

        // Emerging from water briefly splashes glistening beads across the camera lens
        if (wasUnderwater) {
            wasUnderwater = false;
            if (RainClientConfig.ENABLE_WATER_EXIT_DROPLETS.get()
                && RainClientConfig.ENABLE_SCREEN_DROPLETS.get()
                && mc.options.getCameraType().isFirstPerson()) {
                pendingBurst = Math.min(20, pendingBurst + 12);
            }
        }

        float rain = ClientWeatherState.getEffectiveRainIntensity(1.0F);
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        boolean exposed = ShelterAnalyzer.isDirectlyUnderSky() || ShelterAnalyzer.getExposure() > 0.72F;

        // Smooth subtle storm vignette
        float targetVig = (RainClientConfig.ENABLE_STORM_VIGNETTE.get() && firstPerson && rain > 0.45F)
            ? Mth.clamp((rain - 0.45F) / 0.55F, 0.0F, 1.0F) * (0.25F + 0.75F * ShelterAnalyzer.getExposure()) * 0.42F
            : 0.0F;
        vignetteAlpha = Mth.lerp(0.05F, vignetteAlpha, targetVig);

        if (!RainClientConfig.ENABLE_SCREEN_DROPLETS.get() || !firstPerson) {
            DROPLETS.clear();
            pendingBurst = 0;
            return;
        }

        float yaw = player.getYRot();
        float dYaw = Mth.wrapDegrees(yaw - lastYaw);
        lastYaw = yaw;
        RandomSource rand = player.getRandom();
        int maxDrops = RainClientConfig.QUALITY_PRESET.get().maxLensDroplets;

        // Drain queued puddle/water-exit burst beads
        if (pendingBurst > 0) {
            int spawnNow = Math.min(pendingBurst, 6);
            pendingBurst -= spawnNow;
            for (int i = 0; i < spawnNow && DROPLETS.size() < maxDrops + 12; i++) {
                spawnDroplet(rand, 0.85F, false);
            }
        }

        // Spawn rate rises steeply when looking up into falling rain
        if (rain > 0.10F && exposed && DROPLETS.size() < maxDrops) {
            float pitch = player.getXRot(); // -90 straight up, +90 straight down
            float lookUpBoost = Mth.clamp((15.0F - pitch) / 70.0F, 0.12F, 1.65F);
            float spawnProb = rain * lookUpBoost * 0.65F;
            int attempts = pitch < -35.0F ? 2 : 1;
            for (int i = 0; i < attempts && DROPLETS.size() < maxDrops; i++) {
                if (rand.nextFloat() < spawnProb) {
                    spawnDroplet(rand, rain, false);
                }
            }
        }

        // Update droplets (slide, stretch, leave tiny micro-trails, evaporate faster indoors)
        PENDING_TRAILS.clear();
        float ageStep = exposed && rain > 0.08F ? 1.0F : 2.3F;
        Iterator<Droplet> it = DROPLETS.iterator();
        while (it.hasNext()) {
            Droplet d = it.next();
            d.age += ageStep;
            if (d.age >= d.maxLife || d.y > 1.08F) {
                it.remove();
                continue;
            }
            if (!d.isTrail) {
                float slip = 0.50F + 0.50F * Mth.sin(d.age * 0.24F + d.stickPhase);
                float dy = d.vy * (d.size > 13.5F ? slip * 1.55F : 0.72F);
                d.y += dy;
                d.x += Mth.clamp(-dYaw * 0.00055F, -0.006F, 0.006F) + d.vx;
                if (d.size > 16.0F && d.age > 14.0F && slip > 0.72F) {
                    d.variant = 2;
                    d.trailAccum += dy;
                    if (d.trailAccum > 0.042F && DROPLETS.size() + PENDING_TRAILS.size() < maxDrops + 14) {
                        d.trailAccum = 0.0F;
                        Droplet tr = new Droplet();
                        tr.x = d.x + (rand.nextFloat() - 0.5F) * 0.006F;
                        tr.y = d.y - 0.014F;
                        tr.size = 3.2F + rand.nextFloat() * 2.4F;
                        tr.alpha = d.alpha * 0.52F;
                        tr.maxLife = 16.0F + rand.nextFloat() * 14.0F;
                        tr.age = 0.0F;
                        tr.variant = 0;
                        tr.isTrail = true;
                        PENDING_TRAILS.add(tr);
                    }
                }
            } else {
                d.x += Mth.clamp(-dYaw * 0.00045F, -0.005F, 0.005F);
            }
        }
        DROPLETS.addAll(PENDING_TRAILS);

        // Coalesce/merge colliding droplets so big sliding beads grow heavier and accelerate naturally
        for (int i = 0; i < DROPLETS.size(); i++) {
            Droplet a = DROPLETS.get(i);
            if (a.isTrail || a.size < 10.0F) continue;
            for (int j = DROPLETS.size() - 1; j > i; j--) {
                Droplet b = DROPLETS.get(j);
                float dx = a.x - b.x;
                float dy = (a.y - b.y) * 0.6F;
                float thresh = (a.size + b.size) * 0.00072F;
                if (dx * dx + dy * dy < thresh * thresh) {
                    a.size = Math.min(26.0F, Mth.sqrt(a.size * a.size + b.size * b.size * 0.72F));
                    a.vy = Math.min(0.011F, a.vy + 0.0014F);
                    a.alpha = Math.min(0.86F, Math.max(a.alpha, b.alpha) + 0.08F);
                    a.maxLife = Math.min(130.0F, a.maxLife + 12.0F);
                    if (a.size > 15.5F) a.variant = 2;
                    DROPLETS.remove(j);
                }
            }
        }
    }

    private static void spawnDroplet(RandomSource rand, float intensity, boolean isTrail) {
        Droplet d = new Droplet();
        float sx = rand.nextFloat();
        float sy = rand.nextFloat() * 0.92F;
        // Gently bias away from exact crosshair center for clear aiming/building
        float cx = sx - 0.5F;
        float cy = sy - 0.5F;
        if (cx * cx + cy * cy < 0.018F && rand.nextFloat() < 0.78F) {
            sx = sx < 0.5F ? rand.nextFloat() * 0.34F : 0.66F + rand.nextFloat() * 0.34F;
        }
        d.x = sx;
        d.y = sy;
        d.size = 7.0F + rand.nextFloat() * (9.0F + intensity * 7.5F);
        d.alpha = 0.38F + rand.nextFloat() * 0.38F;
        d.maxLife = 45.0F + rand.nextFloat() * 68.0F;
        d.age = 0.0F;
        d.variant = d.size > 16.0F ? 1 : 0;
        d.stickPhase = rand.nextFloat() * Mth.TWO_PI;
        d.vy = d.size > 14.0F ? (0.0022F + rand.nextFloat() * 0.0032F) : (0.0004F + rand.nextFloat() * 0.0011F);
        d.vx = 0.0F;
        d.isTrail = isTrail;
        DROPLETS.add(d);
    }

    public static void onRenderOverlay(RenderGuiOverlayEvent.Post event) {
        if (!event.getOverlay().id().equals(VanillaGuiOverlay.VIGNETTE.id())) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !mc.options.getCameraType().isFirstPerson()) {
            return;
        }

        int sw = event.getWindow().getGuiScaledWidth();
        int sh = event.getWindow().getGuiScaledHeight();
        GuiGraphics gg = event.getGuiGraphics();
        Matrix4f mat = gg.pose().last().pose();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);

        if (vignetteAlpha > 0.01F) {
            RenderSystem.setShaderTexture(0, VIGNETTE_TEX);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, vignetteAlpha);
            gg.blit(VIGNETTE_TEX, 0, 0, 0, 0, sw, sh, sw, sh);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }

        if (!DROPLETS.isEmpty() && RainClientConfig.ENABLE_SCREEN_DROPLETS.get()) {
            // Re-bind POSITION_TEX_COLOR because GuiGraphics.blit above switches to POSITION_TEX
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            float opacityMul = RainClientConfig.SCREEN_DROPLET_OPACITY.get().floatValue();
            float pt = event.getPartialTick();
            float flash = ClientWeatherState.getLightningFlash(pt) * 0.35F * ShelterAnalyzer.getSurfaceProximity();
            float cr = Math.min(1.0F, 0.94F + flash);
            float cg = Math.min(1.0F, 0.97F + flash);
            float cb = 1.0F;

            Tesselator tess = Tesselator.getInstance();
            for (int v = 0; v < DROP_TEX.length; v++) {
                boolean any = false;
                RenderSystem.setShaderTexture(0, DROP_TEX[v]);
                BufferBuilder buf = tess.getBuilder();
                buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                for (Droplet d : DROPLETS) {
                    if (d.variant != v) continue;
                    float t = d.age / d.maxLife;
                    float fadeIn = Mth.clamp(d.age / 4.0F, 0.0F, 1.0F);
                    float fadeOut = Mth.clamp((1.0F - t) / 0.35F, 0.0F, 1.0F);
                    float a = Mth.clamp(d.alpha * fadeIn * fadeOut * opacityMul * (1.0F + flash * 0.65F), 0.0F, 0.88F);
                    if (a < 0.02F) continue;

                    float half = d.size * 0.5F;
                    float halfH = v == 2 ? half * 1.42F : (v == 1 ? half * 1.15F : half);
                    float px = d.x * sw;
                    float py = d.y * sh;

                    buf.vertex(mat, px - half, py + halfH, 0.0F).uv(0.0F, 1.0F).color(cr, cg, cb, a).endVertex();
                    buf.vertex(mat, px + half, py + halfH, 0.0F).uv(1.0F, 1.0F).color(cr, cg, cb, a).endVertex();
                    buf.vertex(mat, px + half, py - halfH, 0.0F).uv(1.0F, 0.0F).color(cr, cg, cb, a).endVertex();
                    buf.vertex(mat, px - half, py - halfH, 0.0F).uv(0.0F, 0.0F).color(cr, cg, cb, a).endVertex();
                    any = true;
                }
                if (any) {
                    BufferUploader.drawWithShader(buf.end());
                } else {
                    buf.end().release();
                }
            }
        }

        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }

    public static void clear() {
        DROPLETS.clear();
        PENDING_TRAILS.clear();
        vignetteAlpha = 0.0F;
        pendingBurst = 0;
        wasUnderwater = false;
    }

    private ScreenDropletsRenderer() {}
}
