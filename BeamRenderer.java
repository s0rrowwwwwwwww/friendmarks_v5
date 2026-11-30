package dev.friendmarks;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.ShaderProgramKeys;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Неоновый луч как на референсе: тонкое белое ядро, вокруг цветное свечение с мягкими краями
 * и искры, летящие вверх. Лента всегда повёрнута к камере, смешивание аддитивное (светится).
 */
public class BeamRenderer {

    private static final int SPARKLES = 10;

    public static void render(WorldRenderContext ctx) {
        ClientConfig cfg = ClientConfig.get();
        if (!cfg.pillarEnabled) return;

        List<Marker> list = FriendMarksClient.markers;
        MinecraftClient mc = MinecraftClient.getInstance();
        MatrixStack ms = ctx.matrixStack();
        if (list.isEmpty() || mc.world == null || ms == null) return;

        String dim = mc.world.getRegistryKey().getValue().toString();
        Vec3d cam = ctx.camera().getPos();

        RenderSystem.setShader(ShaderProgramKeys.POSITION_COLOR);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE); // аддитивное свечение
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);

        BufferBuilder bb = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

        ms.push();
        ms.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f mat = ms.peek().getPositionMatrix();

        double time = (System.currentTimeMillis() % 1_000_000L) / 1000.0;
        float outer = (float) Math.max(0.05, cfg.pillarWidth / 2.0); // внешнее свечение
        float inner = outer * 0.35f;                                  // цветное тело луча
        float core = outer * 0.12f;                                   // белое ядро
        float a = (float) Math.max(0.0, Math.min(1.0, cfg.pillarAlpha));
        float height = (float) cfg.pillarHeight;

        for (Marker m : list) {
            if (!m.dimension().equals(dim)) continue;

            int rgb = m.color();
            int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
            // тело луча — цвет метки, слегка осветлённый
            int ir = (r + 255) / 2 - (255 - r) / 8, ig = (g + 255) / 2 - (255 - g) / 8, ib = (b + 255) / 2 - (255 - b) / 8;
            ir = clamp(ir);
            ig = clamp(ig);
            ib = clamp(ib);

            float cx = m.x() + 0.5f, cz = m.z() + 0.5f;
            float y0 = m.y();
            float y1 = y0 + height;

            // направление «вправо» относительно камеры, чтобы лента смотрела на игрока
            double dx = cx - cam.x, dz = cz - cam.z;
            double len = Math.sqrt(dx * dx + dz * dz);
            float px = len < 0.01 ? 1f : (float) (-dz / len);
            float pz = len < 0.01 ? 0f : (float) (dx / len);

            ribbon(bb, mat, cx, cz, px, pz, outer, y0, y1, r, g, b, (int) (255 * a * 0.45f));
            ribbon(bb, mat, cx, cz, px, pz, inner, y0, y1, ir, ig, ib, (int) (255 * a * 0.85f));
            ribbon(bb, mat, cx, cz, px, pz, core, y0, y1, 255, 255, 255, (int) (255 * a));

            // искры, поднимающиеся вдоль луча
            float s = 0.05f;
            for (int i = 0; i < SPARKLES; i++) {
                float yy = y0 + (float) ((time * 6.0 + i * height / SPARKLES) % height);
                float off = (float) (Math.sin(i * 7.31 + m.x() * 0.37 + m.z() * 0.11) * outer * 0.6);
                float sx = cx + px * off, sz = cz + pz * off;
                int sa = (int) (230 * a);
                bb.vertex(mat, sx - px * s, yy - s, sz - pz * s).color(255, 255, 255, sa);
                bb.vertex(mat, sx + px * s, yy - s, sz + pz * s).color(255, 255, 255, sa);
                bb.vertex(mat, sx + px * s, yy + s, sz + pz * s).color(255, 255, 255, sa);
                bb.vertex(mat, sx - px * s, yy + s, sz - pz * s).color(255, 255, 255, sa);
            }
        }

        ms.pop();

        BuiltBuffer built = bb.endNullable();
        if (built != null) BufferRenderer.drawWithGlobalProgram(built);

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    /** Вертикальная лента: по центру яркая, к краям прозрачная (мягкое свечение). */
    private static void ribbon(BufferBuilder bb, Matrix4f mat, float cx, float cz, float px, float pz, float hw,
                               float y0, float y1, int r, int g, int b, int aCenter) {
        float lx = cx - px * hw, lz = cz - pz * hw;
        float rx = cx + px * hw, rz = cz + pz * hw;

        bb.vertex(mat, lx, y0, lz).color(r, g, b, 0);
        bb.vertex(mat, cx, y0, cz).color(r, g, b, aCenter);
        bb.vertex(mat, cx, y1, cz).color(r, g, b, aCenter);
        bb.vertex(mat, lx, y1, lz).color(r, g, b, 0);

        bb.vertex(mat, cx, y0, cz).color(r, g, b, aCenter);
        bb.vertex(mat, rx, y0, rz).color(r, g, b, 0);
        bb.vertex(mat, rx, y1, rz).color(r, g, b, 0);
        bb.vertex(mat, cx, y1, cz).color(r, g, b, aCenter);
    }
}
