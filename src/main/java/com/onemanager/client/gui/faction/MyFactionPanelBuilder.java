package com.onemanager.client.gui.faction;

import com.onemanager.api.OneManagerNpcBridge;
import com.onemanager.client.gui.UiSoundHelper;
import com.onemanager.client.gui.components.EditBoxComponent;
import com.onemanager.client.gui.components.FactionBannerComponent;
import com.onemanager.client.gui.components.FactionColorPickerOverlay;
import com.onemanager.client.gui.components.FactionLogoComponent;
import com.onemanager.client.gui.components.MultiLineEditBoxComponent;
import com.onemanager.client.gui.components.PlayerAvatarComponent;
import com.onemanager.client.gui.components.ScaledLabelComponent;
import com.onemanager.client.gui.components.VillagerHeadCellComponent;
import com.onemanager.data.CharacterWorldData;
import com.onemanager.data.PlayerCharacterData;
import com.onemanager.faction.FactionBannerData;
import com.onemanager.faction.FactionData;
import com.onemanager.faction.FactionHistoryEntry;
import com.onemanager.faction.FactionManager;
import com.onemanager.faction.NpcVillagerEntry;
import com.onemanager.network.ClaimRecruitDeedC2SPacket;
import com.onemanager.network.NetworkHandler;
import com.onemanager.network.UpdateFactionC2SPacket;
import com.onemanager.network.UploadFactionLogoC2SPacket;
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.component.ItemComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.OverlayContainer;
import io.wispforest.owo.ui.container.ScrollContainer;
import io.wispforest.owo.ui.container.StackLayout;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.CursorStyle;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Builds the Faction Overview ("Моя Фракция" & board inspection), History, Progress, and Edit ("Управление фракцией") views.
 * Overview matches assets/factions/overview_schematic.jpg; open/closed status is shown only inside Edit Mode.
 */
public final class MyFactionPanelBuilder {

    public enum OverviewSubTab {
        OVERVIEW("Обзор"),
        HISTORY("История"),
        FOLLOWERS("Последователи"),
        PROGRESS("Прогресс");

        private final String title;

        OverviewSubTab(String title) {
            this.title = title;
        }

        public String getTitle() {
            return title;
        }
    }

    private MyFactionPanelBuilder() {}

    public interface HostCallbacks {
        OverviewSubTab getOverviewSubTab();
        void setOverviewSubTab(OverviewSubTab tab);
        void startEditing(FactionData faction);
        void cancelEditing();
        void requestRebuild();
        void backToInfluenceBoard();
        OverlayContainer<FlowLayout> openModal(FlowLayout modal);
    }

    public static FlowLayout build(
            CharacterWorldData worldData,
            FactionData faction,
            boolean isMyFaction,
            boolean isInspectingFromBoard,
            FactionEditDraft editDraft,
            ScrollContainer.Scrollbar scrollbar,
            HostCallbacks host
    ) {
        if (faction == null) {
            FlowLayout empty = Containers.verticalFlow(Sizing.fill(100), Sizing.fill(100));
            empty.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
            empty.padding(Insets.of(16));

            FlowLayout card = Containers.verticalFlow(Sizing.fixed(360), Sizing.content());
            card.surface(Surface.flat(0xFF14171E).and(Surface.outline(0xFF2B313E)));
            card.padding(Insets.of(16));
            card.horizontalAlignment(HorizontalAlignment.CENTER);
            card.gap(6);

            card.child(Components.label(Component.literal("Вы не состоите во фракции").withStyle(ChatFormatting.WHITE)));
            LabelComponent hint = Components.label(Component.literal(
                    "Используйте предмет «Новая Судьба» или «Конструкция Жизни», чтобы выбрать существующую открытую фракцию или создать новую."
            ).withStyle(ChatFormatting.GRAY));
            hint.maxWidth(320);
            card.child(hint);
            empty.child(card);
            return empty;
        }

        boolean editing = isMyFaction && editDraft != null && editDraft.factionId.equals(faction.getId());
        int activeRgb = editing ? editDraft.colorRgb : faction.getColorRgb();
        FactionColorTheme theme = FactionColorTheme.fromRgb(activeRgb);

        OverviewSubTab activeSubTab = (!editing && host != null && host.getOverviewSubTab() != null)
                ? host.getOverviewSubTab()
                : OverviewSubTab.OVERVIEW;

        FlowLayout wrapper = Containers.verticalFlow(Sizing.fill(100), Sizing.fill(100));
        wrapper.surface(Surface.flat(theme.panelBgArgb()).and(Surface.outline(theme.accentArgb())));
        wrapper.padding(Insets.of(4, 6, 8, 8));
        wrapper.gap(4);

        if (editing) {
            buildEditMode(wrapper, faction, editDraft, theme, scrollbar, host);
        } else {
            buildSchematicView(wrapper, worldData, faction, isMyFaction, isInspectingFromBoard, activeSubTab, theme, scrollbar, host);
        }

        return wrapper;
    }

    private static FlowLayout hSpacer() {
        return Containers.horizontalFlow(Sizing.expand(), Sizing.fixed(1));
    }

    // =========================================================================
    // SCHEMATIC VIEW (HEADER + SUB-TABS + OVERVIEW / HISTORY / FOLLOWERS / PROGRESS + FOOTER)
    // =========================================================================

    private static void buildSchematicView(
            FlowLayout root,
            CharacterWorldData worldData,
            FactionData faction,
            boolean isMyFaction,
            boolean isInspectingFromBoard,
            OverviewSubTab activeSubTab,
            FactionColorTheme theme,
            ScrollContainer.Scrollbar scrollbar,
            HostCallbacks host
    ) {
        // 1. Frameless Stacked Header:
        //    Base layer: centered +25% larger logo on top, below it [Banner] Name [Banner] (all frameless)
        //    Top layer: red X top-right when inspecting, or color swatch when in My Faction
        StackLayout headerStack = Containers.stack(Sizing.fill(100), Sizing.fixed(94));
        headerStack.surface(Surface.BLANK);

        FlowLayout centerIdentity = Containers.verticalFlow(Sizing.fill(100), Sizing.fill(100));
        centerIdentity.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
        centerIdentity.gap(4);

        FactionLogoComponent logoComp = new FactionLogoComponent(
                faction.getId(), faction.getLogoHash(), faction.getName(), faction.getColorRgb(), 58, false
        );
        centerIdentity.child(logoComp);

        FlowLayout nameBannerRow = Containers.horizontalFlow(Sizing.content(), Sizing.fixed(32));
        nameBannerRow.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
        nameBannerRow.gap(10);

        nameBannerRow.child(new FactionBannerComponent(
                faction.getBanner(), faction.getColorRgb(), 16, 32, false
        ));

        String titleText = faction.getName();
        ScaledLabelComponent headerName = new ScaledLabelComponent(
                Component.literal(titleText),
                1.55f,
                0xFFFFFFFF,
                true
        );
        int estW = Math.min(360, Math.max(100, Math.round(Minecraft.getInstance().font.width(titleText) * 1.55f) + 6));
        headerName.sizing(Sizing.fixed(estW), Sizing.fixed(16));
        nameBannerRow.child(headerName);

        nameBannerRow.child(new FactionBannerComponent(
                faction.getBanner(), faction.getColorRgb(), 16, 32, false
        ));

        centerIdentity.child(nameBannerRow);
        headerStack.child(centerIdentity);

        FlowLayout topRightOverlay = Containers.horizontalFlow(Sizing.fill(100), Sizing.fill(100));
        topRightOverlay.horizontalAlignment(HorizontalAlignment.RIGHT);
        topRightOverlay.verticalAlignment(VerticalAlignment.TOP);
        if (isInspectingFromBoard) {
            FlowLayout closeBtn = createButton(
                    "✕", 16, 16,
                    0xFF4A181E, 0xFF6B222B, 0xFFE04848,
                    host::backToInfluenceBoard
            );
            closeBtn.tooltip(Component.literal("Закрыть обзор фракции").withStyle(ChatFormatting.GRAY));
            topRightOverlay.child(closeBtn);
        } else {
            FlowLayout colorBox = Containers.horizontalFlow(Sizing.fixed(14), Sizing.fixed(14));
            colorBox.surface(Surface.flat(0xFF000000 | faction.getColorRgb()).and(Surface.outline(0xFFFFFFFF)));
            colorBox.tooltip(Component.literal("Цвет фракции: " + FactionColorTheme.formatHex(faction.getColorRgb())));
            topRightOverlay.child(colorBox);
        }
        headerStack.child(topRightOverlay);

        root.child(headerStack);

        // 2. Centered Sub-tabs row: Обзор | История | Последователи | Прогресс
        FlowLayout subTabsRow = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(22));
        subTabsRow.horizontalAlignment(HorizontalAlignment.CENTER);
        subTabsRow.verticalAlignment(VerticalAlignment.CENTER);
        subTabsRow.gap(6);

