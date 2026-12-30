package com.bestinpack.client.gui;

import com.bestinpack.client.Keys;
import com.bestinpack.index.Category;
import com.bestinpack.index.ItemIndex;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * The window under the "Options" button: a few switches for what the table shows and, a step further in the same window,
 * the enchantments that count and the controls. While it is open the rest of the screen is dimmed and does nothing.
 */
final class OptionsMenu {
    enum Page { MENU, ENCHANTMENTS, CONTROLS }

    /** The lines of the first page. */
    enum Line {
        HAVE(22), DETAILS(22), ENCHANTED(22),
        /** The enchantments that count, right under their switch: leads to the list of them. Higher when they take two lines. */
        CHOSEN(17),
        RULE(7), CONTROLS(22);

        final int height;

        Line(int height) {
            this.height = height;
        }
    }

    static final int EDGE = 6;
    private static final int MIN_W = 190, MARGIN = 4, HEAD_H = 23;
    private static final int ICON = 16, TEXT_X = EDGE + ICON + 6, SWITCH_W = 24, SWITCH_H = 12;
    private static final int BUTTON_H = 12;

    private final BestInPackScreen screen;
    private final Font font;
    private final Category category;
    private final EnchantmentList list;
    private final ItemStack bag = new ItemStack(Items.BUNDLE), glass = new ItemStack(Items.SPYGLASS),
            enchantedBook = new ItemStack(Items.ENCHANTED_BOOK), book = new ItemStack(Items.KNOWLEDGE_BOOK);
    private Theme theme;

    private Page page = Page.MENU;
    private final List<Line> lines = new ArrayList<>();
    /** The enchantments that count, as they are written under the switch. */
    private List<String> chosen = List.of("");
    /** What the arrow keys went to on this page ({@link #stops}), or -1. */
    private int selected = -1;
    private double lastX = -1, lastY = -1;
    /** The controls, cut to the width of the window. */
    private final List<TextLine> controls = new ArrayList<>();
    private int controlsW;
    private int x, y, w, h;

    /** A run of text in one colour, and where in its line it starts. */
    private record Run(String text, int color, int at) {}

    private record TextLine(List<Run> runs, int y) {}

    OptionsMenu(BestInPackScreen screen, Font font, Theme theme, Category category) {
        this.screen = screen;
        this.font = font;
        this.theme = theme;
        this.category = category;
        this.list = new EnchantmentList(font, theme, category, screen::enchantmentsChanged);
    }

    /** The style was changed in the settings file. */
    void restyle(Theme theme) {
        this.theme = theme;
        list.restyle(theme);
    }

    Page page() {
        return page;
    }

    // ------------------------------------------------------------------ size and place

    /** Works out what is in the window now, and puts it under the button: its right edge at {@code right}, its top at {@code top}. */
    void place(int right, int top, int screenWidth, int screenHeight) {
        int lowest = screenHeight - MARGIN - 1;
        lines.clear();
        lines.add(Line.HAVE);
        lines.add(Line.DETAILS);
        boolean canChoose = false;
        if (screen.canEnchant()) {
            lines.add(Line.ENCHANTED);
            canChoose = list.read();
            if (screen.enchantedOn() && canChoose) lines.add(Line.CHOSEN);
        }
        lines.add(Line.RULE);
        lines.add(Line.CONTROLS);
        if (page == Page.ENCHANTMENTS && !(screen.enchantedOn() && canChoose)) page = Page.MENU;

        w = MIN_W;
        for (Line l : lines) {
            if (l == Line.RULE || l == Line.CHOSEN) continue;
            w = Math.max(w, TEXT_X + font.width(label(l)) + 12 + (l == Line.CONTROLS ? 4 : SWITCH_W) + EDGE + 2);
        }
        w = Math.min(w, screenWidth - 2 * MARGIN);
        chosen = list.summary(w - TEXT_X - EDGE - 14);
        h = MARGIN;
        switch (page) {
            case MENU -> {
                for (Line l : lines) h += height(l);
            }
            case ENCHANTMENTS -> {
                h = HEAD_H + list.fit(lowest - MARGIN - top - HEAD_H);
                w = Math.max(w, Math.max(list.width(), EDGE + 10 + font.width(title()) + 12 + resetW() + EDGE));
            }
            case CONTROLS -> {
                h = HEAD_H + 1 + wrapControls(Math.min(230, screenWidth - 2 * MARGIN) - 2 * EDGE - 4);
                w = Math.max(w, controlsW + 2 * EDGE + 4);
            }
        }
        w = Math.min(w, screenWidth - 2 * MARGIN);
        h += MARGIN;
        x = Math.max(MARGIN, right - 1 - w);
        y = Math.max(MARGIN, Math.min(top, lowest - h));
        list.at(x, y + HEAD_H, w);
        if (selected >= stops()) selected = -1;
    }

