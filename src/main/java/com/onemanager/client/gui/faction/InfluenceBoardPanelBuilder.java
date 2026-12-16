package com.onemanager.client.gui.faction;

import com.onemanager.OneManager;
import com.onemanager.client.gui.UiSoundHelper;
import com.onemanager.client.gui.components.FactionLogoComponent;
import com.onemanager.client.gui.components.InfluenceDonutChartComponent;
import com.onemanager.client.gui.components.ScaledLabelComponent;
import com.onemanager.client.gui.components.SpotlightHoverEffect;
import com.onemanager.client.gui.components.TextureIconComponent;
import com.onemanager.client.gui.components.VillagerHeadCellComponent;
import com.onemanager.data.CharacterWorldData;
import com.onemanager.faction.FactionData;
import com.onemanager.faction.FactionManager;
import com.onemanager.faction.NpcVillagerEntry;
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.OverlayContainer;
import io.wispforest.owo.ui.container.ScrollContainer;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.CursorStyle;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Builds the "Доска Влияния" sub-tab:
 * - Pinned top title "Влияние фракций"
 * - Responsive resident villager heads grid (max 3 rows, framed by faction color, click for Dossier)
 * - Shifted-down (+15px) influence donut chart + top-4 corner faction groups
 * - 3-pass color-tinted spotlight hover synchronized across villager cells, corner groups, and donut arcs
 */
public final class InfluenceBoardPanelBuilder {
    public static final ResourceLocation TEXTURE_VILLAGER_ICON = ResourceLocation.fromNamespaceAndPath(
            OneManager.MOD_ID, "textures/gui/factions/villager_icon.png"
    );

    private static final int BOARD_SHIFT_DOWN_PX = 15;
    private static final int DONUT_SIZE = 228;
    private static final int GRID_MAX_WIDTH = 580;

    private InfluenceBoardPanelBuilder() {}

    public static FactionManager.VillagerGridLayout computeVillagerGridLayout(int villagerCount, int maxWidthPx) {
        return FactionManager.computeVillagerGridLayout(villagerCount, maxWidthPx);
    }

