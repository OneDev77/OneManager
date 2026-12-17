package com.onemanager.client.gui.components;

import io.wispforest.owo.ui.base.BaseComponent;
import io.wispforest.owo.ui.core.CursorStyle;
import io.wispforest.owo.ui.core.OwoUIDrawContext;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.inject.GreedyInputComponent;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Self-contained owo-ui multiline text input with word wrapping, selection, clipboard support,
 * and mouse/keyboard navigation that renders without vanilla AbstractScrollWidget's unscaled scissor.
 */
public class MultiLineEditBoxComponent extends BaseComponent implements GreedyInputComponent {

    private static final int PAD_X = 4;
    private static final int PAD_Y = 4;

    private record LineSpan(int start, int end) {}

    private final Font font;
    private final Component placeholder;
    private final int innerWidth;

    private String value = "";
    private int characterLimit = 400;
    private Consumer<String> valueListener = s -> {};

    private int cursor = 0;
    private int selectCursor = 0;
    private boolean focused = false;
    private long focusedTimeMs = 0L;
    private int scrollLineOffset = 0;
    private final List<LineSpan> lines = new ArrayList<>();

    public MultiLineEditBoxComponent(Font font, int width, int height, Component placeholder, Component title) {
        this.font = font;
        this.placeholder = placeholder != null ? placeholder : Component.empty();
        this.innerWidth = Math.max(24, width - PAD_X * 2 - 4);
        this.sizing(Sizing.fixed(width), Sizing.fixed(height));
        this.cursorStyle(CursorStyle.TEXT);
        rebuildLines();
    }

    public String getValue() {
        return value;
    }

    public void setValue(String newValue) {
        String clamped = clampLength(newValue != null ? newValue : "");
        if (!clamped.equals(this.value)) {
            this.value = clamped;
            this.cursor = clamped.length();
            this.selectCursor = this.cursor;
            rebuildLines();
            ensureCursorVisible();
            valueListener.accept(this.value);
        }
    }

    public void setCharacterLimit(int limit) {
        this.characterLimit = Math.max(1, limit);
        if (this.value.length() > this.characterLimit) {
            setValue(this.value.substring(0, this.characterLimit));
        }
    }

    public void setValueListener(Consumer<String> listener) {
        this.valueListener = listener != null ? listener : s -> {};
    }

    @Override
    public boolean canFocus(FocusSource source) {
        return true;
    }

    @Override
    public void onFocusGained(FocusSource source) {
        super.onFocusGained(source);
        this.focused = true;
        this.focusedTimeMs = Util.getMillis();
    }

    @Override
    public void onFocusLost() {
        super.onFocusLost();
        this.focused = false;
    }

    private String clampLength(String s) {
        if (s.length() <= characterLimit) return s;
        return s.substring(0, characterLimit);
    }

    private void rebuildLines() {
        lines.clear();
        int len = value.length();
        if (len == 0) {
            lines.add(new LineSpan(0, 0));
            return;
        }
        int pos = 0;
        while (pos <= len) {
            int nl = value.indexOf('\n', pos);
            int paraEnd = nl >= 0 ? nl : len;
            if (pos == paraEnd) {
                lines.add(new LineSpan(pos, pos));
            } else {
                int segStart = pos;
                while (segStart < paraEnd) {
                    String rem = value.substring(segStart, paraEnd);
                    String fitted = font.plainSubstrByWidth(rem, innerWidth);
                    int take = fitted.length();
                    if (take <= 0) {
                        take = 1;
                    } else if (segStart + take < paraEnd) {
                        int lastSpace = rem.lastIndexOf(' ', take);
                        if (lastSpace > 0) {
                            take = lastSpace + 1;
                        }
                    }
                    lines.add(new LineSpan(segStart, segStart + take));
                    segStart += take;
                }
            }
            if (nl < 0) break;
            pos = nl + 1;
            if (pos == len) {
                lines.add(new LineSpan(len, len));
                break;
            }
        }
    }

    private int visibleLineCapacity() {
        int lineH = Math.max(9, font.lineHeight);
        return Math.max(1, (this.height - PAD_Y * 2) / lineH);
    }