    /** How many things on this page the keys go through: the lines, or the enchantments and behind them "Reset", when it is there. */
    private int stops() {
        return switch (page) {
            case MENU -> lines.size();
            case ENCHANTMENTS -> list.size() + (list.isSet() ? 1 : 0);
            case CONTROLS -> 0;
        };
    }

    private boolean onReset() {
        return page == Page.ENCHANTMENTS && list.isSet() && selected == list.size();
    }

    boolean contains(double mx, double my) {
        return mx >= x - 1 && mx < x + w + 1 && my >= y - 1 && my < y + h + 1;
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private int height(Line line) {
        return line == Line.CHOSEN ? line.height + (chosen.size() - 1) * (font.lineHeight + 1) : line.height;
    }

    private int lineY(int index) {
        int ly = y + MARGIN;
        for (int i = 0; i < index; i++) ly += height(lines.get(i));
        return ly;
    }

    /** The line of the first page under the mouse, or -1. */
    private int lineAt(double mx, double my) {
        if (page != Page.MENU || mx < x || mx >= x + w) return -1;
        for (int i = 0; i < lines.size(); i++) {
            int ly = lineY(i);
            if (my >= ly && my < ly + height(lines.get(i))) return lines.get(i) == Line.RULE ? -1 : i;
        }
        return -1;
    }

    private int resetW() {
        return font.width(Component.translatable("bestinpack.enchantments.reset")) + 8;
    }

    private int resetX() {
        return x + w - EDGE - 2 - resetW();
    }

    private boolean overReset(double mx, double my) {
        return page == Page.ENCHANTMENTS && list.isSet() && inside(mx, my, resetX(), y + 4, resetW(), BUTTON_H);
    }

    /** The head of a page: a click on it goes back. */
    private boolean overHead(double mx, double my) {
        return page != Page.MENU && inside(mx, my, x, y, w, HEAD_H - 3) && !overReset(mx, my);
    }

    private static Component label(Line line) {
        return Component.translatable(switch (line) {
            case HAVE -> "bestinpack.options.have";
            case DETAILS -> "bestinpack.options.details";
            case ENCHANTED -> "bestinpack.options.enchanted";
            default -> "bestinpack.help.title";
        });
    }

    private Component title() {
        return Component.translatable(page == Page.ENCHANTMENTS ? "bestinpack.enchantments.title" : "bestinpack.help.title");
    }

    // ------------------------------------------------------------------ drawing

    /** Draws the window; adds the lines of the tooltip for what the mouse is over. */
    void draw(GuiGraphics context, int mouseX, int mouseY, List<Component> tooltip) {
        if (mouseX != lastX || mouseY != lastY) {   // whoever moves the mouse is done with the keys
            if (lastX >= 0) selected = -1;
            lastX = mouseX;
            lastY = mouseY;
        }
        context.fill(x - 1, y - 1, x + w + 1, y + h + 1, theme.windowBorder());
        context.fill(x, y, x + w, y + h, theme.window());
        if (page != Page.MENU) drawHead(context, mouseX, mouseY, tooltip);
        switch (page) {
            case MENU -> drawMenu(context, mouseX, mouseY, tooltip);
            case ENCHANTMENTS -> list.draw(context, mouseX, mouseY, selected, tooltip);
            case CONTROLS -> {
                for (TextLine l : controls) for (Run r : l.runs()) text(context, r.text(), x + EDGE + 2 + r.at(), y + l.y(), r.color());
            }
        }
    }

    private void drawMenu(GuiGraphics context, int mouseX, int mouseY, List<Component> tooltip) {
        int over = lineAt(mouseX, mouseY);
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            int ly = lineY(i), right = x + w - EDGE - 2;
            if (line == Line.RULE) {
                rule(context, ly + 3);
                continue;
            }
            boolean hot = i == over || i == selected;
            if (hot) context.fill(x + 2, ly, x + w - 2, ly + height(line) - (line == Line.CHOSEN ? 2 : 0), theme.windowHover());
            if (line == Line.CHOSEN) {
                int step = font.lineHeight + 1;
                for (int n = 0; n < chosen.size(); n++) text(context, chosen.get(n), x + TEXT_X, ly + 3 + n * step, theme.enchanted());
                arrow(context, right - 4, ly + 3 + (chosen.size() - 1) * step / 2, true, hot);
                if (i == over) tooltip.add(Component.translatable("bestinpack.button.enchantments.tooltip"));
                continue;
            }
            Gfx.iconAbove(context, switch (line) {
                case HAVE -> bag;
                case DETAILS -> glass;
                case ENCHANTED -> enchantedBook;
                default -> book;
            }, x + EDGE, ly + 3);
            text(context, label(line).getString(), x + TEXT_X, ly + 7, theme.text());
            if (line == Line.CONTROLS) arrow(context, right - 4, ly + 7, true, hot);
            else drawSwitch(context, right - SWITCH_W, ly + 5, isOn(line));
            if (i == over && line == Line.ENCHANTED) tooltip.add(Component.translatable("bestinpack.button.enchanted.tooltip"));
        }
    }