    public static FlowLayout build(
            CharacterWorldData worldData,
            ScrollContainer.Scrollbar scrollbar,
            Consumer<UUID> onInspectFaction,
            Function<FlowLayout, OverlayContainer<FlowLayout>> modalOpener
    ) {
        if (worldData == null) {
            FlowLayout empty = Containers.verticalFlow(Sizing.fill(100), Sizing.fill(100));
            empty.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
            empty.child(Components.label(Component.literal("Данные мира недоступны").withStyle(ChatFormatting.GRAY)));
            return empty;
        }

        List<FactionData> sorted = FactionManager.getFactionsSortedByInfluence(worldData);
        Set<UUID> dominantIds = FactionManager.getDominantFactionIds(worldData);
        int totalNpc = FactionManager.getEffectiveTotalNpcPopulation(worldData);
        int neutralNpc = Math.max(0, worldData.getNeutralNpcCount());

        Map<UUID, FactionData> factionById = new HashMap<>();
        Map<UUID, Integer> factionOrderMap = new HashMap<>();
        Map<UUID, Integer> factionColorMap = new HashMap<>();
        for (int i = 0; i < sorted.size(); i++) {
            FactionData f = sorted.get(i);
            factionById.put(f.getId(), f);
            factionOrderMap.put(f.getId(), i);
            factionColorMap.put(f.getId(), f.getColorRgb() & 0xFFFFFF);
        }

        // Build donut segments
        List<InfluenceDonutChartComponent.Segment> segments = new ArrayList<>();
        for (FactionData f : sorted) {
            double share = FactionManager.getInfluenceShare(worldData, f);
            if (share > 0.0) {
                int pct = FactionManager.getInfluencePercent(worldData, f);
                boolean dom = dominantIds.contains(f.getId());
                segments.add(new InfluenceDonutChartComponent.Segment(
                        f.getId(), f.getName(), f.getColorRgb(), f.getRecruitedNpcCount(), pct, share, dom, false
                ));
            }
        }
        if (neutralNpc > 0 && totalNpc > 0) {
            double neutralShare = neutralNpc / (double) totalNpc;
            int neutralPct = FactionManager.getNeutralPercent(worldData);
            segments.add(new InfluenceDonutChartComponent.Segment(
                    null, "Нейтральные жители", 0xD0D4DC, neutralNpc, neutralPct, neutralShare, false, true
            ));
        }

        InfluenceDonutChartComponent chart = new InfluenceDonutChartComponent(segments, DONUT_SIZE, totalNpc, onInspectFaction);
        List<FactionSpotlightGroup> cornerGroups = new ArrayList<>();
        List<VillagerHeadCellComponent> villagerCells = new ArrayList<>();

        FlowLayout boardContent = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        boardContent.horizontalAlignment(HorizontalAlignment.CENTER);
        boardContent.padding(Insets.of(4, 6, 4, 4));
        boardContent.gap(6);
        boardContent.allowOverflow(true);

        // 1. Pinned Top Title ONLY (NO BOLD!)
        ScaledLabelComponent headerLbl = new ScaledLabelComponent(
                Component.literal("Влияние фракций").withStyle(ChatFormatting.WHITE),
                1.4f,
                0xFFFFFFFF,
                true
        );
        headerLbl.sizing(Sizing.fill(100), Sizing.fixed(16));
        boardContent.child(headerLbl);

        // 2. Responsive Villager Heads Grid (max 3 rows) between title and donut board
        List<NpcVillagerEntry> villagers = new ArrayList<>(worldData.getNpcVillagers());
        int fallbackOrder = sorted.size();
        villagers.sort(Comparator.comparingInt((NpcVillagerEntry v) ->
                v.getFactionId() != null ? factionOrderMap.getOrDefault(v.getFactionId(), fallbackOrder) : fallbackOrder + 1));

        FactionManager.VillagerGridLayout gridLayout = computeVillagerGridLayout(villagers.size(), GRID_MAX_WIDTH);
        if (gridLayout.rows() > 0 && gridLayout.cols() > 0) {
            FlowLayout gridWrapper = Containers.verticalFlow(Sizing.content(), Sizing.content());
            gridWrapper.horizontalAlignment(HorizontalAlignment.CENTER);
            gridWrapper.gap(gridLayout.gap());
            gridWrapper.allowOverflow(true);

            int idx = 0;
            for (int r = 0; r < gridLayout.rows() && idx < villagers.size(); r++) {
                FlowLayout rowFlow = Containers.horizontalFlow(Sizing.content(), Sizing.content());
                rowFlow.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
                rowFlow.gap(gridLayout.gap());
                rowFlow.allowOverflow(true);
                for (int c = 0; c < gridLayout.cols() && idx < villagers.size(); c++) {
                    NpcVillagerEntry villager = villagers.get(idx++);
                    FactionData ownerFaction = villager.getFactionId() != null ? factionById.get(villager.getFactionId()) : null;
                    int frameRgb = ownerFaction != null
                            ? (ownerFaction.getColorRgb() & 0xFFFFFF)
                            : SpotlightHoverEffect.DEFAULT_NEUTRAL_TINT_RGB;

                    VillagerHeadCellComponent cell = new VillagerHeadCellComponent(
                            villager,
                            frameRgb,
                            gridLayout.cellSize(),
                            () -> openVillagerDossierModal(worldData, villager, ownerFaction, modalOpener, onInspectFaction)
                    );
                    villagerCells.add(cell);
                    rowFlow.child(cell);
                }
                gridWrapper.child(rowFlow);
            }
            boardContent.child(gridWrapper);
        }

        // 3. Main 3-column board shifted down by ~15px below the villager grid
        FlowLayout boardRow = Containers.horizontalFlow(Sizing.content(), Sizing.content());
        boardRow.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
        boardRow.gap(20);
        boardRow.margins(Insets.top(BOARD_SHIFT_DOWN_PX));
        boardRow.allowOverflow(true);

        FactionData topLeft = sorted.size() > 0 ? sorted.get(0) : null;
        FactionData topRight = sorted.size() > 1 ? sorted.get(1) : null;
        FactionData bottomLeft = sorted.size() > 2 ? sorted.get(2) : null;
        FactionData bottomRight = sorted.size() > 3 ? sorted.get(3) : null;

        FlowLayout leftCol = Containers.verticalFlow(Sizing.fixed(168), Sizing.content());
        leftCol.horizontalAlignment(HorizontalAlignment.CENTER);
        leftCol.verticalAlignment(VerticalAlignment.CENTER);
        leftCol.gap(16);
        leftCol.allowOverflow(true);
        if (topLeft != null) {
            FactionSpotlightGroup g = createCornerGroup(worldData, topLeft, dominantIds.contains(topLeft.getId()), onInspectFaction);
            cornerGroups.add(g);
            leftCol.child(g);
        }
        if (bottomLeft != null) {
            FactionSpotlightGroup g = createCornerGroup(worldData, bottomLeft, dominantIds.contains(bottomLeft.getId()), onInspectFaction);
            cornerGroups.add(g);
            leftCol.child(g);
        }
        boardRow.child(leftCol);

        boardRow.child(chart);

        FlowLayout rightCol = Containers.verticalFlow(Sizing.fixed(168), Sizing.content());
        rightCol.horizontalAlignment(HorizontalAlignment.CENTER);
        rightCol.verticalAlignment(VerticalAlignment.CENTER);
        rightCol.gap(16);
        rightCol.allowOverflow(true);
        if (topRight != null) {
            FactionSpotlightGroup g = createCornerGroup(worldData, topRight, dominantIds.contains(topRight.getId()), onInspectFaction);
            cornerGroups.add(g);
            rightCol.child(g);
        }
        if (bottomRight != null) {
            FactionSpotlightGroup g = createCornerGroup(worldData, bottomRight, dominantIds.contains(bottomRight.getId()), onInspectFaction);
            cornerGroups.add(g);
            rightCol.child(g);
        }
        boardRow.child(rightCol);

        boardContent.child(boardRow);

        SpotlightBoardContainer root = new SpotlightBoardContainer(chart, cornerGroups, villagerCells, factionColorMap);
        root.allowOverflow(true);

        if (sorted.size() > 4) {
            boardContent.child(Components.box(Sizing.fill(90), Sizing.fixed(1)).color(Color.ofRgb(0xFF222630)).margins(Insets.top(6)));
            boardContent.child(Components.label(
                    Component.literal("Остальные фракции (" + (sorted.size() - 4) + ")").withStyle(ChatFormatting.GRAY)
            ));
            FlowLayout overflowList = Containers.verticalFlow(Sizing.fill(90), Sizing.content());
            overflowList.gap(4);
            for (int i = 4; i < sorted.size(); i++) {
                FactionData f = sorted.get(i);
                overflowList.child(createOverflowRow(worldData, f, dominantIds.contains(f.getId()), onInspectFaction));
            }
            boardContent.child(overflowList);

            ScrollContainer<FlowLayout> scroll = Containers.verticalScroll(Sizing.fill(100), Sizing.fill(100), boardContent);
            if (scrollbar != null) {
                scroll.scrollbar(scrollbar);
            }
            scroll.scrollbarThiccness(4);
            root.setScrollContainer(scroll);
            root.alignment(HorizontalAlignment.CENTER, VerticalAlignment.TOP);
            root.child(scroll);
        } else {
            root.alignment(HorizontalAlignment.CENTER, VerticalAlignment.TOP);
            root.child(boardContent);
        }

        return root;
    }

