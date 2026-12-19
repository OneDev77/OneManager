package com.onemanager.client.gui.components;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.onemanager.OneManager;
import com.onemanager.client.gui.UiSoundHelper;
import com.onemanager.client.gui.faction.FactionColorTheme;
import com.onemanager.client.gui.faction.InfluenceBoardPanelBuilder;
import io.wispforest.owo.ui.base.BaseComponent;
import io.wispforest.owo.ui.core.CursorStyle;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Renders the circular influence donut chart with faction-colored arcs, neutral gray arc,
 * pixelated villager icon + total resident count, hover tooltips (no numbers on segments),
 * click-to-inspect on faction arcs, and Pass-3 exploded pie-slice spotlight rendering.
 */
public class InfluenceDonutChartComponent extends BaseComponent {
    private static final List<ClientTooltipComponent> EMPTY_TOOLTIP = Collections.emptyList();
    private static final ResourceLocation VILLAGER_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/entity/villager/villager.png");

    public record Segment(
            UUID factionId,
            String name,
            int colorRgb,
            int npcCount,
            int percent,
            double share,
            boolean dominant,
            boolean neutral
    ) {}

    private record ArcSpan(Segment segment, double startAngle, double endAngle) {}

    private final List<Segment> segments;
    private final List<ArcSpan> arcs = new ArrayList<>();
    private final int size;
    private final int totalNpcCount;
    private final Consumer<UUID> onFactionClick;
    private final float outerRadius;
    private final float innerRadius;

    private Segment hoveredSegment = null;
    private UUID spotlightFactionId = null;
    private float spotlightProgress = 0.0f;

    public InfluenceDonutChartComponent(List<Segment> segments, int size, int totalNpcCount, Consumer<UUID> onFactionClick) {
        this.segments = segments != null ? segments : Collections.emptyList();
        this.size = Math.max(140, size);
        this.totalNpcCount = Math.max(0, totalNpcCount);
        this.onFactionClick = onFactionClick;
        this.outerRadius = (this.size / 2.0f) - 10.0f;
        this.innerRadius = this.outerRadius * 0.56f;
        this.sizing(Sizing.fixed(this.size), Sizing.fixed(this.size));
        this.tooltip(EMPTY_TOOLTIP);
        computeArcs();
    }

    public void setSpotlightState(UUID factionId, float progress) {
        this.spotlightFactionId = factionId;
        this.spotlightProgress = Math.max(0.0f, Math.min(1.0f, progress));
    }

    private void computeArcs() {
        arcs.clear();
        double totalShare = 0.0;
        for (Segment s : segments) {
            if (s.share() > 0.0) {
                totalShare += s.share();
            }
        }
        if (totalShare <= 0.0) return;

        // Start at 12 o'clock (-PI/2) and sweep clockwise (+angle in screen Y-down coords)
        double angle = -Math.PI / 2.0;
        for (Segment s : segments) {
            if (s.share() <= 0.0) continue;
            double sweep = (s.share() / totalShare) * (Math.PI * 2.0);
            arcs.add(new ArcSpan(s, angle, angle + sweep));
            angle += sweep;
        }
    }

    /**
     * Queries which non-neutral faction arc is under the given screen coordinates.
     * Safe to invoke before super.draw() so the spotlight container can skip Pass 1 on the hovered arc.
     */
    public UUID computeHoveredFactionId(int mouseX, int mouseY) {
        float cx = this.x + this.size / 2.0f;
        float cy = this.y + this.size / 2.0f;
        updateHover(mouseX, mouseY, cx, cy);
        if (hoveredSegment != null && !hoveredSegment.neutral() && hoveredSegment.factionId() != null) {
            return hoveredSegment.factionId();
        }
        return null;
    }

    @Override
    public boolean shouldDrawTooltip(double mouseX, double mouseY) {
        return hoveredSegment != null;
    }

    @Override
    public void drawTooltip(OwoUIDrawContext context, int mouseX, int mouseY, float partialTicks, float delta) {
        if (hoveredSegment == null) return;

        List<Component> lines = new ArrayList<>();
        if (hoveredSegment.neutral()) {
            lines.add(Component.literal("Нейтральные жители").withStyle(ChatFormatting.GRAY));
        } else {
            int col = hoveredSegment.colorRgb();
            lines.add(Component.literal(hoveredSegment.name()).withStyle(st -> st.withColor(col)));
        }
        lines.add(Component.literal("Влияние: " + hoveredSegment.percent() + "%").withStyle(ChatFormatting.WHITE));
        lines.add(Component.literal("Жителей: " + hoveredSegment.npcCount()).withStyle(ChatFormatting.GRAY));
        if (hoveredSegment.dominant()) {
            lines.add(Component.literal("Доминирующая фракция").withStyle(ChatFormatting.GOLD));
        }

        Font font = Minecraft.getInstance().font;
        context.pose().pushPose();
        context.pose().translate(0.0F, 0.0F, 800.0F);
        RenderSystem.disableDepthTest();
        context.renderComponentTooltip(font, lines, mouseX, mouseY);
        context.flush();
        RenderSystem.enableDepthTest();
        context.pose().popPose();
    }