    private void drawHead(GuiGraphics context, int mouseX, int mouseY, List<Component> tooltip) {
        boolean back = overHead(mouseX, mouseY), reset = overReset(mouseX, mouseY);
        if (back) context.fill(x + 2, y + 2, (page == Page.ENCHANTMENTS && list.isSet() ? resetX() - 2 : x + w - 2), y + HEAD_H - 4, theme.windowHover());
        arrow(context, x + EDGE + 2, y + 7, false, back);
        text(context, title().getString(), x + EDGE + 11, y + 7, theme.sorted());
        if (page == Page.ENCHANTMENTS && list.isSet()) {
            EnchantmentList.button(context, font, Component.translatable("bestinpack.enchantments.reset").getString(), resetX(), y + 4, resetW(), reset || onReset());
            if (reset) tooltip.add(Component.translatable("bestinpack.enchantments.reset.tooltip"));
        }
        rule(context, y + HEAD_H - 3);
    }

    private void rule(GuiGraphics context, int ry) {
        context.fill(x + EDGE, ry, x + w - EDGE, ry + 1, theme.separator());
    }

    private void text(GuiGraphics context, String s, int tx, int ty, int color) {
        context.drawString(font, s, tx, ty, color, theme.shadow());
    }

    private void arrow(GuiGraphics context, int ax, int ay, boolean right, boolean hot) {
        Gfx.arrow(context, ax, ay, right, hot ? theme.text() : theme.muted());
    }