    private static FactionSpotlightGroup createCornerGroup(
            CharacterWorldData worldData,
            FactionData faction,
            boolean dominant,
            Consumer<UUID> onInspectFaction
    ) {
        FactionColorTheme theme = FactionColorTheme.fromRgb(faction.getColorRgb());
        int pct = FactionManager.getInfluencePercent(worldData, faction);
        int npcCount = faction.getRecruitedNpcCount();

        FactionSpotlightGroup group = new FactionSpotlightGroup(faction.getId(), onInspectFaction);
        group.horizontalAlignment(HorizontalAlignment.CENTER);
        group.gap(5);

        // 1. Frameless cropped symbol/logo (60x60)
        group.child(new FactionLogoComponent(
                faction.getId(), faction.getLogoHash(), faction.getName(), faction.getColorRgb(), 60, false
        ));

        // 2. Centered Faction Name (NO BOLD, scaled slightly larger)
        ScaledLabelComponent nameLbl = new ScaledLabelComponent(
                Component.literal(faction.getName()).withStyle(ChatFormatting.WHITE),
                1.1f,
                0xFFFFFFFF,
                true
        );
        nameLbl.sizing(Sizing.fixed(160), Sizing.fixed(12));
        group.child(nameLbl);

        // 3. Bottom stats row: [% box] + [villager_icon + count]
        FlowLayout statsRow = Containers.horizontalFlow(Sizing.content(), Sizing.content());
        statsRow.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
        statsRow.gap(6);

        FlowLayout pctBox = Containers.horizontalFlow(Sizing.fixed(48), Sizing.fixed(20));
        pctBox.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
        int pctBg = dominant ? theme.panelBgArgb() : 0xFF181B23;
        int pctBorder = dominant ? theme.accentArgb() : 0xFF3E4554;
        pctBox.surface(Surface.flat(pctBg).and(Surface.outline(pctBorder)));
        int pctTextCol = dominant ? theme.dominantGlowArgb() : 0xFFFFFFFF;
        pctBox.child(Components.label(Component.literal(pct + "%").withColor(pctTextCol)));
        statsRow.child(pctBox);

        FlowLayout npcBox = Containers.horizontalFlow(Sizing.content(), Sizing.fixed(20));
        npcBox.surface(Surface.flat(0xFF181B23).and(Surface.outline(0xFF3E4554)));
        npcBox.padding(Insets.horizontal(6));
        npcBox.verticalAlignment(VerticalAlignment.CENTER);
        npcBox.gap(4);
        npcBox.child(new TextureIconComponent(TEXTURE_VILLAGER_ICON, 0, 0, 16, 16, 16, 16, 14, 14));
        npcBox.child(Components.label(Component.literal(String.valueOf(npcCount)).withStyle(ChatFormatting.WHITE)));
        statsRow.child(npcBox);

        group.child(statsRow);
        return group;
    }