    private void clampScroll() {
        int maxScroll = Math.max(0, lines.size() - visibleLineCapacity());
        scrollLineOffset = Math.max(0, Math.min(maxScroll, scrollLineOffset));
    }

    private int findLineForCursor(int pos) {
        for (int i = 0; i < lines.size(); i++) {
            LineSpan span = lines.get(i);
            if (pos >= span.start() && pos < span.end()) {
                return i;
            }
            if (pos == span.end() && (i == lines.size() - 1 || lines.get(i + 1).start() != pos || value.charAt(Math.max(0, pos - 1)) == '\n')) {
                return i;
            }
        }
        return Math.max(0, lines.size() - 1);
    }

    private void ensureCursorVisible() {
        int cursorLine = findLineForCursor(cursor);
        int cap = visibleLineCapacity();
        if (cursorLine < scrollLineOffset) {
            scrollLineOffset = cursorLine;
        } else if (cursorLine >= scrollLineOffset + cap) {
            scrollLineOffset = cursorLine - cap + 1;
        }
        clampScroll();
    }

    private void seekCursorFromLocal(double localX, double localY, boolean keepSelection) {
        if (lines.isEmpty()) return;
        int lineH = Math.max(9, font.lineHeight);
        int lineIdx = scrollLineOffset + Math.max(0, (int) Math.floor((localY - PAD_Y) / lineH));
        lineIdx = Math.max(0, Math.min(lines.size() - 1, lineIdx));
        LineSpan span = lines.get(lineIdx);
        String lineText = value.substring(span.start(), span.end());
        int relX = Math.max(0, (int) Math.round(localX - PAD_X));
        int offset = font.plainSubstrByWidth(lineText, relX).length();
        cursor = Math.max(0, Math.min(value.length(), span.start() + offset));
        if (!keepSelection) {
            selectCursor = cursor;
        }
        ensureCursorVisible();
    }

    private void replaceSelection(String insert) {
        int start = Math.min(cursor, selectCursor);
        int end = Math.max(cursor, selectCursor);
        String cleanInsert = insert != null ? insert.replace("\r", "") : "";
        int available = Math.max(0, characterLimit - (value.length() - (end - start)));
        if (cleanInsert.length() > available) {
            cleanInsert = cleanInsert.substring(0, available);
        }
        value = value.substring(0, start) + cleanInsert + value.substring(end);
        cursor = start + cleanInsert.length();
        selectCursor = cursor;
        rebuildLines();
        ensureCursorVisible();
        valueListener.accept(value);
    }

    private static boolean isAllowedChar(char c) {
        return c != 167 && c >= ' ' && c != 127;
    }