    /** A groove with a knob: green with the knob at the right when it is on, grey with the knob at the left when it is off. */
    private static void drawSwitch(GuiGraphics context, int sx, int sy, boolean on) {
        int top = sy + 1, bottom = sy + SWITCH_H - 1;
        context.fill(sx, sy, sx + SWITCH_W, sy + SWITCH_H, 0xFF000000);
        context.fill(sx + 1, top, sx + SWITCH_W - 1, bottom, on ? 0xFF3E9B42 : 0xFF4A4A52);
        context.fill(sx + 1, top, sx + SWITCH_W - 1, top + 1, on ? 0xFF2C7430 : 0xFF34343A);
        int knob = on ? sx + SWITCH_W - 11 : sx + 1;
        context.fill(knob - 1, top, knob + 11, bottom, 0xFF000000);
        context.fill(knob, top, knob + 10, bottom, 0xFFFFFFFF);
        context.fill(knob + 1, top + 1, knob + 10, bottom, 0xFF7A7A7A);
        context.fill(knob + 1, top + 1, knob + 9, bottom - 1, 0xFFC6C6C6);
    }

    // ------------------------------------------------------------------ the controls

    /** Cuts the texts of the controls to the width; returns how high they are. */
    private int wrapControls(int width) {
        controls.clear();
        controlsW = 0;
        int ty = HEAD_H + 2;
        for (String s : screen.controls()) {
            for (List<Run> runs : wrap(s, width)) {
                controls.add(new TextLine(runs, ty));
                Run last = runs.get(runs.size() - 1);
                controlsW = Math.max(controlsW, last.at() + font.width(last.text()));
                ty += font.lineHeight + 1;
            }
            ty += 3;
        }
        return ty - HEAD_H - 3;
    }

    /** Breaks a text with formatting codes into lines; the codes become colours of the style. */
    private List<List<Run>> wrap(String s, int width) {
        List<List<Run>> out = new ArrayList<>();
        List<Run> line = new ArrayList<>();
        int used = 0, color = theme.text(), space = font.width(" ");
        for (String word : s.split(" ")) {
            if (used > 0) {
                if (used + space + font.width(word.replaceAll("§.", "")) > width) {
                    out.add(line);
                    line = new ArrayList<>();
                    used = 0;
                } else {
                    used += space;
                }
            }
            int from = 0;
            for (int i = 0; i <= word.length(); i++) {
                if (i < word.length() && word.charAt(i) != '§') continue;
                String piece = word.substring(from, i);
                if (!piece.isEmpty()) line.add(new Run(piece, color, used));
                used += font.width(piece);
                if (i + 1 < word.length()) color = color(word.charAt(i + 1));
                from = Math.min(word.length(), i + 2);
                i++;
            }
        }
        out.add(line);
        return out;
    }

    private int color(char code) {
        return switch (code) {
            case 'e' -> theme.sorted();
            case 'a' -> theme.have();
            case 'b' -> theme.count();
            case 'd' -> theme.mark();
            default -> theme.text();
        };
    }

    // ------------------------------------------------------------------ input

    private boolean isOn(Line line) {
        return switch (line) {
            case HAVE -> screen.haveOnlyOn();
            case DETAILS -> screen.detailsOn();
            case ENCHANTED -> screen.enchantedOn();
            default -> false;
        };
    }

    private void press(Line line) {
        Gfx.clickSound();
        switch (line) {
            case HAVE -> screen.toggleHave();
            case DETAILS -> screen.toggleDetails();
            case ENCHANTED -> screen.toggleEnchanted();
            case CHOSEN -> page = Page.ENCHANTMENTS;
            case CONTROLS -> page = Page.CONTROLS;
            default -> {}
        }
        if (page != Page.MENU) selected = -1;
        screen.placeMenu();
    }

    /** Goes from a page back to the menu; false when the menu itself is shown. */
    boolean back() {
        if (page == Page.MENU) return false;
        page = Page.MENU;
        selected = -1;
        screen.placeMenu();
        return true;
    }