    /**
     * Frameless clickable faction element group (logo + name + stats row) supporting Pass-3 spotlight rendering.
     */
    private static final class FactionSpotlightGroup extends FlowLayout {
        final UUID factionId;
        private final Consumer<UUID> onInspectFaction;
        private boolean skipNormalDraw = false;

        FactionSpotlightGroup(UUID factionId, Consumer<UUID> onInspectFaction) {
            super(Sizing.fixed(164), Sizing.content(), Algorithm.VERTICAL);
            this.factionId = factionId;
            this.onInspectFaction = onInspectFaction;
            this.surface(Surface.BLANK);
            this.padding(Insets.of(4));
            this.cursorStyle(CursorStyle.HAND);
            this.allowOverflow(true);

            this.mouseDown().subscribe((mx, my, button) -> {
                if (button == 0 && this.onInspectFaction != null) {
                    UiSoundHelper.playButtonClick();
                    this.onInspectFaction.accept(this.factionId);
                    return true;
                }
                return false;
            });
        }

        void setSkipNormalDraw(boolean skip) {
            this.skipNormalDraw = skip;
        }

        boolean containsPoint(int mouseX, int mouseY) {
            return mouseX >= this.x && mouseX <= this.x + this.width
                    && mouseY >= this.y && mouseY <= this.y + this.height;
        }

        @Override
        public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTicks, float delta) {
            if (skipNormalDraw) {
                return;
            }
            super.draw(context, mouseX, mouseY, partialTicks, delta);
        }

