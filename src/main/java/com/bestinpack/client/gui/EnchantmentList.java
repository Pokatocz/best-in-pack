package com.bestinpack.client.gui;

import com.bestinpack.client.Keys;
import com.bestinpack.config.Config;
import com.bestinpack.index.Category;
import com.bestinpack.index.ItemIndex;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The list of enchantments in the {@link OptionsMenu}: those that change a number of the tab, each with a box to tick, and
 * the ticked ones with their level. Ticked are those the pieces get. What is set is kept in the config; an enchantment that
 * is set the way it would be anyway is not named there, so it goes on following the pack.
 */
final class EnchantmentList {
    private static final int ROW_H = 20, LOW_ROW_H = 16;
    private static final int EDGE = OptionsMenu.EDGE + 2, BOX = 9, BUTTON = 12, BAR = 4, GAP = 6;
    private static final int SUMMARY_LINES = 2;

    private final Font font;
    private final Category category;
    /** Called when something was set. */
    private final Runnable changed;
    private Theme theme;

    private List<ItemIndex.EnchantmentEntry> entries = List.of();
    /** The level an enchantment had before its box was unticked, to give it back when it is ticked again. */
    private final Map<String, Integer> levels = new HashMap<>();
    private int x, y, w, rowH = ROW_H, rows = 1, levelW, nameW;
    private double first;
    private boolean dragging;

    EnchantmentList(Font font, Theme theme, Category category, Runnable changed) {
        this.font = font;
        this.theme = theme;
        this.category = category;
        this.changed = changed;
    }

    void restyle(Theme theme) {
        this.theme = theme;
    }

    // ------------------------------------------------------------------ size and place

    /** Reads the enchantments of the tab; false when there is nothing to list. */
    boolean read() {
        entries = ItemIndex.enchantments(category);
        nameW = 0;
        levelW = font.width("XVIII") + 4;   // the widest up to XX: nothing moves when a level changes
        for (ItemIndex.EnchantmentEntry e : entries) {
            nameW = Math.max(nameW, font.width(e.name()));
            levelW = Math.max(levelW, font.width(e.levelText(Math.max(e.top(), e.level()))) + 4);
        }
        return !entries.isEmpty();
    }

    /** How high the list is when it may be {@code most} high: lines with room around them, or closer ones when they are many. */
    int fit(int most) {
        rowH = entries.size() * ROW_H <= most ? ROW_H : LOW_ROW_H;
        rows = Math.max(1, Math.min(entries.size(), most / rowH));
        first = Math.max(0, Math.min(first, entries.size() - rows));
        return rows * rowH;
    }

    int width() {
        return EDGE + BOX + GAP + Math.min(nameW, 150) + GAP + BUTTON + levelW + BUTTON + EDGE + (scrolls() ? BAR + 2 : 0);
    }

    void at(int x, int y, int w) {
        this.x = x;
        this.y = y;
        this.w = w;
    }

    int size() {
        return entries.size();
    }

    private boolean scrolls() {
        return entries.size() > rows;
    }

    /** What is ticked, in short: "Efficiency V, Sharpness V", in two lines when they are more, with the number of those that have no room. */
    List<String> summary(int width) {
        List<String> on = new ArrayList<>();
        for (ItemIndex.EnchantmentEntry e : entries) if (e.level() > 0) on.add((e.name() + " " + e.levelText(e.level())).trim());
        if (on.isEmpty()) return List.of(Component.translatable("bestinpack.options.enchantments.none").getString());
        List<String> out = new ArrayList<>();
        for (int i = 0; i < on.size() && out.size() < SUMMARY_LINES; ) {
            boolean last = out.size() == SUMMARY_LINES - 1;
            String s = on.get(i++);
            while (i < on.size() && font.width(s + ", " + on.get(i) + after(on.size() - i - 1, last)) <= width) s += ", " + on.get(i++);
            String rest = after(on.size() - i, last);
            out.add(clip(s, width - font.width(rest)) + rest);
        }
        return out;
    }

    /** How a line of the summary goes on: a comma, or on the last one the number of those that are not named. */
    private static String after(int left, boolean last) {
        return left == 0 ? "" : last ? " +" + left : ",";
    }

    // ------------------------------------------------------------------ where things are

    private int rowY(int row) {
        return y + row * rowH;
    }

    private int plusX() {
        return x + w - EDGE - (scrolls() ? BAR + 2 : 0) - BUTTON;
    }

    private int minusX() {
        return plusX() - levelW - BUTTON;
    }