    void click(double mx, double my, boolean left) {
        if (!left) return;
        selected = -1;
        if (overReset(mx, my)) {
            list.reset();
        } else if (overHead(mx, my)) {
            Gfx.clickSound();
            back();
        } else if (page == Page.MENU) {
            int i = lineAt(mx, my);
            if (i >= 0) press(lines.get(i));
        } else if (page == Page.ENCHANTMENTS) {
            list.click(mx, my);
        }
    }

    boolean drag(double my) {
        return page == Page.ENCHANTMENTS && list.drag(my);
    }

    void release() {
        list.release();
    }

    void scroll(double mx, double my, double amount) {
        if (page == Page.ENCHANTMENTS && contains(mx, my)) list.scroll(amount);
    }

    /** The menu without a mouse: up and down choose a line, Enter or Space press it, left and right change a level or go back and on. */
    boolean key(int key) {
        boolean up = key == InputConstants.KEY_UP, down = key == InputConstants.KEY_DOWN;
        if (key == InputConstants.KEY_TAB) {
            if (Keys.shiftDown()) up = true;
            else down = true;
        }
        boolean enter = key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE;
        boolean left = key == InputConstants.KEY_LEFT, right = key == InputConstants.KEY_RIGHT;
        if (up || down) {
            int count = stops();
            if (count == 0) return true;
            int step = down ? 1 : -1;
            selected = selected < 0 ? (down ? 0 : count - 1) : (selected + step + count) % count;
            if (page == Page.MENU && lines.get(selected) == Line.RULE) selected += step;
            if (page == Page.ENCHANTMENTS && selected < list.size()) list.show(selected);
            return true;
        }
        if (page == Page.MENU) {
            if (selected < 0 || !(enter || right && !isSwitch(lines.get(selected)))) return enter || left || right;
            press(lines.get(selected));
            return true;
        }
        if (onReset()) {
            if (enter) list.reset();
            else if (left) back();
            return true;
        }
        if (page == Page.ENCHANTMENTS && selected >= 0 && (enter || left || right)) {
            if (enter) list.tick(selected);
            else list.step(selected, right ? 1 : -1);
            return true;
        }
        if (left) return back();
        return enter || right;
    }

    private static boolean isSwitch(Line line) {
        return line == Line.HAVE || line == Line.DETAILS || line == Line.ENCHANTED;
    }

    // ------------------------------------------------------------------ hooks for the headless self-test

    /** The middle of a line of the first page ("have", "details", "enchanted", "chosen", "controls") or of the "back" head; null when it is not there. */
    double[] centerForTest(String what) {
        if (what.equals("back")) return page == Page.MENU ? null : new double[]{x + EDGE + 8, y + HEAD_H / 2.0 - 1};
        if (what.equals("reset")) return page == Page.ENCHANTMENTS && list.isSet() ? new double[]{resetX() + resetW() / 2.0, y + 4 + BUTTON_H / 2.0} : null;
        if (page != Page.MENU) return null;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).name().equalsIgnoreCase(what)) return new double[]{x + w / 2.0, lineY(i) + height(lines.get(i)) / 2.0};
        }
        return null;
    }

    EnchantmentList listForTest() {
        return list;
    }

    String chosenForTest() {
        return lines.contains(Line.CHOSEN) ? String.join(" ", chosen) : null;
    }

    int selectedForTest() {
        return selected;
    }

    int[] boundsForTest() {
        return new int[]{x, y, w, h, list.rowsForTest()};
    }

    /** The texts of the controls as they are drawn. */
    List<String> controlsForTest() {
        List<String> out = new ArrayList<>();
        for (TextLine l : controls) {
            StringBuilder s = new StringBuilder();
            int end = 0;
            for (Run r : l.runs()) {
                if (r.at() > end) s.append(' ');
                s.append(r.text());
                end = r.at() + font.width(r.text());
            }
            out.add((x + EDGE + 2 + end > x + w - EDGE ? "TOO WIDE " : "") + s);
        }
        return out;
    }
}
