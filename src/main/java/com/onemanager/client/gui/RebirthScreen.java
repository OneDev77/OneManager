package com.onemanager.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.onemanager.OneManager;
import com.onemanager.client.ClientPacketHandler;
import com.onemanager.client.gui.components.EditBoxComponent;
import com.onemanager.client.gui.components.MultiLineEditBoxComponent;
import com.onemanager.api.OneManagerNpcBridge;
import com.onemanager.data.CharacterWorldData;
import com.onemanager.data.RebirthMode;
import com.onemanager.faction.FactionData;
import com.onemanager.faction.FactionManager;
import com.onemanager.network.NetworkHandler;
import com.onemanager.network.RebirthC2SPacket;
import io.wispforest.owo.ui.base.BaseOwoScreen;
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.ScrollContainer;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.CursorStyle;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import io.wispforest.owo.ui.core.VerticalAlignment;
import io.wispforest.owo.ui.util.ScissorStack;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Screen for character creation, rebirth upon death (DEATH_REBIRTH),
 * rewrite + faction switch via New Life Structure (LIFE_STRUCTURE),
 * and full fresh start via New Destiny (NEW_DESTINY).
 */
public class RebirthScreen extends BaseOwoScreen<FlowLayout> {
    private static final ScrollContainer.Scrollbar DARK_SCROLLBAR = (context, x, y, width, height, trackX, trackY, trackWidth, trackHeight, lastInteractTime, direction, isHovered) -> {
        context.fill(trackX, trackY, trackX + trackWidth, trackY + trackHeight, 0x33000000);
        int thumbColor = isHovered ? 0xFF4A5568 : 0xFF2A2F3A;
        context.fill(x, y, x + width, y + height, thumbColor);
    };

    private final RebirthMode mode;
    private final String defaultCause;
    private final String initialFactionId;

    // Draft character values preserved when switching to/from new faction sub-form
    private String draftName;
    private String draftAge;
    private String draftRace;
    private String draftAppearance;
    private String draftDesc;
    private String draftCause;

    // Faction choice state (for LIFE_STRUCTURE and NEW_DESTINY)
    private boolean creatingFactionScreen = false;
    private boolean createNewFaction = false;
    private String selectedFactionId;
    private String newFactionName = "";
    private String newFactionSubtitle = "";
    private String newFactionRaces = "";
    private String newFactionDescription = "";

    private EditBoxComponent nameBox;
    private EditBoxComponent ageBox;
    private EditBoxComponent raceBox;
    private EditBoxComponent appearanceBox;
    private EditBoxComponent descBox;
    private EditBoxComponent causeBox;

    private EditBoxComponent factionNameBox;
    private EditBoxComponent factionSubtitleBox;
    private EditBoxComponent factionRacesBox;
    private MultiLineEditBoxComponent factionDescBox;

    private LabelComponent errorLabel;

    public RebirthScreen(String defaultCause) {
        this(RebirthMode.DEATH_REBIRTH, "", 18, "", "", "", defaultCause, "");
    }

    public RebirthScreen(
            RebirthMode mode,
            String initialName,
            int initialAge,
            String initialRace,
            String initialAppearance,
            String initialDescription,
            String defaultCause,
            String initialFactionId
    ) {
        super(Component.literal(getScreenTitle(mode)));
        this.mode = mode != null ? mode : RebirthMode.DEATH_REBIRTH;
        this.draftName = initialName != null ? initialName : "";
        this.draftAge = String.valueOf(initialAge > 0 ? initialAge : 18);
        this.draftRace = initialRace != null ? initialRace : "";
        this.draftAppearance = initialAppearance != null ? initialAppearance : "";
        this.draftDesc = initialDescription != null ? initialDescription : "";
        this.defaultCause = defaultCause != null && !defaultCause.trim().isEmpty() ? defaultCause : "Неизвестная причина";
        this.draftCause = this.defaultCause;
        this.initialFactionId = initialFactionId != null ? initialFactionId : "";
        this.selectedFactionId = (this.mode == RebirthMode.LIFE_STRUCTURE) ? this.initialFactionId : "";
    }

    private static String getScreenTitle(RebirthMode mode) {
        if (mode == RebirthMode.NEW_DESTINY) return "Новая Судьба";
        if (mode == RebirthMode.LIFE_STRUCTURE) return "Конструкция Жизни";
        return "Смерть и Новая Жизнь";
    }