        for (OverviewSubTab tab : OverviewSubTab.values()) {
            boolean isActive = (tab == activeSubTab);
            int bg = isActive ? theme.cardHoverArgb() : theme.panelBgArgb();
            int hover = theme.cardBgArgb();
            int border = isActive ? theme.accentArgb() : theme.borderSubtleArgb();

            FlowLayout tabBtn = Containers.horizontalFlow(Sizing.fixed(108), Sizing.fixed(20));
            tabBtn.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
            tabBtn.surface(Surface.flat(bg).and(Surface.outline(border)));
            tabBtn.cursorStyle(CursorStyle.HAND);
            tabBtn.child(Components.label(
                    Component.literal(tab.getTitle()).withStyle(isActive ? ChatFormatting.WHITE : ChatFormatting.GRAY)
            ));

            tabBtn.mouseEnter().subscribe(() -> {
                if (!isActive) tabBtn.surface(Surface.flat(hover).and(Surface.outline(border)));
            });
            tabBtn.mouseLeave().subscribe(() -> {
                if (!isActive) tabBtn.surface(Surface.flat(bg).and(Surface.outline(border)));
            });
            tabBtn.mouseDown().subscribe((mx, my, b) -> {
                if (b == 0 && host != null) {
                    UiSoundHelper.playButtonClick();
                    host.setOverviewSubTab(tab);
                    return true;
                }
                return false;
            });
            subTabsRow.child(tabBtn);
        }
        root.child(subTabsRow);

        // 3. Body area
        FlowLayout body = Containers.verticalFlow(Sizing.fill(100), Sizing.expand());
        switch (activeSubTab) {
            case OVERVIEW -> buildOverviewTab(body, worldData, faction, theme, scrollbar);
            case HISTORY -> buildHistoryTab(body, worldData, faction, isMyFaction, theme, scrollbar);
            case FOLLOWERS -> buildFollowersTab(body, worldData, faction, isMyFaction, theme, scrollbar, host);
            case PROGRESS -> buildProgressTab(body, theme);
        }
        root.child(body);

        // 4. Bottom Action Panel (only for faction members)
        if (isMyFaction) {
            FlowLayout footerBar = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(26));
            footerBar.surface(Surface.flat(theme.cardBgArgb()).and(Surface.outline(theme.borderSubtleArgb())));
            footerBar.padding(Insets.horizontal(8));
            footerBar.verticalAlignment(VerticalAlignment.CENTER);