    /** The row on screen under the mouse, or -1. */
    private int rowAt(double mx, double my) {
        if (mx < x || mx >= x + w - (scrolls() ? EDGE + BAR : 0) || my < rowY(0) || my >= rowY(rows)) return -1;
        return (int) ((my - rowY(0)) / rowH);
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ------------------------------------------------------------------ drawing

    void draw(GuiGraphics context, int mouseX, int mouseY, int selected, List<Component> tooltip) {
        int over = rowAt(mouseX, mouseY);
        for (int row = 0; row < rows && (int) first + row < entries.size(); row++) {
            int index = (int) first + row;
            ItemIndex.EnchantmentEntry e = entries.get(index);
            int ry = rowY(row), ty = ry + (rowH - font.lineHeight) / 2 + 1;
            boolean on = e.level() > 0;
            boolean overMinus = on && inside(mouseX, mouseY, minusX(), ry, BUTTON, rowH), overPlus = on && inside(mouseX, mouseY, plusX(), ry, BUTTON, rowH);
            boolean overName = row == over && (!on || mouseX < minusX());
            if (overName || index == selected) {
                context.fill(x + 2, ry, on && index != selected ? minusX() - 3 : plusX() + BUTTON + 3, ry + rowH, theme.windowHover());
            }

            box(context, x + EDGE, ry + (rowH - BOX) / 2, on);
            int nameX = x + EDGE + BOX + GAP;
            text(context, clip(e.name(), (on ? minusX() - GAP : plusX() + BUTTON) - nameX), nameX, ty, on ? theme.text() : theme.dim());
            if (on) {
                int by = ry + (rowH - BUTTON) / 2;
                button(context, font, "-", minusX(), by, BUTTON, overMinus, e.level() > 1);
                button(context, font, "+", plusX(), by, BUTTON, overPlus, e.level() < 255);
                String number = e.levelText(e.level());
                // A level this pack does not have is shown in another colour.
                text(context, number, minusX() + BUTTON + (levelW - font.width(number)) / 2 + 1, ty, e.level() > e.top() ? theme.over() : theme.enchanted());
            }

            if (overMinus || overPlus) {
                tooltip.add(Component.translatable("bestinpack.enchantments.step"));
            } else if (overName) {
                tooltip.add(Component.literal(e.name()));
                if (!e.about().isEmpty()) tooltip.add(Component.literal(e.about()).withStyle(ChatFormatting.GRAY));
                if (!e.modName().equalsIgnoreCase("minecraft")) tooltip.add(Component.literal(e.modName()).withStyle(ChatFormatting.BLUE));
                if (!e.always()) tooltip.add(Component.translatable("bestinpack.enchantments.sometimes").withStyle(ChatFormatting.YELLOW));
                tooltip.add(Component.translatable("bestinpack.enchantments.highest", e.levelText(e.top())).withStyle(ChatFormatting.GRAY));
            }
        }
        if (scrolls()) {
            int bx = barX(), top = rowY(0), track = rows * rowH, thumb = thumbH();
            int by = top + (int) ((track - thumb) * first / (entries.size() - rows));
            context.fill(bx, top, bx + BAR, top + track, theme.track());
            context.fill(bx, by, bx + BAR, by + thumb, dragging || overBar(mouseX, mouseY) ? theme.thumbActive() : theme.thumb());
        }
    }

    private int barX() {
        return x + w - EDGE - BAR + 2;
    }

    private boolean overBar(double mx, double my) {
        return scrolls() && inside(mx, my, barX() - 2, rowY(0), BAR + 4, rows * rowH);
    }

    private int thumbH() {
        return Math.max(10, rows * rowH * rows / entries.size());
    }

    private void text(GuiGraphics context, String s, int tx, int ty, int color) {
        context.drawString(font, s, tx, ty, color, theme.shadow());
    }

    /** A small button that looks like the big ones; one that can do nothing is dark. */
    private static void button(GuiGraphics context, Font font, String label, int bx, int by, int bw, boolean over, boolean active) {
        context.fill(bx, by, bx + bw, by + BUTTON, over && active ? 0xFFFFFFFF : 0xFF000000);
        context.fill(bx + 1, by + 1, bx + bw - 1, by + BUTTON - 1, active ? 0xFF6F6F6F : 0xFF3A3A3A);
        if (active) {
            context.fill(bx + 1, by + 1, bx + bw - 1, by + 2, 0xFFA8A8A8);
            context.fill(bx + 1, by + BUTTON - 2, bx + bw - 1, by + BUTTON - 1, 0xFF505050);
        }
        context.drawString(font, label, bx + (bw - font.width(label) + 1) / 2, by + 2, active ? 0xFFFFFFFF : 0xFF909090, active);
    }

    static void button(GuiGraphics context, Font font, String label, int bx, int by, int bw, boolean over) {
        button(context, font, label, bx, by, bw, over, true);
    }

    /** A box to tick, 9 by 9. */
    private static void box(GuiGraphics context, int bx, int by, boolean ticked) {
        context.fill(bx, by, bx + BOX, by + BOX, 0xFFA0A0A0);
        context.fill(bx + 1, by + 1, bx + BOX - 1, by + BOX - 1, 0xFF000000);
        if (!ticked) return;
        // down two steps, then up four
        int[][] tick = {{2, 4}, {3, 5}, {4, 4}, {5, 3}, {6, 2}};
        for (int[] p : tick) context.fill(bx + p[0], by + p[1], bx + p[0] + 1, by + p[1] + 2, 0xFF55FF55);
    }

    private String clip(String s, int width) {
        if (font.width(s) <= width) return s;
        return font.plainSubstrByWidth(s, Math.max(0, width - font.width("…"))) + "…";
    }

    // ------------------------------------------------------------------ setting

    /** True when something in this list is not the way it is by itself. */
    boolean isSet() {
        for (ItemIndex.EnchantmentEntry e : entries) if (Config.get().enchantment(e.id()) != null) return true;
        return false;
    }

    private void set(ItemIndex.EnchantmentEntry e, int level) {
        // What an enchantment does without a setting needs none.
        Integer v = level == 0 ? (e.always() ? (Integer) 0 : null) : level == e.top() ? (e.always() ? null : (Integer) (-1)) : (Integer) level;
        Config.get().enchantment(e.id(), v);
        reload();
    }

    private void reload() {
        Gfx.clickSound();
        read();
        changed.run();
    }

    /** Everything in this list the way it is by itself. */
    void reset() {
        for (ItemIndex.EnchantmentEntry e : entries) Config.get().enchantment(e.id(), null);
        levels.clear();
        reload();
    }

    /** Ticks an enchantment, with the level it had before, or unticks it. */
    void tick(int index) {
        if (index >= entries.size()) return;
        ItemIndex.EnchantmentEntry e = entries.get(index);
        if (e.level() > 0) levels.put(e.id(), e.level());
        set(e, e.level() > 0 ? 0 : levels.getOrDefault(e.id(), e.top()));
    }

    /** A level more or less, ten with Shift. */
    void step(int index, int by) {
        if (index >= entries.size()) return;
        ItemIndex.EnchantmentEntry e = entries.get(index);
        if (e.level() == 0) return;
        int now = Math.max(1, Math.min(255, e.level() + by * (Keys.shiftDown() ? 10 : 1)));
        if (now != e.level()) set(e, now);
    }

    void click(double mx, double my) {
        if (overBar(mx, my)) {
            dragging = true;
            drag(my);
            return;
        }
        int row = rowAt(mx, my), index = (int) first + row;
        if (row < 0 || index >= entries.size()) return;
        if (entries.get(index).level() == 0 || mx < minusX() - 1) tick(index);
        else if (mx < minusX() + BUTTON) step(index, -1);
        else if (mx >= plusX() && mx < plusX() + BUTTON) step(index, 1);
    }

    boolean drag(double my) {
        if (!dragging) return false;
        int track = rows * rowH, thumb = thumbH();
        double part = (my - rowY(0) - thumb / 2.0) / Math.max(1, track - thumb);
        first = Math.rint(Math.max(0, Math.min(1, part)) * (entries.size() - rows));
        return true;
    }

    void release() {
        dragging = false;
    }

    void scroll(double amount) {
        if (scrolls()) first = Math.max(0, Math.min(entries.size() - rows, first - amount));
    }

    /** Scrolls so that this one can be seen. */
    void show(int index) {
        first = Math.max(Math.min(first, index), index - rows + 1);
    }

    // ------------------------------------------------------------------ hooks for the headless self-test

    /** The middle of a part of the row of an enchantment ("box", "minus", "plus", "name"); scrolls to it. Null when the row has no such part. */
    double[] centerForTest(String id, String part) {
        for (int i = 0; i < entries.size(); i++) {
            if (!entries.get(i).id().equals(id)) continue;
            show(i);
            double cy = rowY(i - (int) first) + rowH / 2.0;
            boolean on = entries.get(i).level() > 0;
            return switch (part) {
                case "box" -> new double[]{x + EDGE + BOX / 2.0, cy};
                case "minus" -> on ? new double[]{minusX() + BUTTON / 2.0, cy} : null;
                case "plus" -> on ? new double[]{plusX() + BUTTON / 2.0, cy} : null;
                default -> new double[]{x + EDGE + BOX + GAP + 10, cy};
            };
        }
        return null;
    }

    List<ItemIndex.EnchantmentEntry> entriesForTest() {
        return entries;
    }

    int rowsForTest() {
        return rows;
    }

    /** The middle of the scrollbar's track at its top, or null when everything fits. */
    double[] barForTest() {
        return scrolls() ? new double[]{barX() + BAR / 2.0, rowY(0) + 1} : null;
    }

    double firstForTest() {
        return first;
    }
}