    @Override
    public boolean onMouseDown(double mouseX, double mouseY, int button) {
        if (button == 0 && onFactionClick != null) {
            UUID clickedId = computeHoveredFactionId((int) Math.round(this.x + mouseX), (int) Math.round(this.y + mouseY));
            if (clickedId != null) {
                UiSoundHelper.playButtonClick();
                onFactionClick.accept(clickedId);
                return true;
            }
        }
        return super.onMouseDown(mouseX, mouseY, button);
    }

    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTicks, float delta) {
        float cx = this.x + this.size / 2.0f;
        float cy = this.y + this.size / 2.0f;

        updateHover(mouseX, mouseY, cx, cy);
        boolean overClickableFaction = hoveredSegment != null && !hoveredSegment.neutral() && hoveredSegment.factionId() != null;
        this.cursorStyle(overClickableFaction ? CursorStyle.HAND : CursorStyle.POINTER);

        // Flush buffered GuiGraphics geometry before issuing direct Tesselator draws
        context.flush();

        Matrix4f mat = context.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        if (arcs.isEmpty()) {
            drawAnnulusArc(mat, cx, cy, innerRadius, outerRadius, -Math.PI / 2.0, Math.PI * 1.5, 0xFF282D38);
        } else {
            for (ArcSpan arc : arcs) {
                if (spotlightFactionId != null && spotlightProgress > 0.01f
                        && !arc.segment().neutral()
                        && spotlightFactionId.equals(arc.segment().factionId())) {
                    // Skip the spotlighted arc completely in Pass 1 (no fill and no ring outline!)
                    continue;
                }
                int argb = 0xFF000000 | (arc.segment().colorRgb() & 0xFFFFFF);
                if (hoveredSegment == arc.segment() && arc.segment().neutral()) {
                    argb = 0xFF000000 | FactionColorTheme.blendRgb(arc.segment().colorRgb(), 0xFFFFFF, 0.16f);
                }
                drawAnnulusArc(mat, cx, cy, innerRadius, outerRadius, arc.startAngle(), arc.endAngle(), argb);
                // Per-arc thin dark edges strictly within [startAngle, endAngle]
                drawAnnulusArc(mat, cx, cy, outerRadius - 1.2f, outerRadius, arc.startAngle(), arc.endAngle(), 0xCC0A0C10);
                drawAnnulusArc(mat, cx, cy, innerRadius, innerRadius + 1.2f, arc.startAngle(), arc.endAngle(), 0xCC0A0C10);
            }
        }

        // Draw villager head portrait + total resident count inside donut core
        int iconSize = innerRadius >= 52.0f ? 22 : 16;
        float numScale = 1.4f;
        int blockH = iconSize + 5 + Math.round(9 * numScale);
        int iconX = Math.round(cx - iconSize / 2.0f);
        int iconY = Math.round(cy - blockH / 2.0f);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        // Vanilla 64x64 villager face front (u=8, v=9, 8x8)
        context.blit(VILLAGER_TEXTURE, iconX, iconY, iconSize, iconSize, 8, 9, 8, 8, 64, 64);
        // Vanilla 64x64 villager nose overlay (u=26, v=2, 2x4) centered on lower face
        int noseW = Math.max(2, Math.round(iconSize * 0.25f));
        int noseH = Math.max(2, Math.round(iconSize * 0.44f));
        int noseX = iconX + (iconSize - noseW) / 2;
        int noseY = iconY + Math.round(iconSize * 0.50f);
        context.blit(VILLAGER_TEXTURE, noseX, noseY, noseW, noseH, 26, 2, 2, 4, 64, 64);

        Font font = Minecraft.getInstance().font;
        if (font != null) {
            String countStr = String.valueOf(totalNpcCount);
            int textW = font.width(countStr);
            float drawX = cx - (textW * numScale) / 2.0f;
            float drawY = iconY + iconSize + 5.0f;

            context.pose().pushPose();
            context.pose().translate(drawX, drawY, 0.0f);
            context.pose().scale(numScale, numScale, 1.0f);
            context.drawString(font, countStr, 0, 0, 0xFFFFFFFF, false);
            context.pose().popPose();
        }
    }

    /**
     * Pass-3 spotlight rendering: draws ONE clean exploded pie slice for the hovered faction above the dimmed board.
     */
    public void drawSpotlightArc(OwoUIDrawContext context, UUID factionId, float popProgress) {
        if (factionId == null || popProgress <= 0.01f) return;
        ArcSpan target = null;
        for (ArcSpan arc : arcs) {
            if (!arc.segment().neutral() && factionId.equals(arc.segment().factionId())) {
                target = arc;
                break;
            }
        }
        if (target == null) return;

        // Ensure Pass 2 dim scrim is flushed BEFORE drawing the spotlighted slice
        context.flush();

        float cx = this.x + this.size / 2.0f;
        float cy = this.y + this.size / 2.0f;
        double midAngle = (target.startAngle() + target.endAngle()) / 2.0;
        float offX = (float) (Math.cos(midAngle) * 5.0 * popProgress);
        float offY = (float) (Math.sin(midAngle) * 5.0 * popProgress);

        float rIn = innerRadius - 1.5f * popProgress;
        float rOut = outerRadius + 3.5f * popProgress;

        int rgb = target.segment().colorRgb() & 0xFFFFFF;
        int fillArgb = 0xFF000000 | FactionColorTheme.blendRgb(rgb, 0xFFFFFF, 0.14f * popProgress);
        int rimArgb = FactionColorTheme.fromRgb(rgb).dominantGlowArgb();

        Matrix4f mat = context.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        drawAnnulusArc(mat, cx + offX, cy + offY, rIn, rOut, target.startAngle(), target.endAngle(), fillArgb);
        drawAnnulusArc(mat, cx + offX, cy + offY, rOut - 1.5f, rOut, target.startAngle(), target.endAngle(), rimArgb);
        drawAnnulusArc(mat, cx + offX, cy + offY, rIn, rIn + 1.2f, target.startAngle(), target.endAngle(), 0xEE0A0C10);
    }

    private void updateHover(int mouseX, int mouseY, float cx, float cy) {
        if (arcs.isEmpty()) {
            hoveredSegment = null;
            return;
        }

        // First check spotlighted slice in its exploded position so hover stays rock solid
        if (spotlightFactionId != null && spotlightProgress > 0.01f) {
            for (ArcSpan arc : arcs) {
                if (!arc.segment().neutral() && spotlightFactionId.equals(arc.segment().factionId())) {
                    double midAngle = (arc.startAngle() + arc.endAngle()) / 2.0;
                    float offX = (float) (Math.cos(midAngle) * 5.0 * spotlightProgress);
                    float offY = (float) (Math.sin(midAngle) * 5.0 * spotlightProgress);
                    float rIn = innerRadius - 1.5f * spotlightProgress;
                    float rOut = outerRadius + 3.5f * spotlightProgress;
                    if (isPointInArc(mouseX, mouseY, cx + offX, cy + offY, rIn, rOut, arc)) {
                        hoveredSegment = arc.segment();
                        return;
                    }
                    break;
                }
            }
        }

        hoveredSegment = null;
        for (ArcSpan arc : arcs) {
            if (isPointInArc(mouseX, mouseY, cx, cy, innerRadius, outerRadius, arc)) {
                hoveredSegment = arc.segment();
                break;
            }
        }
    }

    private static boolean isPointInArc(int mouseX, int mouseY, float cx, float cy, float rIn, float rOut, ArcSpan arc) {
        float dx = mouseX - cx;
        float dy = mouseY - cy;
        float dist = (float) Math.hypot(dx, dy);
        if (dist < rIn || dist > rOut) {
            return false;
        }
        double angle = Math.atan2(dy, dx);
        while (angle < -Math.PI / 2.0) angle += Math.PI * 2.0;
        while (angle >= Math.PI * 1.5) angle -= Math.PI * 2.0;
        return angle >= arc.startAngle() && angle <= arc.endAngle();
    }

    private static void drawAnnulusArc(Matrix4f mat, float cx, float cy, float rIn, float rOut, double startAngle, double endAngle, int argb) {
        double sweep = endAngle - startAngle;
        if (sweep <= 0.0001) return;

        int steps = Math.max(4, (int) Math.ceil(sweep / Math.toRadians(3.0)));
        int a = (argb >> 24) & 0xFF;
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder bb = tess.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i <= steps; i++) {
            double ang = startAngle + sweep * (i / (double) steps);
            float cos = (float) Math.cos(ang);
            float sin = (float) Math.sin(ang);
            bb.addVertex(mat, cx + cos * rOut, cy + sin * rOut, 0.0f).setColor(r, g, b, a);
            bb.addVertex(mat, cx + cos * rIn, cy + sin * rIn, 0.0f).setColor(r, g, b, a);
        }
        BufferUploader.drawWithShader(bb.buildOrThrow());
    }
}