            footerBar.child(createButton(
                    "[ Управление фракцией ]", 172, 18,
                    theme.panelBgArgb(),
                    theme.cardHoverArgb(),
                    theme.accentArgb(),
                    () -> host.startEditing(faction)
            ));
            root.child(footerBar);
        }
    }

    // =========================================================================
    // SUB-TAB 1: OVERVIEW (3-COLUMN SCHEMATIC LAYOUT)
    // =========================================================================

    private static void buildOverviewTab(
            FlowLayout parent,
            CharacterWorldData worldData,
            FactionData faction,
            FactionColorTheme theme,
            ScrollContainer.Scrollbar scrollbar
    ) {
        FlowLayout columns = Containers.horizontalFlow(Sizing.fill(100), Sizing.fill(100));
        columns.gap(6);

        // --- LEFT COLUMN: Идентификация фракции ---
        FlowLayout leftCol = Containers.verticalFlow(Sizing.fixed(172), Sizing.fill(100));
        leftCol.surface(Surface.flat(theme.cardBgArgb()).and(Surface.outline(theme.borderSubtleArgb())));
        leftCol.padding(Insets.of(8));
        leftCol.gap(6);

        leftCol.child(Components.label(Component.literal("ИДЕНТИФИКАЦИЯ").withColor(theme.dominantGlowArgb())));
        leftCol.child(Components.box(Sizing.fill(100), Sizing.fixed(1)).color(Color.ofArgb(theme.borderSubtleArgb())));

        FlowLayout idFields = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        idFields.gap(6);
        addIdField(idFields, "НАЗВАНИЕ:", faction.getName(), ChatFormatting.WHITE, false, 152);
        String subtitle = faction.getSubtitle().isEmpty() ? "Не указан" : "«" + faction.getSubtitle() + "»";
        addIdField(idFields, "ДЕВИЗ:", subtitle, faction.getSubtitle().isEmpty() ? ChatFormatting.DARK_GRAY : ChatFormatting.GRAY, !faction.getSubtitle().isEmpty(), 152);
        String races = faction.getRaces().isEmpty() ? "Любые" : faction.getRaces();
        addIdField(idFields, "РАСА:", races, ChatFormatting.WHITE, false, 152);
        leftCol.child(idFields);

        leftCol.child(Components.spacer());
        leftCol.child(Components.box(Sizing.fill(100), Sizing.fixed(1)).color(Color.ofArgb(theme.borderSubtleArgb())));

        FlowLayout idFooter = Containers.horizontalFlow(Sizing.fill(100), Sizing.content());
        idFooter.padding(Insets.top(2));

        FlowLayout foundedCol = Containers.verticalFlow(Sizing.expand(), Sizing.content());
        foundedCol.child(Components.label(Component.literal("ОСНОВАНА:").withStyle(ChatFormatting.GRAY)));
        foundedCol.child(Components.label(Component.literal("День " + faction.getFoundedDay()).withStyle(ChatFormatting.WHITE)));
        idFooter.child(foundedCol);

        int pct = FactionManager.getInfluencePercent(worldData, faction);
        FlowLayout infCol = Containers.verticalFlow(Sizing.content(), Sizing.content());
        infCol.horizontalAlignment(HorizontalAlignment.RIGHT);
        infCol.child(Components.label(Component.literal("ВЛИЯНИЕ:").withStyle(ChatFormatting.GRAY)));
        infCol.child(Components.label(Component.literal(pct + "%").withColor(theme.dominantGlowArgb())));
        idFooter.child(infCol);

        leftCol.child(idFooter);
        columns.child(leftCol);

        // --- MIDDLE COLUMN: Описание (top) + Резиденция (bottom) ---
        FlowLayout midCol = Containers.verticalFlow(Sizing.expand(), Sizing.fill(100));
        midCol.gap(6);

        // Top: Описание
        FlowLayout descCard = Containers.verticalFlow(Sizing.fill(100), Sizing.expand());
        descCard.surface(Surface.flat(theme.cardBgArgb()).and(Surface.outline(theme.borderSubtleArgb())));
        descCard.padding(Insets.of(8));
        descCard.gap(4);
        descCard.child(Components.label(Component.literal("ОПИСАНИЕ").withColor(theme.dominantGlowArgb())));
        descCard.child(Components.box(Sizing.fill(100), Sizing.fixed(1)).color(Color.ofArgb(theme.borderSubtleArgb())));

        FlowLayout descBody = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        String descText = faction.getDescription().isEmpty() ? "Описание пока не заполнено." : faction.getDescription();
        LabelComponent descLbl = Components.label(
                Component.literal(descText).withStyle(faction.getDescription().isEmpty() ? ChatFormatting.DARK_GRAY : ChatFormatting.WHITE)
        );
        descLbl.maxWidth(240);
        descBody.child(descLbl);

        ScrollContainer<FlowLayout> descScroll = Containers.verticalScroll(Sizing.fill(100), Sizing.expand(), descBody);
        if (scrollbar != null) descScroll.scrollbar(scrollbar);
        descScroll.scrollbarThiccness(4);
        descCard.child(descScroll);
        midCol.child(descCard);

        // Bottom: Резиденция
        FlowLayout resCard = Containers.verticalFlow(Sizing.fill(100), Sizing.fixed(68));
        resCard.surface(Surface.flat(theme.cardBgArgb()).and(Surface.outline(theme.borderSubtleArgb())));
        resCard.padding(Insets.of(8));
        resCard.gap(4);
        resCard.child(Components.label(Component.literal("РЕЗИДЕНЦИЯ").withColor(theme.dominantGlowArgb())));
        resCard.child(Components.box(Sizing.fill(100), Sizing.fixed(1)).color(Color.ofArgb(theme.borderSubtleArgb())));

        FlowLayout resRow = Containers.horizontalFlow(Sizing.fill(100), Sizing.expand());
        resRow.verticalAlignment(VerticalAlignment.CENTER);
        resRow.gap(8);

        ItemComponent towerIcon = Components.item(new ItemStack(Items.STONE_BRICKS));
        towerIcon.sizing(Sizing.fixed(22), Sizing.fixed(22));
        resRow.child(towerIcon);

        FlowLayout resTextCol = Containers.verticalFlow(Sizing.expand(), Sizing.content());
        resTextCol.gap(2);
        String resName = faction.getResidence().isEmpty() ? "Не установлена" : faction.getResidence();
        String resAddr = faction.getResidenceAddress().isEmpty() ? "Координаты не указаны" : faction.getResidenceAddress();
        LabelComponent resLbl = Components.label(
                Component.literal(resName).withStyle(faction.getResidence().isEmpty() ? ChatFormatting.DARK_GRAY : ChatFormatting.WHITE)
        );
        resLbl.maxWidth(205);
        resTextCol.child(resLbl);

        LabelComponent addrLbl = Components.label(
                Component.literal(resAddr).withStyle(faction.getResidenceAddress().isEmpty() ? ChatFormatting.DARK_GRAY : ChatFormatting.GRAY)
        );
        addrLbl.maxWidth(205);
        resTextCol.child(addrLbl);
        resRow.child(resTextCol);

        resCard.child(resRow);
        midCol.child(resCard);
        columns.child(midCol);

        // --- RIGHT COLUMN: Участники (N) ---
        List<PlayerCharacterData> members = FactionManager.getFactionMembers(worldData, faction.getId());
        FlowLayout rightCol = Containers.verticalFlow(Sizing.fixed(186), Sizing.fill(100));
        rightCol.surface(Surface.flat(theme.cardBgArgb()).and(Surface.outline(theme.borderSubtleArgb())));
        rightCol.padding(Insets.of(8));
        rightCol.gap(4);

        rightCol.child(Components.label(Component.literal("УЧАСТНИКИ (" + members.size() + ")").withColor(theme.dominantGlowArgb())));
        rightCol.child(Components.box(Sizing.fill(100), Sizing.fixed(1)).color(Color.ofArgb(theme.borderSubtleArgb())));

        FlowLayout membersList = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        membersList.padding(Insets.of(0, 2, 0, 6));
        membersList.gap(4);
        ClientPacketListener conn = Minecraft.getInstance().getConnection();

        if (members.isEmpty()) {
            LabelComponent noMem = Components.label(Component.literal("Нет активных участников").withStyle(ChatFormatting.DARK_GRAY));
            noMem.maxWidth(156);
            membersList.child(noMem);
        } else {
            for (PlayerCharacterData m : members) {
                boolean online = conn != null && m.getPlayerUuid() != null && conn.getPlayerInfo(m.getPlayerUuid()) != null;
                String charName = (m.hasActiveCharacter() && !m.getActiveCharacter().getName().isEmpty())
                        ? m.getActiveCharacter().getName()
                        : m.getLastKnownPlayerName();

                FlowLayout row = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(28));
                row.surface(Surface.flat(theme.panelBgArgb()).and(Surface.outline(theme.borderSubtleArgb())));
                row.padding(Insets.horizontal(5));
                row.verticalAlignment(VerticalAlignment.CENTER);
                row.gap(6);

                row.child(new PlayerAvatarComponent(m.getPlayerUuid(), 18));

                FlowLayout info = Containers.verticalFlow(Sizing.expand(), Sizing.content());
                LabelComponent nLbl = Components.label(Component.literal(charName).withStyle(ChatFormatting.WHITE));
                nLbl.maxWidth(122);
                info.child(nLbl);
                info.child(Components.label(
                        Component.literal(online ? "[В сети]" : "[Офлайн]")
                                .withStyle(online ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY)
                ));
                row.child(info);
                membersList.child(row);
            }
        }

        ScrollContainer<FlowLayout> memScroll = Containers.verticalScroll(Sizing.fill(100), Sizing.expand(), membersList);
        if (scrollbar != null) memScroll.scrollbar(scrollbar);
        memScroll.scrollbarThiccness(4);
        rightCol.child(memScroll);

        columns.child(rightCol);
        parent.child(columns);
    }

    private static void addIdField(FlowLayout parent, String label, String value, ChatFormatting color, boolean italic, int maxWidth) {
        FlowLayout group = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        group.gap(1);
        group.child(Components.label(Component.literal(label).withStyle(ChatFormatting.GRAY)));
        Component comp = italic
                ? Component.literal(value).withStyle(color, ChatFormatting.ITALIC)
                : Component.literal(value).withStyle(color);
        LabelComponent valLbl = Components.label(comp);
        valLbl.maxWidth(maxWidth);
        group.child(valLbl);
        parent.child(group);
    }

    // =========================================================================
    // SUB-TAB 2: HISTORY (FACTION-THEMED DARK UI + GREEN/RED GAIN/LOSS + 2 SUMMARY BOXES)
    // =========================================================================

    private static void buildHistoryTab(
            FlowLayout parent,
            CharacterWorldData worldData,
            FactionData faction,
            boolean isMyFaction,
            FactionColorTheme theme,
            ScrollContainer.Scrollbar scrollbar
    ) {
        long nowTick = worldData != null ? worldData.getTotalElapsedTicks() : 0L;
        List<FactionHistoryEntry> entries = isMyFaction
                ? faction.getRecentLiveHistory(nowTick)
                : faction.getPublicHistorySnapshot();
        FactionHistoryEntry.HistorySummary summary = FactionHistoryEntry.computeSummary(entries);

        FlowLayout mainRow = Containers.horizontalFlow(Sizing.fill(100), Sizing.fill(100));
        mainRow.gap(10);

        // Left: Scrollable Log
        FlowLayout logPanel = Containers.verticalFlow(Sizing.expand(), Sizing.fill(100));
        logPanel.surface(Surface.flat(theme.cardBgArgb()).and(Surface.outline(theme.borderSubtleArgb())));
        logPanel.padding(Insets.of(8));
        logPanel.gap(6);

        FlowLayout logHeader = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(16));
        logHeader.verticalAlignment(VerticalAlignment.CENTER);
        logHeader.child(Components.label(Component.literal("История за день (72 мин.)").withColor(theme.dominantGlowArgb())));
        logHeader.child(hSpacer());
        logHeader.child(Components.label(
                Component.literal(isMyFaction ? "В реальном времени" : "Обновляется раз в день (72 мин.)")
                        .withStyle(ChatFormatting.GRAY)
        ));
        logPanel.child(logHeader);
        logPanel.child(Components.box(Sizing.fill(100), Sizing.fixed(1)).color(Color.ofArgb(theme.borderSubtleArgb())));

        FlowLayout listCol = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        listCol.padding(Insets.of(0, 2, 0, 6));
        listCol.gap(4);

        if (entries.isEmpty()) {
            LabelComponent emptyLbl = Components.label(
                    Component.literal("За последний игровой день записей дохода или вербовок пока нет.").withStyle(ChatFormatting.DARK_GRAY)
            );
            emptyLbl.maxWidth(420);
            listCol.child(emptyLbl);
        } else {
            for (FactionHistoryEntry entry : entries) {
                boolean positive = entry.delta() >= 0;
                int rowBg = positive ? 0xFF131D19 : 0xFF1E1417;
                int rowBorder = positive ? 0xFF28593E : 0xFF5E262E;
                int deltaColor = positive ? 0xFF4ADE80 : 0xFFF87171;

                FlowLayout row = Containers.horizontalFlow(Sizing.fill(100), Sizing.content());
                row.surface(Surface.flat(rowBg).and(Surface.outline(rowBorder)));
                row.padding(Insets.of(6));
                row.verticalAlignment(VerticalAlignment.CENTER);
                row.gap(8);

                FlowLayout leftText = Containers.verticalFlow(Sizing.expand(), Sizing.content());
                leftText.gap(2);
                if (!entry.timestamp().isEmpty()) {
                    leftText.child(Components.label(Component.literal(entry.timestamp()).withStyle(ChatFormatting.DARK_GRAY)));
                }
                LabelComponent descLbl = Components.label(Component.literal(entry.description()).withStyle(ChatFormatting.WHITE));
                descLbl.maxWidth(315);
                leftText.child(descLbl);
                row.child(leftText);

                String deltaStr = switch (entry.type()) {
                    case MONEY_INCOME -> (entry.delta() > 0 ? "+" : "") + entry.delta() + " $PR";
                    case NPC_RECRUIT, NPC_LOSS -> (entry.delta() > 0 ? "+" : "") + entry.delta() + " жит.";
                };
                row.child(Components.label(Component.literal(deltaStr).withColor(deltaColor)));
                listCol.child(row);
            }
        }

        ScrollContainer<FlowLayout> logScroll = Containers.verticalScroll(Sizing.fill(100), Sizing.expand(), listCol);
        if (scrollbar != null) logScroll.scrollbar(scrollbar);
        logScroll.scrollbarThiccness(4);
        logPanel.child(logScroll);
        mainRow.child(logPanel);

        // Right: 2 small centered summary boxes (+income and +recruits for the day, NO trend / NO arrows)
        FlowLayout rightSummaryCol = Containers.verticalFlow(Sizing.fixed(142), Sizing.fill(100));
        rightSummaryCol.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
        rightSummaryCol.gap(12);

        rightSummaryCol.child(createSummaryStatBox(
                "Доход за день",
                (summary.totalMoneyDelta() > 0 ? "+" : "") + summary.totalMoneyDelta() + " $PR",
                summary.totalMoneyDelta(),
                theme
        ));

        rightSummaryCol.child(createSummaryStatBox(
                "Вербовки за день",
                (summary.totalNpcDelta() > 0 ? "+" : "") + summary.totalNpcDelta() + " жит.",
                summary.totalNpcDelta(),
                theme
        ));

        mainRow.child(rightSummaryCol);
        parent.child(mainRow);
    }

    private static FlowLayout createSummaryStatBox(String label, String valueText, int rawDelta, FactionColorTheme theme) {
        int bg;
        int border;
        int textColor;
        if (rawDelta > 0) {
            bg = 0xFF131F19;
            border = 0xFF28593E;
            textColor = 0xFF4ADE80;
        } else if (rawDelta < 0) {
            bg = 0xFF211417;
            border = 0xFF5E262E;
            textColor = 0xFFF87171;
        } else {
            bg = theme.cardBgArgb();
            border = theme.borderSubtleArgb();
            textColor = theme.dominantGlowArgb();
        }

        FlowLayout box = Containers.verticalFlow(Sizing.fixed(136), Sizing.fixed(56));
        box.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
        box.surface(Surface.flat(bg).and(Surface.outline(border)));
        box.padding(Insets.of(6));
        box.gap(5);

        box.child(Components.label(Component.literal(label).withStyle(ChatFormatting.GRAY)));
        box.child(Components.label(Component.literal(valueText).withColor(textColor)));
        return box;
    }

    // =========================================================================
    // SUB-TAB 3: FOLLOWERS ("ПОСЛЕДОВАТЕЛИ")
    // =========================================================================

    private static void buildFollowersTab(
            FlowLayout parent,
            CharacterWorldData worldData,
            FactionData faction,
            boolean isMyFaction,
            FactionColorTheme theme,
            ScrollContainer.Scrollbar scrollbar,
            HostCallbacks host
    ) {
        List<NpcVillagerEntry> followers = new ArrayList<>();
        if (worldData != null) {
            for (NpcVillagerEntry v : worldData.getNpcVillagers()) {
                if (faction.getId().equals(v.getFactionId())) {
                    followers.add(v);
                }
            }
        }
        int totalWeeklyIncome = 0;
        for (NpcVillagerEntry v : followers) {
            totalWeeklyIncome += Math.max(0, v.getWeeklyIncome());
        }

        FlowLayout container = Containers.verticalFlow(Sizing.fill(100), Sizing.fill(100));
        container.surface(Surface.flat(theme.cardBgArgb()).and(Surface.outline(theme.borderSubtleArgb())));
        container.padding(Insets.of(8));
        container.gap(6);

        // Top Header: Centered group [Title + Weekly Total] + [Green Recruit Token on right]
        FlowLayout topRow = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(28));
        topRow.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
        topRow.gap(12);

        FlowLayout centerTitleCol = Containers.verticalFlow(Sizing.content(), Sizing.content());
        centerTitleCol.horizontalAlignment(HorizontalAlignment.CENTER);
        centerTitleCol.gap(1);

        String titleStr = (isMyFaction ? "Ваши последователи: " : "Последователи: ") + followers.size();
        ScaledLabelComponent followersTitle = new ScaledLabelComponent(
                Component.literal(titleStr),
                1.15f,
                0xFFFFFFFF,
                true
        );
        int titleW = Math.min(240, Math.max(120, Math.round(Minecraft.getInstance().font.width(titleStr) * 1.15f) + 6));
        followersTitle.sizing(Sizing.fixed(titleW), Sizing.fixed(12));
        centerTitleCol.child(followersTitle);

        FlowLayout weeklyRow = Containers.horizontalFlow(Sizing.content(), Sizing.content());
        weeklyRow.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
        weeklyRow.gap(3);

        String weeklyStr = "общий доход в неделю: " + totalWeeklyIncome;
        ScaledLabelComponent weeklyLbl = new ScaledLabelComponent(
                Component.literal(weeklyStr),
                0.85f,
                theme.dominantGlowArgb(),
                false
        );
        int weeklyW = Math.min(220, Math.max(80, Math.round(Minecraft.getInstance().font.width(weeklyStr) * 0.85f) + 4));
        weeklyLbl.sizing(Sizing.fixed(weeklyW), Sizing.fixed(10));
        weeklyRow.child(weeklyLbl);

        ItemComponent totalSprotaIcon = Components.item(new ItemStack(com.oneshop.item.ModItems.SPROTA.get()));
        totalSprotaIcon.sizing(Sizing.fixed(12), Sizing.fixed(12));
        weeklyRow.child(totalSprotaIcon);

        centerTitleCol.child(weeklyRow);
        topRow.child(centerTitleCol);

        if (isMyFaction) {
            topRow.child(createTokenActionButton(
                    resolveRecruitDeedStack(),
                    "Жетон вербовки",
                    "Жетон вербовки\nПолучить предмет «Житель Государства» для заселения и вербовки нового жителя",
                    0xFF142A1C, 0xFF1E3E29, 0xFF3FB950,
                    () -> openRecruitDeedModal(host, worldData)
            ));
        }
        container.child(topRow);
        container.child(Components.box(Sizing.fill(100), Sizing.fixed(1)).color(Color.ofArgb(theme.borderSubtleArgb())));

        // Scrollable Followers List matching Population Card Design tinted by Faction Color
        FlowLayout listFlow = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        listFlow.padding(Insets.of(2, 6, 0, 6));
        listFlow.gap(5);

        int currentTotalDays = worldData != null ? Math.max(1, worldData.getTotalDays()) : 1;

        if (followers.isEmpty()) {
            LabelComponent emptyLbl = Components.label(
                    Component.literal("У вашей фракции пока нет завербованных последователей.").withStyle(ChatFormatting.DARK_GRAY)
            );
            emptyLbl.maxWidth(420);
            listFlow.child(emptyLbl);
        } else {
            for (NpcVillagerEntry v : followers) {
                FlowLayout card = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(42));
                card.surface(Surface.flat(theme.panelBgArgb()).and(Surface.outline(theme.borderSubtleArgb())));
                card.padding(Insets.of(4));
                card.verticalAlignment(VerticalAlignment.CENTER);
                card.cursorStyle(CursorStyle.HAND);
                card.tooltip(Component.literal("Нажмите, чтобы открыть досье жителя").withStyle(ChatFormatting.GRAY));

                card.mouseEnter().subscribe(() -> card.surface(Surface.flat(theme.cardHoverArgb()).and(Surface.outline(theme.accentArgb()))));
                card.mouseLeave().subscribe(() -> card.surface(Surface.flat(theme.panelBgArgb()).and(Surface.outline(theme.borderSubtleArgb()))));
                card.mouseDown().subscribe((mx, my, button) -> {
                    if (button == 0 && host != null) {
                        UiSoundHelper.playButtonClick();
                        InfluenceBoardPanelBuilder.openVillagerDossierModal(
                                worldData, v, faction, host::openModal, null
                        );
                        return true;
                    }
                    return false;
                });

                // Left: 32x32 Villager Head Avatar (framed by faction color)
                card.child(new VillagerHeadCellComponent(v, faction.getColorRgb(), 32, null));

                // Middle: 3-line info block matching Population card geometry
                FlowLayout info = Containers.verticalFlow(Sizing.content(), Sizing.content());
                info.margins(Insets.left(6));
                info.gap(1);

                Component nameLine = Component.literal(v.getName()).withStyle(ChatFormatting.WHITE)
                        .append(Component.literal(" [" + v.getProfession() + "]").withColor(theme.dominantGlowArgb()));
                LabelComponent nameLbl = Components.label(nameLine);
                nameLbl.maxWidth(330);
                info.child(nameLbl);

                FlowLayout rankRow = Containers.horizontalFlow(Sizing.content(), Sizing.content());
                rankRow.verticalAlignment(VerticalAlignment.CENTER);
                rankRow.gap(5);

                LabelComponent rankLbl = Components.label(
                        Component.literal("Ранг: " + v.formatRank()).withStyle(ChatFormatting.GRAY)
                );
                rankLbl.maxWidth(185);
                rankRow.child(rankLbl);

                ItemStack incomeIconStack = InfluenceBoardPanelBuilder.resolveIncomeIconStack(v);
                ItemComponent markerIcon = Components.item(incomeIconStack);
                markerIcon.sizing(Sizing.fixed(11), Sizing.fixed(11));
                rankRow.child(markerIcon);

                LabelComponent timerLbl = Components.label(
                        Component.literal(v.formatIncomeMarkerText()).withColor(0xFF8BE28B)
                );
                timerLbl.maxWidth(135);
                rankRow.child(timerLbl);
                info.child(rankRow);

                int days = v.getDaysRecruited(currentTotalDays);
                String daysText = days == 0 ? "сегодня" : (days + " дн.");
                LabelComponent locLbl = Components.label(
                        Component.literal("Локация: " + v.getLocation() + " • Завербован: " + daysText).withStyle(ChatFormatting.DARK_GRAY)
                );
                locLbl.maxWidth(330);
                info.child(locLbl);

                card.child(info);
                card.child(hSpacer());

                // Right (in place of Knyaz crown/burden badge): personal income marker + cooldown timer
                FlowLayout incomeBadge = Containers.horizontalFlow(Sizing.content(), Sizing.fixed(22));
                incomeBadge.surface(Surface.flat(theme.cardBgArgb()).and(Surface.outline(theme.accentArgb())));
                incomeBadge.padding(Insets.horizontal(6));
                incomeBadge.margins(Insets.right(6));
                incomeBadge.verticalAlignment(VerticalAlignment.CENTER);
                incomeBadge.gap(4);
                incomeBadge.tooltip(Component.literal(
                        "Производство: " + v.formatIncomeMarkerText()
                                + " (" + v.getIncomeType().getDisplayName() + ")"
                ).withStyle(ChatFormatting.GRAY));

                String badgeText = v.getIncomeAmount() > 0
                        ? ("+" + v.getIncomeAmount() + " / " + v.formatCooldownLabel())
                        : "Без дохода";
                incomeBadge.child(Components.label(
                        Component.literal(badgeText).withColor(theme.dominantGlowArgb())
                ));
                ItemComponent badgeIcon = Components.item(incomeIconStack.copy());
                badgeIcon.sizing(Sizing.fixed(14), Sizing.fixed(14));
                incomeBadge.child(badgeIcon);
                card.child(incomeBadge);

                listFlow.child(card);
            }
        }

        ScrollContainer<FlowLayout> scroll = Containers.verticalScroll(Sizing.fill(100), Sizing.expand(), listFlow);
        if (scrollbar != null) scroll.scrollbar(scrollbar);
        scroll.scrollbarThiccness(4);
        container.child(scroll);

        parent.child(container);
    }

    private static FlowLayout createTokenActionButton(
            ItemStack iconStack,
            String label,
            String tooltipText,
            int bg,
            int hover,
            int border,
            Runnable onClick
    ) {
        FlowLayout btn = Containers.horizontalFlow(Sizing.content(), Sizing.fixed(22));
        btn.verticalAlignment(VerticalAlignment.CENTER);
        btn.surface(Surface.flat(bg).and(Surface.outline(border)));
        btn.padding(Insets.horizontal(7));
        btn.gap(4);
        btn.cursorStyle(CursorStyle.HAND);
        btn.tooltip(Component.literal(tooltipText).withStyle(ChatFormatting.GRAY));

        ItemComponent icon = Components.item(iconStack);
        icon.sizing(Sizing.fixed(13), Sizing.fixed(13));
        btn.child(icon);
        btn.child(Components.label(Component.literal(label).withStyle(ChatFormatting.WHITE)));

        btn.mouseEnter().subscribe(() -> btn.surface(Surface.flat(hover).and(Surface.outline(border))));
        btn.mouseLeave().subscribe(() -> btn.surface(Surface.flat(bg).and(Surface.outline(border))));
        btn.mouseDown().subscribe((mx, my, button) -> {
            if (button == 0) {
                UiSoundHelper.playButtonClick();
                onClick.run();
                return true;
            }
            return false;
        });
        return btn;
    }

    private static final ResourceLocation RECRUIT_DEED_ID =
            ResourceLocation.fromNamespaceAndPath("onetrade", "state_villager_deed");

    private static ItemStack resolveRecruitDeedStack() {
        Item item = BuiltInRegistries.ITEM.get(RECRUIT_DEED_ID);
        if (item != Items.AIR) {
            return new ItemStack(item);
        }
        return new ItemStack(Items.EMERALD);
    }

    private static void openRecruitDeedModal(HostCallbacks host, CharacterWorldData worldData) {
        if (host == null) return;
        int outlineColor = 0xFF3FB950;
        FlowLayout modal = Containers.verticalFlow(Sizing.fixed(300), Sizing.content());
        modal.surface(Surface.flat(0xFF14171E).and(Surface.outline(outlineColor)));
        modal.padding(Insets.of(12));
        modal.gap(8);
        modal.zIndex(10);

        OverlayContainer<FlowLayout> overlay = host.openModal(modal);

        FlowLayout header = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(18));
        header.verticalAlignment(VerticalAlignment.CENTER);
        header.child(Components.label(Component.literal("Жетон вербовки").withStyle(ChatFormatting.WHITE)));
        header.child(hSpacer());
        header.child(createButton("✕", 16, 16, 0xFF22262E, 0xFF353B47, outlineColor, overlay::remove));
        modal.child(header);
        modal.child(Components.box(Sizing.fill(100), Sizing.fixed(1)).color(Color.ofRgb(0xFF2E3442)));

        ItemStack deedStack = resolveRecruitDeedStack();
        FlowLayout previewRow = Containers.horizontalFlow(Sizing.fill(100), Sizing.content());
        previewRow.verticalAlignment(VerticalAlignment.CENTER);
        previewRow.gap(6);
        ItemComponent deedIcon = Components.item(deedStack);
        deedIcon.sizing(Sizing.fixed(18), Sizing.fixed(18));
        previewRow.child(deedIcon);
        LabelComponent deedNameLbl = Components.label(deedStack.getHoverName().copy().withStyle(ChatFormatting.GOLD));
        deedNameLbl.maxWidth(246);
        previewRow.child(deedNameLbl);
        modal.child(previewRow);

        LabelComponent bodyLbl = Components.label(
                Component.literal("Выдаёт одноразовый контракт «Житель Государства» для заселения и вербовки жителя.\nПКМ по свободной кровати и рабочей станции (или повторно по кровати — для иждивенца).")
                        .withStyle(ChatFormatting.GRAY)
        );
        bodyLbl.maxWidth(274);
        modal.child(bodyLbl);

        int liveCount = worldData != null ? worldData.getNpcVillagers().size() : 0;
        OneManagerNpcBridge.VillagerSpawnCost workCost = OneManagerNpcBridge.computeVillagerSpawnCost(liveCount, true);
        OneManagerNpcBridge.VillagerSpawnCost depCost = OneManagerNpcBridge.computeVillagerSpawnCost(liveCount, false);

        FlowLayout costBox = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        costBox.surface(Surface.flat(0xFF101319).and(Surface.outline(0xFF283440)));
        costBox.padding(Insets.of(6));
        costBox.gap(2);

        LabelComponent costTitle = Components.label(
                Component.literal("Стоимость при заселении (текущ. жителей: " + liveCount + "):").withStyle(ChatFormatting.WHITE)
        );
        costTitle.maxWidth(260);
        costBox.child(costTitle);

        LabelComponent workLbl = Components.label(
                Component.literal("• Рабочий: " + workCost.stateBrands() + " Гос. мар. + " + workCost.sprCost() + " $PR")
                        .withStyle(ChatFormatting.GREEN)
        );
        workLbl.maxWidth(260);
        costBox.child(workLbl);

        LabelComponent depLbl = Components.label(
                Component.literal("• Иждивенец: " + depCost.stateBrands() + " Гос. мар. + " + depCost.sprCost() + " $PR")
                        .withStyle(ChatFormatting.GRAY)
        );
        depLbl.maxWidth(260);
        costBox.child(depLbl);

        LabelComponent noteLbl = Components.label(
                Component.literal("Оплата списывается при заселении жителя.").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC)
        );
        noteLbl.maxWidth(260);
        costBox.child(noteLbl);
        modal.child(costBox);

        FlowLayout footer = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(22));
        footer.horizontalAlignment(HorizontalAlignment.CENTER);
        footer.gap(8);
        footer.child(createButton(
                "Получить предмет", 134, 20,
                0xFF142A1C, 0xFF1E3E29, outlineColor,
                () -> {
                    NetworkHandler.sendToServer(new ClaimRecruitDeedC2SPacket());
                    overlay.remove();
                }
        ));
        footer.child(createButton("Отмена", 96, 20, 0xFF22262E, 0xFF2E3440, 0xFF444C5C, overlay::remove));
        modal.child(footer);
    }

    // =========================================================================
    // SUB-TAB 4: PROGRESS (PLACEHOLDER)
    // =========================================================================

    private static void buildProgressTab(FlowLayout parent, FactionColorTheme theme) {
        FlowLayout card = Containers.verticalFlow(Sizing.fill(100), Sizing.fill(100));
        card.surface(Surface.flat(theme.cardBgArgb()).and(Surface.outline(theme.borderSubtleArgb())));
        card.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
        card.gap(6);
        card.child(Components.label(Component.literal("Прогресс фракции").withStyle(ChatFormatting.WHITE)));
        card.child(Components.label(Component.literal("Раздел находится в разработке.").withStyle(ChatFormatting.GRAY)));
        parent.child(card);
    }

    // =========================================================================
    // EDIT MODE ("УПРАВЛЕНИЕ ФРАКЦИЕЙ")
    // =========================================================================

    private static void buildEditMode(
            FlowLayout root,
            FactionData faction,
            FactionEditDraft draft,
            FactionColorTheme theme,
            ScrollContainer.Scrollbar scrollbar,
            HostCallbacks host
    ) {
        FlowLayout topBar = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(22));
        topBar.verticalAlignment(VerticalAlignment.CENTER);
        topBar.child(Components.label(Component.literal("Управление фракцией").withStyle(ChatFormatting.WHITE)));
        topBar.child(hSpacer());

        topBar.child(createButton(
                "Сохранить", 96, 20,
                0xFF16281D, 0xFF1E3829, 0xFF3FB950,
                () -> onSaveEdit(faction, draft, host)
        ).margins(Insets.right(6)));

        topBar.child(createButton(
                "Отмена", 80, 20,
                0xFF1A1D24, 0xFF252932, theme.borderSubtleArgb(),
                host::cancelEditing
        ));
        root.child(topBar);
        root.child(Components.box(Sizing.fill(100), Sizing.fixed(1)).color(Color.ofArgb(theme.borderSubtleArgb())));

        FlowLayout form = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        form.padding(Insets.of(4, 10, 6, 6));
        form.gap(8);

        // 1. Visual editors row: Logo | Banner | Color
        FlowLayout visualsRow = Containers.horizontalFlow(Sizing.fill(100), Sizing.content());
        visualsRow.gap(10);
        visualsRow.verticalAlignment(VerticalAlignment.TOP);

        // 1a. Logo picker card
        FlowLayout logoCard = Containers.verticalFlow(Sizing.content(), Sizing.content());
        logoCard.surface(Surface.flat(theme.cardBgArgb()).and(Surface.outline(theme.borderSubtleArgb())));
        logoCard.padding(Insets.of(8));
        logoCard.gap(5);
        logoCard.horizontalAlignment(HorizontalAlignment.CENTER);
        logoCard.child(Components.label(Component.literal("Символ").withStyle(ChatFormatting.GRAY)));
        ResourceLocation previewTex = draft.logoDirty ? FactionLogoCache.getPreviewTexture() : null;
        String previewHash = (draft.logoDirty && (draft.pendingLogoBytes == null || draft.pendingLogoBytes.length == 0))
                ? ""
                : faction.getLogoHash();
        logoCard.child(new FactionLogoComponent(faction.getId(), previewHash, draft.name, draft.colorRgb, 56, previewTex));
        logoCard.child(createButton(
                "Выбрать с ПК", 104, 18,
                theme.panelBgArgb(), theme.cardHoverArgb(), theme.accentArgb(),
                () -> FactionImagePicker.pickImageAsync(
                        bytes -> {
                            draft.pendingLogoBytes = bytes;
                            draft.logoDirty = true;
                            draft.errorText = "";
                            FactionLogoCache.setPreviewBytes(bytes);
                            host.requestRebuild();
                        },
                        err -> {
                            draft.errorText = err;
                            host.requestRebuild();
                        }
                )
        ));
        logoCard.child(createButton(
                "Сбросить", 104, 16,
                0xFF1A1D24, 0xFF282D38, theme.borderSubtleArgb(),
                () -> {
                    draft.pendingLogoBytes = new byte[0];
                    draft.logoDirty = true;
                    FactionLogoCache.clearPreview();
                    host.requestRebuild();
                }
        ));
        visualsRow.child(logoCard);

        // 1b. Banner picker card (from inventory)
        FlowLayout bannerCard = Containers.verticalFlow(Sizing.content(), Sizing.content());
        bannerCard.surface(Surface.flat(theme.cardBgArgb()).and(Surface.outline(theme.borderSubtleArgb())));
        bannerCard.padding(Insets.of(8));
        bannerCard.gap(5);
        bannerCard.horizontalAlignment(HorizontalAlignment.CENTER);
        bannerCard.child(Components.label(Component.literal("Баннер (флаг)").withStyle(ChatFormatting.GRAY)));
        bannerCard.child(new FactionBannerComponent(draft.banner, draft.colorRgb, 28, 56));
        bannerCard.child(createButton(
                "Из инвентаря", 112, 18,
                theme.panelBgArgb(), theme.cardHoverArgb(), theme.accentArgb(),
                () -> openBannerPickerModal(draft, theme, host)
        ));
        bannerCard.child(createButton(
                "Убрать", 112, 16,
                0xFF1A1D24, 0xFF282D38, theme.borderSubtleArgb(),
                () -> {
                    draft.banner = FactionBannerData.empty();
                    host.requestRebuild();
                }
        ));
        visualsRow.child(bannerCard);

        // 1c. Color picker card
        FlowLayout colorCard = Containers.verticalFlow(Sizing.expand(), Sizing.content());
        colorCard.surface(Surface.flat(theme.cardBgArgb()).and(Surface.outline(theme.borderSubtleArgb())));
        colorCard.padding(Insets.of(8));
        colorCard.gap(6);
        colorCard.horizontalAlignment(HorizontalAlignment.CENTER);
        colorCard.child(Components.label(Component.literal("Цвет фракции").withStyle(ChatFormatting.GRAY)));

        FlowLayout colorSwatchBox = Containers.horizontalFlow(Sizing.fixed(36), Sizing.fixed(36));
        colorSwatchBox.surface(Surface.flat(0xFF000000 | draft.colorRgb).and(Surface.outline(0xFFFFFFFF)));
        colorSwatchBox.cursorStyle(CursorStyle.HAND);
        colorSwatchBox.mouseDown().subscribe((mx, my, btn) -> {
            if (btn == 0) {
                UiSoundHelper.playButtonClick();
                openColorPickerModal(draft, host);
                return true;
            }
            return false;
        });
        colorCard.child(colorSwatchBox);

        colorCard.child(Components.label(Component.literal(FactionColorTheme.formatHex(draft.colorRgb)).withStyle(ChatFormatting.WHITE)));
        colorCard.child(createButton(
                "Выбрать цвет", 112, 18,
                theme.panelBgArgb(), theme.cardHoverArgb(), theme.accentArgb(),
                () -> openColorPickerModal(draft, host)
        ));
        visualsRow.child(colorCard);

        form.child(visualsRow);

        // 2. Text fields
        int fieldW = 430;
        form.child(createLabeledEditBox("Название:", draft.name, FactionData.MAX_NAME_LENGTH, fieldW, val -> draft.name = val));
        form.child(createLabeledEditBox("Девиз / подназвание (опционально):", draft.subtitle, FactionData.MAX_SUBTITLE_LENGTH, fieldW, val -> draft.subtitle = val));
        form.child(createLabeledEditBox("Расы (опционально):", draft.races, FactionData.MAX_RACES_LENGTH, fieldW, val -> draft.races = val));

        FlowLayout descGroup = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        descGroup.gap(3);
        descGroup.child(Components.label(Component.literal("Описание:").withStyle(ChatFormatting.GRAY)));
        MultiLineEditBoxComponent descBox = new MultiLineEditBoxComponent(
                Minecraft.getInstance().font, fieldW, 64,
                Component.literal("Описание фракции..."), Component.literal("Описание")
        );
        descBox.setCharacterLimit(FactionData.MAX_DESCRIPTION_LENGTH);
        descBox.setValue(draft.description);
        descBox.setValueListener(val -> draft.description = val);
        descGroup.child(descBox);
        form.child(descGroup);

        form.child(createLabeledEditBox("Резиденция:", draft.residence, FactionData.MAX_RESIDENCE_LENGTH, fieldW, val -> draft.residence = val));
        form.child(createLabeledEditBox("Адрес резиденции:", draft.residenceAddress, FactionData.MAX_RESIDENCE_ADDRESS_LENGTH, fieldW, val -> draft.residenceAddress = val));

        // 3. Open / Closed Switch (ONLY in Edit Mode)
        FlowLayout switchRow = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(36));
        switchRow.surface(Surface.flat(theme.cardBgArgb()).and(Surface.outline(theme.borderSubtleArgb())));
        switchRow.padding(Insets.of(8));
        switchRow.verticalAlignment(VerticalAlignment.CENTER);
        switchRow.gap(10);

        switchRow.child(Components.label(Component.literal("Принимает новых людей:").withStyle(ChatFormatting.WHITE)));
        switchRow.child(hSpacer());

        boolean isOpen = draft.openForJoining;
        int swBg = isOpen ? 0xFF1A472A : 0xFF4F1A20;
        int swHover = isOpen ? 0xFF236139 : 0xFF6B232B;
        int swBorder = isOpen ? 0xFF3FB950 : 0xFFE5534B;
        String swText = isOpen ? "Открытая (Да)" : "Закрытая (Нет)";

        FlowLayout switchBtn = createButton(
                swText, 130, 20,
                swBg, swHover, swBorder,
                () -> {
                    draft.openForJoining = !draft.openForJoining;
                    host.requestRebuild();
                }
        );
        switchRow.child(switchBtn);
        form.child(switchRow);

        if (draft.errorText != null && !draft.errorText.isEmpty()) {
            LabelComponent errLbl = Components.label(Component.literal(draft.errorText).withStyle(ChatFormatting.RED));
            errLbl.maxWidth(fieldW);
            form.child(errLbl);
        }

        ScrollContainer<FlowLayout> scroll = Containers.verticalScroll(Sizing.fill(100), Sizing.expand(), form);
        if (scrollbar != null) {
            scroll.scrollbar(scrollbar);
        }
        scroll.scrollbarThiccness(4);
        root.child(scroll);
    }

    private static FlowLayout createLabeledEditBox(String label, String initial, int maxLen, int width, Consumer<String> onChange) {
        FlowLayout group = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        group.gap(3);
        group.child(Components.label(Component.literal(label).withStyle(ChatFormatting.GRAY)));
        EditBoxComponent box = new EditBoxComponent(Minecraft.getInstance().font, width, 20, Component.literal(label));
        box.setMaxLength(maxLen);
        box.setValue(initial != null ? initial : "");
        box.setResponder(onChange);
        group.child(box);
        return group;
    }

    private static void onSaveEdit(FactionData faction, FactionEditDraft draft, HostCallbacks host) {
        String cleanName = draft.name != null ? draft.name.trim() : "";
        if (cleanName.isEmpty()) {
            draft.errorText = "Название фракции не может быть пустым!";
            host.requestRebuild();
            return;
        }

        NetworkHandler.sendToServer(new UpdateFactionC2SPacket(
                faction.getId().toString(),
                cleanName,
                draft.subtitle != null ? draft.subtitle : "",
                draft.races != null ? draft.races : "",
                draft.description != null ? draft.description : "",
                draft.residence != null ? draft.residence : "",
                draft.residenceAddress != null ? draft.residenceAddress : "",
                draft.colorRgb,
                draft.openForJoining,
                draft.banner
        ));

        if (draft.logoDirty) {
            byte[] payloadBytes = draft.pendingLogoBytes != null ? draft.pendingLogoBytes : new byte[0];
            NetworkHandler.sendToServer(new UploadFactionLogoC2SPacket(faction.getId().toString(), payloadBytes));
        }

        host.cancelEditing();
    }

    private static void openColorPickerModal(FactionEditDraft draft, HostCallbacks host) {
        AtomicReference<OverlayContainer<FlowLayout>> holder = new AtomicReference<>();
        FlowLayout modal = FactionColorPickerOverlay.buildModal(
                draft.colorRgb,
                rgb -> {
                    draft.colorRgb = rgb & 0xFFFFFF;
                    host.requestRebuild();
                },
                () -> {
                    OverlayContainer<FlowLayout> ov = holder.get();
                    if (ov != null) ov.remove();
                }
        );
        holder.set(host.openModal(modal));
    }

    private static void openBannerPickerModal(FactionEditDraft draft, FactionColorTheme theme, HostCallbacks host) {
        Minecraft mc = Minecraft.getInstance();
        List<ItemStack> banners = new ArrayList<>();
        if (mc.player != null) {
            Inventory inv = mc.player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack stack = inv.getItem(i);
                if (!stack.isEmpty() && stack.getItem() instanceof BannerItem) {
                    banners.add(stack.copy());
                }
            }
        }

        FlowLayout modal = Containers.verticalFlow(Sizing.fixed(300), Sizing.content());
        modal.surface(Surface.flat(0xFF14171E).and(Surface.outline(theme.accentArgb())));
        modal.padding(Insets.of(12));
        modal.gap(8);
        modal.zIndex(10);

        final OverlayContainer<FlowLayout> overlay = host.openModal(modal);

        FlowLayout header = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(18));
        header.verticalAlignment(VerticalAlignment.CENTER);
        header.child(Components.label(Component.literal("Выбрать баннер из инвентаря").withStyle(ChatFormatting.WHITE)));
        header.child(hSpacer());
        header.child(createButton("✕", 16, 16, 0xFF22262E, 0xFF353B47, 0xFF4A5263, overlay::remove));
        modal.child(header);
        modal.child(Components.box(Sizing.fill(100), Sizing.fixed(1)).color(Color.ofArgb(theme.borderSubtleArgb())));

        LabelComponent note = Components.label(Component.literal("Узоры и цвет копируются на страницу фракции; предмет остаётся в инвентаре.").withStyle(ChatFormatting.GRAY));
        note.maxWidth(276);
        modal.child(note);

        if (banners.isEmpty()) {
            LabelComponent noneLbl = Components.label(Component.literal("В вашем инвентаре нет ни одного флага (баннера).").withStyle(ChatFormatting.RED));
            noneLbl.maxWidth(276);
            modal.child(noneLbl);
        } else {
            FlowLayout list = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
            list.gap(4);
            for (ItemStack bannerStack : banners) {
                FactionBannerData data = FactionBannerData.fromItemStack(bannerStack);
                FlowLayout row = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(40));
                row.surface(Surface.flat(theme.cardBgArgb()).and(Surface.outline(theme.borderSubtleArgb())));
                row.padding(Insets.horizontal(8));
                row.gap(8);
                row.verticalAlignment(VerticalAlignment.CENTER);
                row.cursorStyle(CursorStyle.HAND);

                row.child(new FactionBannerComponent(data, draft.colorRgb, 18, 34));

                ItemComponent ic = Components.item(bannerStack);
                ic.sizing(Sizing.fixed(16), Sizing.fixed(16));
                row.child(ic);

                FlowLayout textCol = Containers.verticalFlow(Sizing.expand(), Sizing.content());
                LabelComponent bTitle = Components.label(bannerStack.getHoverName().copy().withStyle(ChatFormatting.WHITE));
                bTitle.maxWidth(190);
                textCol.child(bTitle);
                textCol.child(Components.label(Component.literal("Узоров: " + data.getLayers().size()).withStyle(ChatFormatting.GRAY)));
                row.child(textCol);

                row.mouseEnter().subscribe(() -> row.surface(Surface.flat(theme.cardHoverArgb()).and(Surface.outline(theme.accentArgb()))));
                row.mouseLeave().subscribe(() -> row.surface(Surface.flat(theme.cardBgArgb()).and(Surface.outline(theme.borderSubtleArgb()))));
                row.mouseDown().subscribe((mx, my, btn) -> {
                    if (btn == 0) {
                        UiSoundHelper.playButtonClick();
                        draft.banner = data;
                        overlay.remove();
                        host.requestRebuild();
                        return true;
                    }
                    return false;
                });
                list.child(row);
            }

            ScrollContainer<FlowLayout> scroll = Containers.verticalScroll(Sizing.fill(100), Sizing.fixed(Math.min(180, banners.size() * 44)), list);
            scroll.scrollbarThiccness(4);
            modal.child(scroll);
        }
    }

    private static FlowLayout createButton(String text, int w, int h, int bg, int hover, int border, Runnable onClick) {
        FlowLayout btn = Containers.horizontalFlow(Sizing.fixed(w), Sizing.fixed(h));
        btn.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
        btn.surface(Surface.flat(bg).and(Surface.outline(border)));
        btn.cursorStyle(CursorStyle.HAND);
        btn.child(Components.label(Component.literal(text).withStyle(ChatFormatting.WHITE)));
        btn.mouseEnter().subscribe(() -> btn.surface(Surface.flat(hover).and(Surface.outline(border))));
        btn.mouseLeave().subscribe(() -> btn.surface(Surface.flat(bg).and(Surface.outline(border))));
        btn.mouseDown().subscribe((mx, my, button) -> {
            if (button == 0) {
                UiSoundHelper.playButtonClick();
                onClick.run();
                return true;
            }
            return false;
        });
        return btn;
    }
}