        void drawSpotlight(OwoUIDrawContext context, int mouseX, int mouseY, float partialTicks, float delta, float popProgress) {
            float cx = this.x + this.width / 2.0f;
            float cy = this.y + this.height / 2.0f;
            float scale = 1.0f + 0.075f * popProgress;
            float liftY = -3.5f * popProgress;

            context.pose().pushPose();
            context.pose().translate(cx, cy + liftY, 0.0f);
            context.pose().scale(scale, scale, 1.0f);
            context.pose().translate(-cx, -cy, 0.0f);
            super.draw(context, mouseX, mouseY, partialTicks, delta);
            context.pose().popPose();
        }
    }

    /**
     * 3-pass board container:
     * Pass 1: Draws non-spotlighted elements normally.
     * Pass 2: Draws smooth subtly tinted dim scrim (faction color or custom RGB override) via {@link SpotlightHoverEffect}.
     * Pass 3: Draws popped-out villager heads, expanded donut arc, and hovered faction group above the scrim.
     */
    private static final class SpotlightBoardContainer extends FlowLayout {
        private final InfluenceDonutChartComponent donutChart;
        private final List<FactionSpotlightGroup> cornerGroups;
        private final List<VillagerHeadCellComponent> villagerCells;
        private final Map<UUID, Integer> factionColorMap;
        @Nullable
        private Integer customTintRgbOverride = null;
        private ScrollContainer<FlowLayout> scrollContainer = null;
        @Nullable
        private UUID lastSpotlightFactionId = null;
        @Nullable
        private UUID lastSpotlightVillagerId = null;
        private int lastSpotlightTintRgb = SpotlightHoverEffect.DEFAULT_NEUTRAL_TINT_RGB;
        private float dimProgress = 0.0f;

        SpotlightBoardContainer(
                InfluenceDonutChartComponent donutChart,
                List<FactionSpotlightGroup> cornerGroups,
                List<VillagerHeadCellComponent> villagerCells,
                Map<UUID, Integer> factionColorMap
        ) {
            super(Sizing.fill(100), Sizing.fill(100), Algorithm.VERTICAL);
            this.donutChart = donutChart;
            this.cornerGroups = cornerGroups;
            this.villagerCells = villagerCells;
            this.factionColorMap = factionColorMap;
        }

        void setScrollContainer(ScrollContainer<FlowLayout> scrollContainer) {
            this.scrollContainer = scrollContainer;
        }

        @SuppressWarnings("unused")
        void setCustomTintColor(@Nullable Integer customTintRgb) {
            this.customTintRgbOverride = customTintRgb != null ? (customTintRgb & 0xFFFFFF) : null;
        }

        private boolean isVisibleInScroll(io.wispforest.owo.ui.core.Component comp) {
            if (scrollContainer == null) return true;
            return comp.y() >= scrollContainer.y() - 4
                    && (comp.y() + comp.height()) <= (scrollContainer.y() + scrollContainer.height() + 4);
        }

        @Override
        public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTicks, float delta) {
            // 1. Detect hovered target across villager grid, corner faction groups, and donut arcs
            VillagerHeadCellComponent hoveredCell = null;
            for (VillagerHeadCellComponent cell : villagerCells) {
                if (cell.containsPoint(mouseX, mouseY)) {
                    hoveredCell = cell;
                    break;
                }
            }

            UUID groupHover = null;
            if (hoveredCell == null) {
                for (FactionSpotlightGroup g : cornerGroups) {
                    if (g.containsPoint(mouseX, mouseY)) {
                        groupHover = g.factionId;
                        break;
                    }
                }
            }
            UUID donutHover = (hoveredCell == null && groupHover == null)
                    ? donutChart.computeHoveredFactionId(mouseX, mouseY)
                    : null;

            boolean hasHover = hoveredCell != null || groupHover != null || donutHover != null;
            UUID activeFactionId = hoveredCell != null
                    ? hoveredCell.getFactionId()
                    : (groupHover != null ? groupHover : donutHover);
            UUID activeVillagerId = hoveredCell != null ? hoveredCell.getVillager().getId() : null;

            // 2. Smoothly animate dim/pop-out progress
            dimProgress = SpotlightHoverEffect.stepProgress(dimProgress, hasHover, delta);

            if (hasHover) {
                lastSpotlightFactionId = activeFactionId;
                lastSpotlightVillagerId = activeVillagerId;
                int defaultTint = hoveredCell != null
                        ? hoveredCell.getFrameColorRgb()
                        : factionColorMap.getOrDefault(activeFactionId, SpotlightHoverEffect.DEFAULT_NEUTRAL_TINT_RGB);
                lastSpotlightTintRgb = customTintRgbOverride != null ? customTintRgbOverride : defaultTint;
            } else if (dimProgress <= 0.01f) {
                lastSpotlightFactionId = null;
                lastSpotlightVillagerId = null;
            }

            boolean spotlightActive = dimProgress > 0.01f
                    && (lastSpotlightFactionId != null || lastSpotlightVillagerId != null);

            // Pass 1: Normal draw, skipping spotlighted elements to prevent ghosting
            donutChart.setSpotlightState(lastSpotlightFactionId, dimProgress);
            for (FactionSpotlightGroup g : cornerGroups) {
                g.setSkipNormalDraw(spotlightActive && lastSpotlightFactionId != null && lastSpotlightFactionId.equals(g.factionId));
            }
            for (VillagerHeadCellComponent cell : villagerCells) {
                boolean skip = spotlightActive && shouldSpotlightCell(cell, lastSpotlightVillagerId, lastSpotlightFactionId);
                cell.setSkipNormalDraw(skip);
            }

            super.draw(context, mouseX, mouseY, partialTicks, delta);
            context.flush();

            for (FactionSpotlightGroup g : cornerGroups) {
                g.setSkipNormalDraw(false);
            }
            for (VillagerHeadCellComponent cell : villagerCells) {
                cell.setSkipNormalDraw(false);
            }

            // Pass 2 & 3: Subtly colored dim scrim + popped-out spotlighted elements
            if (spotlightActive) {
                SpotlightHoverEffect.drawTintedScrim(
                        context, this.x, this.y, this.width, this.height, lastSpotlightTintRgb, dimProgress
                );

                if (lastSpotlightFactionId != null && isVisibleInScroll(donutChart)) {
                    donutChart.drawSpotlightArc(context, lastSpotlightFactionId, dimProgress);
                }
                if (lastSpotlightFactionId != null) {
                    for (FactionSpotlightGroup g : cornerGroups) {
                        if (lastSpotlightFactionId.equals(g.factionId) && isVisibleInScroll(g)) {
                            g.drawSpotlight(context, mouseX, mouseY, partialTicks, delta, dimProgress);
                            break;
                        }
                    }
                }
                for (VillagerHeadCellComponent cell : villagerCells) {
                    if (shouldSpotlightCell(cell, lastSpotlightVillagerId, lastSpotlightFactionId) && isVisibleInScroll(cell)) {
                        boolean primary = lastSpotlightVillagerId != null
                                && lastSpotlightVillagerId.equals(cell.getVillager().getId());
                        cell.drawSpotlight(context, dimProgress, primary);
                    }
                }
                context.flush();
            }
        }

        private static boolean shouldSpotlightCell(
                VillagerHeadCellComponent cell,
                @Nullable UUID targetVillagerId,
                @Nullable UUID targetFactionId
        ) {
            if (targetVillagerId != null) {
                return targetVillagerId.equals(cell.getVillager().getId());
            }
            return targetFactionId != null && targetFactionId.equals(cell.getFactionId());
        }
    }

    public static void openVillagerDossierModal(
            CharacterWorldData worldData,
            NpcVillagerEntry villager,
            @Nullable FactionData faction,
            Function<FlowLayout, OverlayContainer<FlowLayout>> modalOpener,
            Consumer<UUID> onInspectFaction
    ) {
        int frameRgb = faction != null ? (faction.getColorRgb() & 0xFFFFFF) : SpotlightHoverEffect.DEFAULT_NEUTRAL_TINT_RGB;
        FactionColorTheme theme = FactionColorTheme.fromRgb(frameRgb);

        FlowLayout modal = Containers.verticalFlow(Sizing.fixed(278), Sizing.content());
        modal.surface(Surface.flat(theme.panelBgArgb()).and(Surface.outline(theme.accentArgb())));
        modal.padding(Insets.of(12));
        modal.gap(8);
        modal.zIndex(10);

        OverlayContainer<FlowLayout> overlay = modalOpener.apply(modal);

        // Header with villager head portrait + name + faction + close button
        FlowLayout header = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(34));
        header.verticalAlignment(VerticalAlignment.CENTER);
        header.gap(8);

        header.child(new VillagerHeadCellComponent(villager, frameRgb, 32, null));

        FlowLayout titleCol = Containers.verticalFlow(Sizing.fixed(184), Sizing.content());
        titleCol.gap(2);
        ScaledLabelComponent nameTitle = new ScaledLabelComponent(
                Component.literal(villager.getName()).withStyle(ChatFormatting.WHITE),
                1.15f,
                0xFFFFFFFF,
                false
        );
        nameTitle.sizing(Sizing.fixed(184), Sizing.fixed(12));
        titleCol.child(nameTitle);

        Component subComp = faction != null
                ? Component.literal(faction.getName()).withColor(theme.dominantGlowArgb())
                : Component.literal("Нейтральный житель").withStyle(ChatFormatting.GRAY);
        LabelComponent factionLbl = Components.label(subComp);
        factionLbl.maxWidth(184);
        titleCol.child(factionLbl);
        header.child(titleCol);

        header.child(Containers.horizontalFlow(Sizing.expand(), Sizing.fixed(1)));
        header.child(createSimpleBtn("✕", 16, 16, theme.cardBgArgb(), theme.cardHoverArgb(), theme.accentArgb(), overlay::remove));
        modal.child(header);

        modal.child(Components.box(Sizing.fill(100), Sizing.fixed(1)).color(Color.ofRgb(theme.borderSubtleArgb())));

        // Dossier fields
        FlowLayout fieldsBox = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        fieldsBox.surface(Surface.flat(theme.cardBgArgb()).and(Surface.outline(theme.borderSubtleArgb())));
        fieldsBox.padding(Insets.of(8, 8, 9, 9));
        fieldsBox.gap(5);

        boolean recruited = villager.isRecruited();
        int days = villager.getDaysRecruited(Math.max(1, worldData.getTotalDays()));
        String recruitedDateText = recruited ? villager.getRecruitedDate() : "Не завербован";
        String daysText = recruited ? (days == 0 ? "0 дн. (сегодня)" : days + " дн.") : "—";

        fieldsBox.child(createDossierRow("Имя:", villager.getName(), 0xFFFFFFFF));
        fieldsBox.child(createDossierRow("Профессия:", villager.getProfession(), 0xFFD6DCE8));
        fieldsBox.child(createDossierRow("Ранг:", villager.formatRank(), theme.dominantGlowArgb()));
        fieldsBox.child(createIncomeMarkerRow(villager));
        fieldsBox.child(createDossierRow("Локация:", villager.getLocation(), 0xFFD6DCE8));
        fieldsBox.child(createDossierRow("Дата вербовки:", recruitedDateText, recruited ? 0xFFD6DCE8 : 0xFF9AA2B2));
        fieldsBox.child(createDossierRow("Дней завербован:", daysText, recruited ? 0xFF8BE28B : 0xFF9AA2B2));
        modal.child(fieldsBox);

        // Footer buttons
        FlowLayout footer = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(22));
        footer.horizontalAlignment(HorizontalAlignment.CENTER);
        footer.gap(8);
        if (faction != null && onInspectFaction != null) {
            footer.child(createSimpleBtn(
                    "Фракция",
                    96,
                    20,
                    theme.cardBgArgb(),
                    theme.cardHoverArgb(),
                    theme.accentArgb(),
                    () -> {
                        overlay.remove();
                        onInspectFaction.accept(faction.getId());
                    }
            ));
        }
        footer.child(createSimpleBtn("Закрыть", 96, 20, 0xFF22262E, 0xFF2E3440, theme.accentArgb(), overlay::remove));
        modal.child(footer);
    }

    private static FlowLayout createDossierRow(String key, String value, int valueArgb) {
        FlowLayout row = Containers.horizontalFlow(Sizing.fill(100), Sizing.content());
        row.verticalAlignment(VerticalAlignment.TOP);
        row.gap(6);

        LabelComponent keyLbl = Components.label(Component.literal(key).withStyle(ChatFormatting.GRAY));
        keyLbl.sizing(Sizing.fixed(92), Sizing.content());
        keyLbl.maxWidth(92);
        row.child(keyLbl);

        LabelComponent valLbl = Components.label(Component.literal(value).withColor(valueArgb));
        valLbl.maxWidth(136);
        row.child(valLbl);
        return row;
    }

    public static ItemStack resolveIncomeIconStack(NpcVillagerEntry villager) {
        if (villager == null) {
            return new ItemStack(com.oneshop.item.ModItems.SPROTA.get());
        }
        return switch (villager.getIncomeType()) {
            case SPROTA -> new ItemStack(com.oneshop.item.ModItems.SPROTA.get());
            case STATE_BRAND -> new ItemStack(com.onemanager.item.ModItems.STATE_BRAND.get());
            case ITEM -> {
                ResourceLocation rl = ResourceLocation.tryParse(villager.getIncomeItemId());
                Item item = rl != null ? BuiltInRegistries.ITEM.get(rl) : Items.EMERALD;
                yield new ItemStack(item == Items.AIR ? Items.EMERALD : item);
            }
        };
    }

    private static FlowLayout createIncomeMarkerRow(NpcVillagerEntry villager) {
        FlowLayout row = Containers.horizontalFlow(Sizing.fill(100), Sizing.content());
        row.verticalAlignment(VerticalAlignment.CENTER);
        row.gap(6);

        LabelComponent keyLbl = Components.label(Component.literal("Доход / цикл:").withStyle(ChatFormatting.GRAY));
        keyLbl.sizing(Sizing.fixed(92), Sizing.content());
        keyLbl.maxWidth(92);
        row.child(keyLbl);

        FlowLayout valRow = Containers.horizontalFlow(Sizing.fixed(136), Sizing.content());
        valRow.verticalAlignment(VerticalAlignment.CENTER);
        valRow.gap(4);

        io.wispforest.owo.ui.component.ItemComponent ic = Components.item(resolveIncomeIconStack(villager));
        ic.sizing(Sizing.fixed(12), Sizing.fixed(12));
        valRow.child(ic);

        LabelComponent valLbl = Components.label(
                Component.literal(villager.formatIncomeMarkerText()).withColor(0xFF8BE28B)
        );
        valLbl.maxWidth(118);
        valRow.child(valLbl);
        row.child(valRow);
        return row;
    }

    private static FlowLayout createOverflowRow(
            CharacterWorldData worldData,
            FactionData faction,
            boolean dominant,
            Consumer<UUID> onInspectFaction
    ) {
        FactionColorTheme theme = FactionColorTheme.fromRgb(faction.getColorRgb());
        int pct = FactionManager.getInfluencePercent(worldData, faction);
        int npcCount = faction.getRecruitedNpcCount();

        FlowLayout row = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(28));
        row.surface(Surface.flat(0xFF14171E).and(Surface.outline(0xFF262B36)));
        row.padding(Insets.horizontal(8));
        row.verticalAlignment(VerticalAlignment.CENTER);
        row.gap(8);
        row.cursorStyle(CursorStyle.HAND);

        row.child(new FactionLogoComponent(faction.getId(), faction.getLogoHash(), faction.getName(), faction.getColorRgb(), 20, false));
        LabelComponent nameLbl = Components.label(Component.literal(faction.getName()).withStyle(ChatFormatting.WHITE));
        nameLbl.maxWidth(220);
        row.child(nameLbl);
        row.child(Components.spacer());
        row.child(new TextureIconComponent(TEXTURE_VILLAGER_ICON, 0, 0, 16, 16, 16, 16, 12, 12));
        row.child(Components.label(Component.literal(String.valueOf(npcCount)).withStyle(ChatFormatting.GRAY)));
        int pctCol = dominant ? theme.dominantGlowArgb() : 0xFFFFFFFF;
        row.child(Components.label(Component.literal(pct + "%").withColor(pctCol)));

        row.mouseEnter().subscribe(() -> row.surface(Surface.flat(theme.cardHoverArgb()).and(Surface.outline(theme.accentArgb()))));
        row.mouseLeave().subscribe(() -> row.surface(Surface.flat(0xFF14171E).and(Surface.outline(0xFF262B36))));
        row.mouseDown().subscribe((mx, my, btn) -> {
            if (btn == 0 && onInspectFaction != null) {
                UiSoundHelper.playButtonClick();
                onInspectFaction.accept(faction.getId());
                return true;
            }
            return false;
        });
        return row;
    }

    private static FlowLayout createSimpleBtn(String label, int w, int h, int bg, int hover, int border, Runnable onClick) {
        FlowLayout btn = Containers.horizontalFlow(Sizing.fixed(w), Sizing.fixed(h));
        btn.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
        btn.surface(Surface.flat(bg).and(Surface.outline(border)));
        btn.cursorStyle(CursorStyle.HAND);
        btn.child(Components.label(Component.literal(label).withStyle(ChatFormatting.WHITE)));
        btn.mouseEnter().subscribe(() -> btn.surface(Surface.flat(hover).and(Surface.outline(border))));
        btn.mouseLeave().subscribe(() -> btn.surface(Surface.flat(bg).and(Surface.outline(border))));
        btn.mouseDown().subscribe((mx, my, b) -> {
            if (b == 0) {
                UiSoundHelper.playButtonClick();
                onClick.run();
                return true;
            }
            return false;
        });
        return btn;
    }
}