    @Override
    public boolean onMouseDown(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return false;
        }
        if (this.focusHandler() != null) {
            this.focusHandler().focus(this, FocusSource.MOUSE_CLICK);
        }
        this.focused = true;
        this.focusedTimeMs = Util.getMillis();
        seekCursorFromLocal(mouseX, mouseY, Screen.hasShiftDown());
        return true;
    }

    @Override
    public boolean onMouseDrag(double mouseX, double mouseY, double deltaX, double deltaY, int button) {
        if (button == 0 && focused) {
            seekCursorFromLocal(mouseX, mouseY, true);
            return true;
        }
        return false;
    }

    @Override
    public boolean onMouseScroll(double mouseX, double mouseY, double amount) {
        if (lines.size() <= visibleLineCapacity()) {
            return false;
        }
        scrollLineOffset += (amount > 0 ? -1 : 1);
        clampScroll();
        return true;
    }

    @Override
    public boolean onKeyPress(int keyCode, int scanCode, int modifiers) {
        if (!focused) {
            return false;
        }
        boolean ctrl = Screen.hasControlDown();
        boolean shift = Screen.hasShiftDown();

        if (ctrl && keyCode == GLFW.GLFW_KEY_A) {
            selectCursor = 0;
            cursor = value.length();
            ensureCursorVisible();
            return true;
        }
        if (ctrl && keyCode == GLFW.GLFW_KEY_C) {
            if (cursor != selectCursor) {
                int s = Math.min(cursor, selectCursor);
                int e = Math.max(cursor, selectCursor);
                Minecraft.getInstance().keyboardHandler.setClipboard(value.substring(s, e));
            }
            return true;
        }
        if (ctrl && keyCode == GLFW.GLFW_KEY_X) {
            if (cursor != selectCursor) {
                int s = Math.min(cursor, selectCursor);
                int e = Math.max(cursor, selectCursor);
                Minecraft.getInstance().keyboardHandler.setClipboard(value.substring(s, e));
                replaceSelection("");
            }
            return true;
        }
        if (ctrl && keyCode == GLFW.GLFW_KEY_V) {
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
            if (clip != null && !clip.isEmpty()) {
                StringBuilder filtered = new StringBuilder();
                for (int i = 0; i < clip.length(); i++) {
                    char ch = clip.charAt(i);
                    if (ch == '\n' || isAllowedChar(ch)) {
                        filtered.append(ch);
                    }
                }
                replaceSelection(filtered.toString());
            }
            return true;
        }

        switch (keyCode) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                replaceSelection("\n");
                focusedTimeMs = Util.getMillis();
                return true;
            }
            case GLFW.GLFW_KEY_BACKSPACE -> {
                if (cursor != selectCursor) {
                    replaceSelection("");
                } else if (cursor > 0) {
                    selectCursor = cursor - 1;
                    replaceSelection("");
                }
                focusedTimeMs = Util.getMillis();
                return true;
            }
            case GLFW.GLFW_KEY_DELETE -> {
                if (cursor != selectCursor) {
                    replaceSelection("");
                } else if (cursor < value.length()) {
                    selectCursor = cursor + 1;
                    replaceSelection("");
                }
                focusedTimeMs = Util.getMillis();
                return true;
            }
            case GLFW.GLFW_KEY_LEFT -> {
                if (!shift && cursor != selectCursor) {
                    cursor = Math.min(cursor, selectCursor);
                    selectCursor = cursor;
                } else if (cursor > 0) {
                    cursor--;
                    if (!shift) selectCursor = cursor;
                }
                ensureCursorVisible();
                focusedTimeMs = Util.getMillis();
                return true;
            }
            case GLFW.GLFW_KEY_RIGHT -> {
                if (!shift && cursor != selectCursor) {
                    cursor = Math.max(cursor, selectCursor);
                    selectCursor = cursor;
                } else if (cursor < value.length()) {
                    cursor++;
                    if (!shift) selectCursor = cursor;
                }
                ensureCursorVisible();
                focusedTimeMs = Util.getMillis();
                return true;
            }
            case GLFW.GLFW_KEY_UP -> {
                int lineIdx = findLineForCursor(cursor);
                if (lineIdx > 0) {
                    LineSpan curSpan = lines.get(lineIdx);
                    int targetX = font.width(value.substring(curSpan.start(), Math.min(cursor, curSpan.end())));
                    LineSpan prevSpan = lines.get(lineIdx - 1);
                    String prevStr = value.substring(prevSpan.start(), prevSpan.end());
                    cursor = prevSpan.start() + font.plainSubstrByWidth(prevStr, targetX).length();
                } else {
                    cursor = 0;
                }
                if (!shift) selectCursor = cursor;
                ensureCursorVisible();
                focusedTimeMs = Util.getMillis();
                return true;
            }
            case GLFW.GLFW_KEY_DOWN -> {
                int lineIdx = findLineForCursor(cursor);
                if (lineIdx + 1 < lines.size()) {
                    LineSpan curSpan = lines.get(lineIdx);
                    int targetX = font.width(value.substring(curSpan.start(), Math.min(cursor, curSpan.end())));
                    LineSpan nextSpan = lines.get(lineIdx + 1);
                    String nextStr = value.substring(nextSpan.start(), nextSpan.end());
                    cursor = nextSpan.start() + font.plainSubstrByWidth(nextStr, targetX).length();
                } else {
                    cursor = value.length();
                }
                if (!shift) selectCursor = cursor;
                ensureCursorVisible();
                focusedTimeMs = Util.getMillis();
                return true;
            }
            case GLFW.GLFW_KEY_HOME -> {
                LineSpan span = lines.get(findLineForCursor(cursor));
                cursor = span.start();
                if (!shift) selectCursor = cursor;
                ensureCursorVisible();
                return true;
            }
            case GLFW.GLFW_KEY_END -> {
                LineSpan span = lines.get(findLineForCursor(cursor));
                cursor = span.end();
                if (!shift) selectCursor = cursor;
                ensureCursorVisible();
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    @Override
    public boolean onCharTyped(char chr, int modifiers) {
        if (!focused) {
            return false;
        }
        if (isAllowedChar(chr)) {
            replaceSelection(Character.toString(chr));
            this.focusedTimeMs = Util.getMillis();
            return true;
        }
        return false;
    }

    @Override
    public void draw(OwoUIDrawContext context, int mouseX, int mouseY, float partialTicks, float delta) {
        clampScroll();

        int borderCol = focused ? 0xFFFFFFFF : 0xFF5A6270;
        context.fill(this.x, this.y, this.x + this.width, this.y + this.height, 0xFF0A0C10);
        context.renderOutline(this.x, this.y, this.width, this.height, borderCol);

        int lineH = Math.max(9, font.lineHeight);
        int textStartX = this.x + PAD_X;
        int textStartY = this.y + PAD_Y;
        int maxVisible = visibleLineCapacity();

        if (value.isEmpty() && !focused) {
            context.drawString(font, placeholder, textStartX, textStartY, 0xFF6A7280, false);
            return;
        }

        int selStartAll = Math.min(cursor, selectCursor);
        int selEndAll = Math.max(cursor, selectCursor);
        boolean hasSel = selEndAll > selStartAll;
        int cursorLineIdx = findLineForCursor(cursor);

        int endLine = Math.min(lines.size(), scrollLineOffset + maxVisible);
        for (int lineIdx = scrollLineOffset; lineIdx < endLine; lineIdx++) {
            LineSpan span = lines.get(lineIdx);
            int drawY = textStartY + (lineIdx - scrollLineOffset) * lineH;
            String lineStr = value.substring(span.start(), span.end());

            if (hasSel) {
                int s = Math.max(span.start(), selStartAll);
                int e = Math.min(span.end(), selEndAll);
                if (e > s) {
                    int x1 = textStartX + font.width(value.substring(span.start(), s));
                    int x2 = textStartX + font.width(value.substring(span.start(), e));
                    context.fill(x1, drawY - 1, Math.min(this.x + this.width - 2, x2), drawY + lineH - 1, 0x803366CC);
                }
            }

            if (!lineStr.isEmpty()) {
                context.drawString(font, lineStr, textStartX, drawY, 0xFFE6EAF0, false);
            }

            if (focused && lineIdx == cursorLineIdx && ((Util.getMillis() - focusedTimeMs) / 300L) % 2L == 0L) {
                int clampedCursor = Math.max(span.start(), Math.min(span.end(), cursor));
                int cursorX = textStartX + font.width(value.substring(span.start(), clampedCursor));
                context.fill(cursorX, drawY - 1, cursorX + 1, drawY + lineH - 1, 0xFFFFFFFF);
            }
        }

        if (lines.size() > maxVisible) {
            int trackH = Math.max(6, this.height - 4);
            int thumbH = Math.max(8, Math.round(trackH * (maxVisible / (float) lines.size())));
            int maxScroll = Math.max(1, lines.size() - maxVisible);
            int thumbY = this.y + 2 + Math.round((trackH - thumbH) * (scrollLineOffset / (float) maxScroll));
            context.fill(this.x + this.width - 3, this.y + 2, this.x + this.width - 1, this.y + this.height - 2, 0x44222630);
            context.fill(this.x + this.width - 3, thumbY, this.x + this.width - 1, thumbY + thumbH, 0xFF7B879B);
        }
    }
}