    @Override
    protected OwoUIAdapter<FlowLayout> createAdapter() {
        return OwoUIAdapter.create(this, Containers::verticalFlow);
    }

    @Override
    protected void init() {
        super.init();
        if (this.uiAdapter != null) {
            float scale = CharHistoryScreen.getUiScale();
            this.uiAdapter.moveAndResize(0, 0, (int) (this.width / scale), (int) (this.height / scale));
        }
    }

    @Override
    public void resize(Minecraft client, int width, int height) {
        saveCurrentInputsToDraft();
        super.resize(client, width, height);
        if (this.uiAdapter != null) {
            float scale = CharHistoryScreen.getUiScale();
            this.uiAdapter.moveAndResize(0, 0, (int) (this.width / scale), (int) (this.height / scale));
        }
        rebuildScreen();
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(guiGraphics, mouseX, mouseY, partialTick);
        float scale = CharHistoryScreen.getUiScale();
        guiGraphics.pose().pushPose();
        guiGraphics.pose().scale(scale, scale, 1.0f);
        int scaledMouseX = (int) (mouseX / scale);
        int scaledMouseY = (int) (mouseY / scale);
        try {
            if (this.uiAdapter != null) {
                this.uiAdapter.render(guiGraphics, scaledMouseX, scaledMouseY, partialTick);
            }
        } catch (Throwable t) {
            OneManager.LOGGER.error("Error during RebirthScreen render", t);
            try {
                while (true) {
                    ScissorStack.pop();
                }
            } catch (Throwable ignored) {
            }
            RenderSystem.disableScissor();
        }
        guiGraphics.pose().popPose();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        float scale = CharHistoryScreen.getUiScale();
        return this.uiAdapter != null && this.uiAdapter.mouseClicked(mouseX / scale, mouseY / scale, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        float scale = CharHistoryScreen.getUiScale();
        return this.uiAdapter != null && this.uiAdapter.mouseReleased(mouseX / scale, mouseY / scale, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        float scale = CharHistoryScreen.getUiScale();
        return this.uiAdapter != null && this.uiAdapter.mouseScrolled(mouseX / scale, mouseY / scale, scrollX, scrollY);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        float scale = CharHistoryScreen.getUiScale();
        return this.uiAdapter != null && this.uiAdapter.mouseDragged(mouseX / scale, mouseY / scale, button, dragX / scale, dragY / scale);
    }

    private void rebuildScreen() {
        if (this.uiAdapter != null && this.uiAdapter.rootComponent != null) {
            this.uiAdapter.rootComponent.clearChildren();
            build(this.uiAdapter.rootComponent);
        }
    }

    private void saveCurrentInputsToDraft() {
        if (!creatingFactionScreen) {
            if (nameBox != null) draftName = nameBox.getValue();
            if (ageBox != null) draftAge = ageBox.getValue();
            if (raceBox != null) draftRace = raceBox.getValue();
            if (appearanceBox != null) draftAppearance = appearanceBox.getValue();
            if (descBox != null) draftDesc = descBox.getValue();
            if (causeBox != null) draftCause = causeBox.getValue();
        } else {
            if (factionNameBox != null) newFactionName = factionNameBox.getValue();
            if (factionSubtitleBox != null) newFactionSubtitle = factionSubtitleBox.getValue();
            if (factionRacesBox != null) newFactionRaces = factionRacesBox.getValue();
            if (factionDescBox != null) newFactionDescription = factionDescBox.getValue();
        }
    }

    @Override
    protected void build(FlowLayout rootComponent) {
        rootComponent.surface(Surface.VANILLA_TRANSLUCENT);
        rootComponent.horizontalAlignment(HorizontalAlignment.CENTER);
        rootComponent.verticalAlignment(VerticalAlignment.CENTER);

        if (creatingFactionScreen) {
            buildCreateFactionPanel(rootComponent);
        } else {
            buildCharacterPanel(rootComponent);
        }
    }

    private void buildCharacterPanel(FlowLayout rootComponent) {
        float scale = CharHistoryScreen.getUiScale();
        int scaledH = (int) (this.height / scale);

        int panelW = (mode == RebirthMode.DEATH_REBIRTH) ? 340 : 400;
        FlowLayout panel = Containers.verticalFlow(Sizing.fixed(panelW), Sizing.content());
        int outlineColor = (mode == RebirthMode.NEW_DESTINY) ? 0xFF7B3FA0 : 0xFF2E333D;
        panel.surface(Surface.flat(0xFF101216).and(Surface.outline(outlineColor)));
        panel.padding(Insets.of(14));
        panel.horizontalAlignment(HorizontalAlignment.CENTER);

        String titleText = getScreenTitle(mode);
        ChatFormatting titleColor = (mode == RebirthMode.NEW_DESTINY) ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.WHITE;
        panel.child(
                Components.label(Component.literal(titleText).withStyle(titleColor))
                        .shadow(true)
                        .margins(Insets.bottom(8))
        );

        if (mode == RebirthMode.NEW_DESTINY) {
            FlowLayout warnBox = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
            warnBox.surface(Surface.flat(0xFF261215).and(Surface.outline(0xFF8C2D38)));
            warnBox.padding(Insets.of(6));
            warnBox.margins(Insets.bottom(8));
            LabelComponent warnLabel = Components.label(
                    Component.literal("Полный новый старт: будут сброшены персонаж, предки, профессии, инвентарь, эндер-сундук, опыт, $PR, Гос. Марки и фракция.")
                            .withStyle(ChatFormatting.RED)
            );
            warnLabel.maxWidth(panelW - 44);
            warnBox.child(warnLabel);
            panel.child(warnBox);
        }

        int fieldW = panelW - 40;
        FlowLayout form = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        form.gap(2);

        // 1. Name input
        form.child(Components.label(Component.literal("Имя персонажа:").withStyle(ChatFormatting.WHITE)).margins(Insets.bottom(2)));
        nameBox = new EditBoxComponent(Minecraft.getInstance().font, fieldW, 20, Component.literal("Имя"));
        nameBox.setMaxLength(32);
        nameBox.setValue(draftName);
        nameBox.setHint(Component.literal("Введите имя персонажа...").withStyle(ChatFormatting.DARK_GRAY));
        form.child(nameBox.margins(Insets.bottom(6)));

        // 2. Age input
        form.child(Components.label(Component.literal("Возраст персонажа:").withStyle(ChatFormatting.WHITE)).margins(Insets.bottom(2)));
        ageBox = new EditBoxComponent(Minecraft.getInstance().font, fieldW, 20, Component.literal("Возраст"));
        ageBox.setMaxLength(3);
        ageBox.setValue(draftAge);
        ageBox.setFilter(s -> s.matches("\\d*"));
        form.child(ageBox.margins(Insets.bottom(6)));

        // 3. Race input
        form.child(Components.label(Component.literal("Раса:").withStyle(ChatFormatting.WHITE)).margins(Insets.bottom(2)));
        raceBox = new EditBoxComponent(Minecraft.getInstance().font, fieldW, 20, Component.literal("Раса"));
        raceBox.setMaxLength(32);
        raceBox.setValue(draftRace);
        raceBox.setHint(Component.literal("Например: Человек, Эльф, Дворф...").withStyle(ChatFormatting.DARK_GRAY));
        form.child(raceBox.margins(Insets.bottom(6)));

        // 4. Appearance input
        form.child(Components.label(Component.literal("Особенности (внешность):").withStyle(ChatFormatting.WHITE)).margins(Insets.bottom(2)));
        appearanceBox = new EditBoxComponent(Minecraft.getInstance().font, fieldW, 20, Component.literal("Особенности (внешность)"));
        appearanceBox.setMaxLength(100);
        appearanceBox.setValue(draftAppearance);
        appearanceBox.setHint(Component.literal("Рост, цвет глаз, телосложение, приметы...").withStyle(ChatFormatting.DARK_GRAY));
        form.child(appearanceBox.margins(Insets.bottom(6)));

        // 5. Description input
        form.child(Components.label(Component.literal("Описание (история):").withStyle(ChatFormatting.WHITE)).margins(Insets.bottom(2)));
        descBox = new EditBoxComponent(Minecraft.getInstance().font, fieldW, 20, Component.literal("Описание"));
        descBox.setMaxLength(250);
        descBox.setValue(draftDesc);
        descBox.setHint(Component.literal("Биография, происхождение, предыстория...").withStyle(ChatFormatting.DARK_GRAY));
        form.child(descBox.margins(Insets.bottom(6)));

        // 6. Cause of death (ONLY for DEATH_REBIRTH)
        if (mode == RebirthMode.DEATH_REBIRTH) {
            form.child(Components.label(Component.literal("Причина гибели предыдущего:").withStyle(ChatFormatting.GRAY)).margins(Insets.bottom(2)));
            causeBox = new EditBoxComponent(Minecraft.getInstance().font, fieldW, 20, Component.literal("Причина"));
            causeBox.setMaxLength(80);
            causeBox.setValue(draftCause);
            form.child(causeBox.margins(Insets.bottom(6)));
        } else {
            causeBox = null;
        }

        // 7. Faction selection (ONLY for LIFE_STRUCTURE and NEW_DESTINY when OneTrade is loaded)
        if ((mode == RebirthMode.LIFE_STRUCTURE || mode == RebirthMode.NEW_DESTINY) && OneManagerNpcBridge.isOneTradeLoaded()) {
            buildFactionSelectorSection(form, fieldW);
        }

        int maxScrollH = Math.max(160, scaledH - 135);
        int scrollH = Math.min(mode == RebirthMode.DEATH_REBIRTH ? 250 : 340, maxScrollH);
        ScrollContainer<FlowLayout> scroll = Containers.verticalScroll(Sizing.fill(100), Sizing.fixed(scrollH), form);
        scroll.scrollbar(DARK_SCROLLBAR);
        scroll.scrollbarThiccness(4);
        scroll.padding(Insets.right(6));
        panel.child(scroll);

        errorLabel = Components.label(Component.empty());
        errorLabel.color(Color.ofRgb(0xFFFF5555));
        errorLabel.maxWidth(panelW - 36);
        errorLabel.margins(Insets.vertical(6));
        panel.child(errorLabel);

        FlowLayout buttonsRow = Containers.horizontalFlow(Sizing.fill(100), Sizing.content());
        buttonsRow.horizontalAlignment(HorizontalAlignment.CENTER);
        buttonsRow.gap(12);

        String confirmBtnText = switch (mode) {
            case NEW_DESTINY -> "Начать новую судьбу";
            case LIFE_STRUCTURE -> "Сохранить";
            case DEATH_REBIRTH -> "Возродиться";
        };
        int btnW = (panelW - 44) / 2;
        FlowLayout submitBtn = createFlatButton(
                Component.literal(confirmBtnText).withStyle(ChatFormatting.WHITE),
                btnW, 22,
                0xFF22262E, 0xFF2F3540, 0xFF454B58,
                this::onConfirm
        );
        buttonsRow.child(submitBtn);

        FlowLayout cancelBtn = createFlatButton(
                Component.literal("Отмена").withStyle(ChatFormatting.GRAY),
                btnW, 22,
                0xFF1A1D24, 0xFF252932, 0xFF353B46,
                this::onClose
        );
        buttonsRow.child(cancelBtn);

        panel.child(buttonsRow);
        rootComponent.child(panel);
    }

    private static FlowLayout hSpacer() {
        return Containers.horizontalFlow(Sizing.expand(), Sizing.fixed(1));
    }

    private void buildFactionSelectorSection(FlowLayout form, int fieldW) {
        FlowLayout headerRow = Containers.horizontalFlow(Sizing.fixed(fieldW), Sizing.fixed(20));
        headerRow.verticalAlignment(VerticalAlignment.CENTER);
        headerRow.margins(Insets.of(4, 4, 0, 0));

        headerRow.child(Components.label(Component.literal("Выбор фракции (обязательно):").withStyle(ChatFormatting.WHITE)));
        headerRow.child(hSpacer());

        FlowLayout createBtn = createFlatButton(
                Component.literal("+ Создать новую фракцию").withStyle(ChatFormatting.GREEN),
                148, 18,
                0xFF16281D, 0xFF1E3829, 0xFF2D6A44,
                () -> {
                    saveCurrentInputsToDraft();
                    creatingFactionScreen = true;
                    rebuildScreen();
                }
        );
        headerRow.child(createBtn);
        form.child(headerRow);

        if (createNewFaction && !newFactionName.trim().isEmpty()) {
            FlowLayout draftCard = Containers.horizontalFlow(Sizing.fixed(fieldW), Sizing.fixed(28));
            draftCard.surface(Surface.flat(0xFF15291E).and(Surface.outline(0xFF3FB950)));
            draftCard.padding(Insets.of(6));
            draftCard.margins(Insets.bottom(4));
            draftCard.verticalAlignment(VerticalAlignment.CENTER);
            draftCard.gap(6);

            LabelComponent draftLbl = Components.label(
                    Component.literal("Новая фракция: " + newFactionName.trim()).withStyle(ChatFormatting.GREEN)
            );
            draftLbl.maxWidth(fieldW - 95);
            draftCard.child(draftLbl);
            draftCard.child(hSpacer());
            draftCard.child(createFlatButton(
                    Component.literal("Изменить").withStyle(ChatFormatting.WHITE),
                    68, 16,
                    0xFF202630, 0xFF2E3746, 0xFF455268,
                    () -> {
                        saveCurrentInputsToDraft();
                        creatingFactionScreen = true;
                        rebuildScreen();
                    }
            ));
            form.child(draftCard);
        }

        CharacterWorldData wd = ClientPacketHandler.lastKnownWorldData;
        List<FactionData> factions = FactionManager.getFactionsSortedByInfluence(wd);

        FlowLayout listBox = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        listBox.gap(3);
        listBox.padding(Insets.of(4));

        if (factions.isEmpty()) {
            listBox.child(Components.label(Component.literal("Нет доступных фракций — создайте новую!").withStyle(ChatFormatting.GRAY)));
        } else {
            for (FactionData f : factions) {
                String fIdStr = f.getId().toString();
                boolean isOwnCurrent = (mode == RebirthMode.LIFE_STRUCTURE) && fIdStr.equals(initialFactionId);
                boolean selectable = f.isOpenForJoining() || isOwnCurrent;
                boolean isSelected = !createNewFaction && fIdStr.equals(selectedFactionId);

                int fColor = 0xFF000000 | f.getColorRgb();
                int bg = isSelected ? 0xFF1F2735 : (selectable ? 0xFF151820 : 0xFF111318);
                int hover = selectable ? 0xFF232A38 : bg;
                int border = isSelected ? fColor : (selectable ? 0xFF2C3240 : 0xFF1E222A);

                FlowLayout row = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(22));
                row.surface(Surface.flat(bg).and(Surface.outline(border)));
                row.padding(Insets.horizontal(6));
                row.verticalAlignment(VerticalAlignment.CENTER);
                row.gap(6);

                // Small color square
                row.child(Components.box(Sizing.fixed(10), Sizing.fixed(10)).color(Color.ofArgb(fColor)).fill(true));

                String nameStr = f.getName();
                LabelComponent nameLbl = Components.label(
                        Component.literal(nameStr).withStyle(selectable ? ChatFormatting.WHITE : ChatFormatting.DARK_GRAY)
                );
                nameLbl.maxWidth(fieldW - 155);
                row.child(nameLbl);
                row.child(hSpacer());

                int members = FactionManager.getPlayerMemberCount(wd, f.getId());
                String statusText;
                ChatFormatting statusCol;
                if (!f.isOpenForJoining()) {
                    if (isOwnCurrent) {
                        statusText = "Ваша (закрыта)";
                        statusCol = ChatFormatting.YELLOW;
                    } else {
                        statusText = "Закрыта";
                        statusCol = ChatFormatting.RED;
                    }
                } else {
                    statusText = members + " игр.";
                    statusCol = ChatFormatting.GRAY;
                }
                row.child(Components.label(Component.literal(statusText).withStyle(statusCol)));

                if (selectable) {
                    row.cursorStyle(CursorStyle.HAND);
                    row.mouseEnter().subscribe(() -> {
                        if (!(!createNewFaction && fIdStr.equals(selectedFactionId))) {
                            row.surface(Surface.flat(hover).and(Surface.outline(0xFF454E63)));
                        }
                    });
                    row.mouseLeave().subscribe(() -> {
                        boolean sel = !createNewFaction && fIdStr.equals(selectedFactionId);
                        row.surface(Surface.flat(sel ? 0xFF1F2735 : 0xFF151820).and(Surface.outline(sel ? fColor : 0xFF2C3240)));
                    });
                    row.mouseDown().subscribe((mx, my, btn) -> {
                        if (btn == 0) {
                            UiSoundHelper.playButtonClick();
                            saveCurrentInputsToDraft();
                            createNewFaction = false;
                            selectedFactionId = fIdStr;
                            rebuildScreen();
                            return true;
                        }
                        return false;
                    });
                }

                listBox.child(row);
            }
        }

        ScrollContainer<FlowLayout> factionScroll = Containers.verticalScroll(Sizing.fixed(fieldW), Sizing.fixed(92), listBox);
        factionScroll.surface(Surface.flat(0xFF0D0F14).and(Surface.outline(0xFF252A36)));
        factionScroll.scrollbar(DARK_SCROLLBAR);
        factionScroll.scrollbarThiccness(4);
        factionScroll.padding(Insets.right(4));
        form.child(factionScroll.margins(Insets.bottom(4)));
    }

    private void buildCreateFactionPanel(FlowLayout rootComponent) {
        int panelW = 360;
        int fieldW = panelW - 36;
        FlowLayout panel = Containers.verticalFlow(Sizing.fixed(panelW), Sizing.content());
        panel.surface(Surface.flat(0xFF101216).and(Surface.outline(0xFF3D4B63)));
        panel.padding(Insets.of(14));
        panel.horizontalAlignment(HorizontalAlignment.CENTER);

        panel.child(Components.label(Component.literal("Создать новую фракцию").withStyle(ChatFormatting.WHITE))
                .shadow(true)
                .margins(Insets.bottom(10)));

        FlowLayout form = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        form.gap(2);

        // 1. Название
        form.child(Components.label(Component.literal("Название:").withStyle(ChatFormatting.WHITE)).margins(Insets.bottom(2)));
        factionNameBox = new EditBoxComponent(Minecraft.getInstance().font, fieldW, 20, Component.literal("Название"));
        factionNameBox.setMaxLength(FactionData.MAX_NAME_LENGTH);
        factionNameBox.setValue(newFactionName);
        factionNameBox.setHint(Component.literal("Например: Племя Бургов").withStyle(ChatFormatting.DARK_GRAY));
        form.child(factionNameBox.margins(Insets.bottom(6)));

        // 2. Подназвание (опционально)
        form.child(Components.label(Component.literal("Подназвание (опционально):").withStyle(ChatFormatting.GRAY)).margins(Insets.bottom(2)));
        factionSubtitleBox = new EditBoxComponent(Minecraft.getInstance().font, fieldW, 20, Component.literal("Подназвание"));
        factionSubtitleBox.setMaxLength(FactionData.MAX_SUBTITLE_LENGTH);
        factionSubtitleBox.setValue(newFactionSubtitle);
        factionSubtitleBox.setHint(Component.literal("Например: Клыки Леса").withStyle(ChatFormatting.DARK_GRAY));
        form.child(factionSubtitleBox.margins(Insets.bottom(6)));

        // 3. Расы (опционально)
        form.child(Components.label(Component.literal("Расы (опционально):").withStyle(ChatFormatting.GRAY)).margins(Insets.bottom(2)));
        factionRacesBox = new EditBoxComponent(Minecraft.getInstance().font, fieldW, 20, Component.literal("Расы"));
        factionRacesBox.setMaxLength(FactionData.MAX_RACES_LENGTH);
        factionRacesBox.setValue(newFactionRaces);
        factionRacesBox.setHint(Component.literal("Например: Люди, Эльфы...").withStyle(ChatFormatting.DARK_GRAY));
        form.child(factionRacesBox.margins(Insets.bottom(6)));

        // 4. Описание
        form.child(Components.label(Component.literal("Описание:").withStyle(ChatFormatting.WHITE)).margins(Insets.bottom(2)));
        factionDescBox = new MultiLineEditBoxComponent(
                Minecraft.getInstance().font,
                fieldW,
                64,
                Component.literal("История, цели и традиции фракции..."),
                Component.literal("Описание")
        );
        factionDescBox.setCharacterLimit(FactionData.MAX_DESCRIPTION_LENGTH);
        factionDescBox.setValue(newFactionDescription);
        form.child(factionDescBox.margins(Insets.bottom(4)));

        panel.child(form);

        errorLabel = Components.label(Component.empty());
        errorLabel.color(Color.ofRgb(0xFFFF5555));
        errorLabel.maxWidth(fieldW);
        errorLabel.margins(Insets.vertical(6));
        panel.child(errorLabel);

        FlowLayout buttonsRow = Containers.horizontalFlow(Sizing.fill(100), Sizing.content());
        buttonsRow.horizontalAlignment(HorizontalAlignment.CENTER);
        buttonsRow.gap(12);

        int btnW = (fieldW - 12) / 2;
        buttonsRow.child(createFlatButton(
                Component.literal("Готово").withStyle(ChatFormatting.GREEN),
                btnW, 22,
                0xFF16281D, 0xFF1E3829, 0xFF2D6A44,
                this::onConfirmCreateFactionDraft
        ));
        buttonsRow.child(createFlatButton(
                Component.literal("Назад").withStyle(ChatFormatting.GRAY),
                btnW, 22,
                0xFF1A1D24, 0xFF252932, 0xFF353B46,
                () -> {
                    saveCurrentInputsToDraft();
                    creatingFactionScreen = false;
                    rebuildScreen();
                }
        ));

        panel.child(buttonsRow);
        rootComponent.child(panel);
    }

    private void onConfirmCreateFactionDraft() {
        String fName = factionNameBox != null ? factionNameBox.getValue().trim() : "";
        if (fName.isEmpty()) {
            errorLabel.text(Component.literal("Укажите название фракции!"));
            return;
        }
        CharacterWorldData wd = ClientPacketHandler.lastKnownWorldData;
        if (wd != null && wd.getFactionByName(fName) != null) {
            errorLabel.text(Component.literal("Фракция с таким названием уже существует!"));
            return;
        }
        saveCurrentInputsToDraft();
        newFactionName = fName;
        createNewFaction = true;
        creatingFactionScreen = false;
        rebuildScreen();
    }

    private FlowLayout createFlatButton(Component text, int width, int height, int bgColor, int hoverColor, int borderColor, Runnable onClick) {
        FlowLayout btn = Containers.horizontalFlow(Sizing.fixed(width), Sizing.fixed(height));
        btn.alignment(HorizontalAlignment.CENTER, VerticalAlignment.CENTER);
        btn.surface(Surface.flat(bgColor).and(Surface.outline(borderColor)));
        btn.cursorStyle(CursorStyle.HAND);
        btn.child(Components.label(text));

        btn.mouseEnter().subscribe(() -> btn.surface(Surface.flat(hoverColor).and(Surface.outline(borderColor))));
        btn.mouseLeave().subscribe(() -> btn.surface(Surface.flat(bgColor).and(Surface.outline(borderColor))));
        btn.mouseDown().subscribe((mouseX, mouseY, button) -> {
            if (button == 0) {
                UiSoundHelper.playButtonClick();
                onClick.run();
                return true;
            }
            return false;
        });
        return btn;
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (this.uiAdapter != null && this.uiAdapter.charTyped(codePoint, modifiers)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.uiAdapter != null && this.uiAdapter.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void onConfirm() {
        String name = nameBox != null ? nameBox.getValue().trim() : "";
        if (name.isEmpty()) {
            errorLabel.text(Component.literal("Укажите имя персонажа!"));
            return;
        }

        if ((mode == RebirthMode.LIFE_STRUCTURE || mode == RebirthMode.NEW_DESTINY) && OneManagerNpcBridge.isOneTradeLoaded()) {
            if (createNewFaction) {
                if (newFactionName.trim().isEmpty()) {
                    errorLabel.text(Component.literal("Укажите название новой фракции!"));
                    return;
                }
            } else if (selectedFactionId == null || selectedFactionId.trim().isEmpty()) {
                errorLabel.text(Component.literal("Выберите фракцию из списка или создайте новую!"));
                return;
            }
        }

        int age = 18;
        try {
            if (ageBox != null) {
                age = Integer.parseInt(ageBox.getValue().trim());
            }
        } catch (NumberFormatException ignored) {
        }
        if (age <= 0) {
            age = 18;
        }

        String race = raceBox != null ? raceBox.getValue().trim() : "";
        String appearance = appearanceBox != null ? appearanceBox.getValue().trim() : "";
        String desc = descBox != null ? descBox.getValue().trim() : "";

        String cause = "";
        if (mode == RebirthMode.DEATH_REBIRTH && causeBox != null) {
            cause = causeBox.getValue().trim();
            if (cause.isEmpty()) {
                cause = defaultCause;
            }
        }

        NetworkHandler.sendToServer(new RebirthC2SPacket(
                name, age, race, appearance, desc, cause, mode,
                createNewFaction,
                selectedFactionId != null ? selectedFactionId : "",
                newFactionName.trim(),
                newFactionSubtitle.trim(),
                newFactionRaces.trim(),
                newFactionDescription.trim()
        ));

        if (mode == RebirthMode.DEATH_REBIRTH && Minecraft.getInstance().player != null && Minecraft.getInstance().player.isDeadOrDying()) {
            Minecraft.getInstance().player.respawn();
        }

        onClose();
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }
}
