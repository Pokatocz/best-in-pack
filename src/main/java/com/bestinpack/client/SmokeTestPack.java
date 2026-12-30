package com.bestinpack.client;

import com.bestinpack.BestInPack;
import com.bestinpack.client.gui.BestInPackScreen;
import com.bestinpack.compat.RecipeViewers;
import com.bestinpack.index.Category;
import com.bestinpack.index.Column;
import com.bestinpack.index.ItemIndex;
import com.bestinpack.index.Row;
import com.bestinpack.index.Table;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Best in Pack inside a modpack (only with -Dbestinpack.selftest=true -Dbestinpack.packtest=true, never in a release):
 * makes a flat world, waits for the rankings, goes through every tab, scrolls, opens the screen again, and writes down
 * how long the frames and the ticks took, what leads each ranking and whether anything is wrong with them. Other than
 * {@link SmokeTest} it takes the game as the pack makes it. Ends with "PACK OK" or "PACK FAILED" and closes the game.
 */
final class SmokeTestPack {
    private SmokeTestPack() {}

    private static int phase, ticks, step, worldTicks;
    private static boolean requested;
    private static String label = "";
    private static final List<Double> frames = new ArrayList<>(), pauses = new ArrayList<>();
    private static long lastTick;
    private static final List<String> FAILURES = new ArrayList<>();
    private static final Category[] TABS = {Category.ARMOR, Category.WEAPONS, Category.FUEL, Category.FOOD, Category.ARMOR, Category.WEAPONS, Category.FUEL, Category.FOOD};

    private static void log(String s) {
        BestInPack.LOGGER.info("PACK: {}", s);
    }

    private static void check(boolean ok, String what) {
        log((ok ? "PASS " : "FAIL ") + what);
        if (!ok) FAILURES.add(what);
    }

    private static String ms(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static String times(List<Double> t) {
        if (t.isEmpty()) return "none";
        double[] s = t.stream().mapToDouble(d -> d).sorted().toArray();
        return s.length + ", median " + ms(s[s.length / 2]) + ", 95% " + ms(s[Math.min(s.length - 1, (int) (s.length * 0.95))]) + ", worst " + ms(s[s.length - 1])
                + " ms; over 16 ms: " + t.stream().filter(d -> d > 16).count() + ", over 50: " + t.stream().filter(d -> d > 50).count();
    }

    /** The screen itself, with a clock around each frame. */
    private static final class Timed extends BestInPackScreen {
        Timed() {
            super(null);
        }

        //#if MC >= 26.4
        //$$ @Override
        //$$ public void render(GuiGraphics context) {
        //$$     long start = System.nanoTime();
        //$$     super.render(context);
        //$$     frames.add((System.nanoTime() - start) / 1e6);
        //$$ }
        //#elif MC >= 1.20
        @Override
        public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
            long start = System.nanoTime();
            super.render(context, mouseX, mouseY, delta);
            frames.add((System.nanoTime() - start) / 1e6);
        }
        //#else
        //$$ @Override
        //$$ public void render(com.mojang.blaze3d.vertex.PoseStack pose, int mouseX, int mouseY, float delta) {
        //$$     long start = System.nanoTime();
        //$$     super.render(pose, mouseX, mouseY, delta);
        //$$     frames.add((System.nanoTime() - start) / 1e6);
        //$$ }
        //#endif
    }

    static void tick() {
        Minecraft client = Minecraft.getInstance();
        ticks++;
        long now = System.nanoTime();
        if (lastTick != 0 && client.level != null) pauses.add((now - lastTick) / 1e6);
        lastTick = now;
        try {
            step(client);
        } catch (Throwable t) {
            BestInPack.LOGGER.error("PACK: FAIL exception", t);
            FAILURES.add("exception " + t);
            phase = 11;
            ticks = 0;
        }
    }

    private static boolean loading(Minecraft client) {
        //#if MC >= 26.2
        //$$ return client.gui.overlay() != null;
        //#else
        return client.getOverlay() != null;
        //#endif
    }

    private static void next() {
        phase++;
        ticks = 0;
        step = 0;
    }

    private static void step(Minecraft client) throws java.io.IOException {
        Screen screen = Screens.current();
        switch (phase) {
            case 0 -> {   // a world
                if (loading(client)) {
                    ticks = 0;
                    return;
                }
                if (ticks % 200 == 0) log("waiting, screen " + (screen == null ? "none" : screen.getClass().getName()) + ", level " + (client.level != null));
                if (client.level != null && client.player != null) {
                    if (screen != null && ++worldTicks < 400) return;
                    log("in the world");
                    pauses.clear();
                    next();
                    return;
                }
                if (!requested && ticks > 100 && screen != null && !(screen instanceof TitleScreen) && ticks % 100 == 1) {
                    log("leaving " + screen.getClass().getName());
                    Screens.set(new TitleScreen());
                } else if (!requested && ticks > 100 && screen instanceof TitleScreen) {
                    requested = true;
                    log("creating world");
                    WorldStarter.createFlat(client, "Pack");
                }
                if (ticks > 20 * 900) throw new IllegalStateException("the world never came");
            }
            case 1 -> {   // the rankings
                close(screen);
                if (!ItemIndex.ready() && ticks < 20 * 300) {
                    if (ticks % 200 == 0) log("rankings " + ItemIndex.progress() + " %");
                    return;
                }
                check(ItemIndex.ready(), "rankings after " + ticks + " ticks: " + ItemIndex.lastBuildMillis() + " ms of work in " + ItemIndex.lastSlices + " parts, the longest step "
                        + ms(ItemIndex.lastLongestStep) + " ms");
                log("time from tick to tick: " + times(pauses));
                pauses.clear();
                next();
            }
            case 2 -> {   // the recipe viewer, and the rankings again with what it hides
                close(screen);
                String viewer = RecipeViewers.available();
                boolean waits = viewer != null && !RecipeViewers.hidingReady() && ticks < 20 * 240;
                if (ticks < 100 || waits || ((ItemIndex.progress() >= 0 || !ItemIndex.isBuilt()) && ticks < 20 * 300)) return;
                log("recipe viewer " + viewer + ", hiding ready " + (viewer != null && RecipeViewers.hidingReady()) + " after " + ticks + " ticks; time from tick to tick: " + times(pauses));
                frames.clear();
                label = "first opening";
                long start = System.nanoTime();
                Screens.set(new Timed());
                log("opening the screen took " + ms((System.nanoTime() - start) / 1e6) + " ms");
                next();
            }
            case 3 -> {   // every tab, twice
                if (Boolean.getBoolean("bestinpack.enchanttest")) {
                    if (ticks < 20) return;
                    SmokeTestEnchantments.run(client);
                    Screens.set(null);
                    phase = 11;
                    ticks = 0;
                    return;
                }
                if (ticks < 45) return;
                BestInPackScreen s = (BestInPackScreen) screen;
                log("frames of " + label + ": " + times(frames));
                frames.clear();
                if (step < TABS.length) {
                    label = (step < 4 ? "first " : "second ") + TABS[step];
                    long start = System.nanoTime();
                    s.selectCategoryForTest(TABS[step]);
                    log("the click on " + TABS[step] + " took " + ms((System.nanoTime() - start) / 1e6) + " ms");
                    step++;
                    ticks = 0;
                } else {
                    s.selectCategoryForTest(Category.WEAPONS);
                    next();
                }
            }
            case 4 -> {   // scrolling, three rows a tick
                BestInPackScreen s = (BestInPackScreen) screen;
                int rows = Math.max(1, s.visibleRowCountForTest()), at = ticks <= 150 ? ticks : 300 - ticks;
                if (ticks == 151) {
                    log("frames of scrolling down: " + times(frames));
                    frames.clear();
                }
                s.dragScrollbarForTest(Math.min(1, Math.max(0, at) * 3.0 / rows));
                if (ticks < 300) return;
                log("frames of scrolling back up: " + times(frames));
                Screens.set(null);
                next();
            }
            case 5 -> {   // closed and opened again
                if (ticks % 20 != 0) return;
                if (screen == null) {
                    frames.clear();
                    long start = System.nanoTime();
                    Screens.set(new Timed());
                    log("opening it again took " + ms((System.nanoTime() - start) / 1e6) + " ms");
                } else {
                    log("frames of opening it again: " + times(frames));
                    Screens.set(null);
                    if (++step == 3) next();
                }
            }
            case 6 -> {
                content();
                Screens.set(new BestInPackScreen(null));
                next();
            }
            case 7 -> pictures(client, screen);
            case 8 -> {   // a click on a row opens the recipe viewer
                if (ticks == 1) {
                    BestInPackScreen s = new BestInPackScreen(null);
                    Screens.set(s);
                    s.selectCategoryForTest(Category.WEAPONS);
                }
                if (ticks == 20 && RecipeViewers.available() != null) {
                    boolean opened = ((BestInPackScreen) screen).openRecipesForTest();
                    log("a click on the first weapon: " + (opened ? "opened" : "no recipes") + ", now " + (Screens.current() == null ? "no screen" : Screens.current().getClass().getName()));
                }
                if (ticks == 60) {
                    Screenshots.take(client, "pack_recipe");
                    Screens.set(null);
                    next();
                }
            }
            case 9 -> list(client, screen);
            case 10 -> edits(client);
            default -> {
                if (ticks == 20) log(FAILURES.isEmpty() ? "PACK OK" : "PACK FAILED " + FAILURES);
                if (ticks == 60) client.stop();
            }
        }
    }

    /** Whatever a pack shows on joining – a guide, a choice, a tutorial. */
    private static void close(Screen screen) {
        if (screen == null || screen instanceof BestInPackScreen || ticks % 20 != 0) return;
        log("closing " + screen.getClass().getName());
        Screens.set(null);
    }

    // ------------------------------------------------------------------ what is in the rankings

    private static String numbers(Table t, Row r) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < t.columns.size(); i++) {
            Column c = t.columns.get(i);
            if (c.kind() == Column.Kind.NUMBER && r.hasValue(i)) sb.append(' ').append(c.key()).append('=').append(r.cell(i, c.decimals()));
        }
        return sb.toString();
    }

    private static void content() {
        int least = 20;
        for (Category c : Category.values()) {
            Table plain = ItemIndex.table(c);
            check(plain != null && (plain.rows.size() >= least || c == Category.FUEL && !ItemIndex.hasFuelData()), c + ": " + (plain == null ? "no table" : plain.rows.size() + " rows"));
            if (plain == null) continue;
            for (Table t : new Table[]{plain, ItemIndex.enchantedTable(c)}) {
                if (t == null) continue;
                String name = c + (t == plain ? "" : " with enchantments");
                List<String> views = new ArrayList<>(List.of(""));
                views.addAll(t.facets());
                int wrong = 0;
                for (String v : views) {
                    List<Row> order = t.order(v);
                    log("   " + name + (v.isEmpty() ? "" : " / " + v) + ": " + (order == null ? "not ranked" : order.size() + " rows"));
                    if (order == null) {
                        wrong++;
                        continue;
                    }
                    int place = 0;
                    for (int i = 0; i < order.size(); i++) {
                        Row r = order.get(i);
                        if (i < 3) log("      " + (i + 1) + ". " + r.name + " [" + r.id + "]" + numbers(t, r) + (r.with == null || r.with.isEmpty() ? "" : "  with " + r.with));
                        // rows without the number a view goes by have no place: they come last
                        int p = r.rank(v) <= 0 ? Integer.MAX_VALUE : r.rank(v);
                        if (p < place) wrong++;
                        place = p;
                    }
                }
                check(wrong == 0, name + ": the places go up from row to row (" + wrong + " do not)");
            }
        }
        Table armor = ItemIndex.enchantedTable(Category.ARMOR), weapons = ItemIndex.enchantedTable(Category.WEAPONS);
        check(armor != null && weapons != null, "there are rankings with enchantments");
        if (armor == null || weapons == null) return;
        int better = 0, worse = 0, odd = 0;
        String example = "";
        for (Table t : new Table[]{armor, weapons}) {
            check(t.rows.size() == ItemIndex.table(t.category).rows.size(), t.category + ": as many rows with enchantments as without (" + t.rows.size() + ")");
            for (Row r : t.rows) {
                for (int i = 0; i < r.values.length; i++) {
                    if (t.columns.get(i).kind() != Column.Kind.NUMBER || Double.isNaN(r.before[i])) continue;
                    if (Double.isNaN(r.values[i])) odd++;
                    else if (r.values[i] > r.before[i] + 1e-6) better++;
                    else if (r.values[i] < r.before[i] - 1e-6) {
                        worse++;
                        if (example.isEmpty()) example = ": " + r.id + " " + t.columns.get(i).key() + " " + r.before[i] + " -> " + r.values[i] + " with " + r.with;
                    }
                }
            }
        }
        check(better > 100 && odd == 0, "enchantments raise " + better + " numbers, " + odd + " numbers are gone");
        log(worse + " numbers are lower with enchantments" + example);
        java.util.Map<String, Integer> used = new java.util.TreeMap<>();
        for (Table t : new Table[]{armor, weapons}) for (Row r : t.rows) for (String w : r.with.split(", ")) if (!w.isEmpty()) used.merge(w, 1, Integer::sum);
        log("enchantments in use: " + used);
        tooltips(ItemIndex.table(Category.WEAPONS));
        tooltips(weapons);
        tooltips(armor);
        ItemStack sword = new ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD);
        log("diamond sword: " + ItemIndex.describePiece(sword) + ", places " + ItemIndex.ranksFor(sword));
    }

    private static List<String> tooltip(ItemStack stack) {
        Minecraft client = Minecraft.getInstance();
        List<String> out = new ArrayList<>();
        try {
            //#if MC >= 1.20.5
            var lines = stack.getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(client.level), client.player, net.minecraft.world.item.TooltipFlag.NORMAL);
            //#else
            //$$ var lines = stack.getTooltipLines(client.player, net.minecraft.world.item.TooltipFlag.NORMAL);
            //#endif
            for (int n = 1; n < lines.size(); n++) out.add(lines.get(n).getString().replaceAll("\u00a7.", "").trim());
        } catch (Throwable e) {
            out.add("no tooltip: " + e);
        }
        return out;
    }

    private static String label(Object attribute) {
        //#if MC >= 1.20.5
        Object a = ((net.minecraft.core.Holder<?>) attribute).value();
        //#else
        //$$ Object a = attribute;
        //#endif
        // a pack may put an icon of its own font in front of the name, and move it in the tooltip
        return net.minecraft.client.resources.language.I18n.get(((net.minecraft.world.entity.ai.attributes.Attribute) a).getDescriptionId()).replaceAll("\\u00a7.|[^ -~]", "").trim();
    }

    /**
     * The damage and speed of every weapon next to what the game's own tooltip says about the same stack ("7 Attack
     * Damage"). Mods may write other tooltips, so what differs is only counted and shown. Up to 1.20.6 the tooltip of an
     * enchanted piece counts Sharpness in, from 1.21 on it does not.
     */
    private static void tooltips(Table t) {
        Minecraft client = Minecraft.getInstance();
        boolean plain = t.rows.get(0).plain == null;
        String name = t.category + (plain ? "" : " with enchantments");
        var damage = client.player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        List<Row> order = t.order("");
        for (int i = 0; i < Math.min(8, order.size()); i++) {
            StringBuilder sb = new StringBuilder();
            for (String line : tooltip(order.get(i).stack)) if (line.length() < 60 && line.chars().anyMatch(Character::isDigit)) sb.append(" | ").append(line);
            log("      " + (i + 1) + ". " + order.get(i).name + numbers(t, order.get(i)) + "  tooltip" + sb);
        }
        if (t.category != Category.WEAPONS) return;
        String[] labels = {label(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE), label(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED)};
        for (int k = 0; k < 2; k++) {
            int col = t.indexOf(k == 0 ? "damage" : "speed"), same = 0, other = 0, none = 0;
            java.util.regex.Pattern line = java.util.regex.Pattern.compile("(?:^|[^0-9.,+])([0-9]+(?:[.,][0-9]+)?) " + java.util.regex.Pattern.quote(labels[k]) + "$");
            StringBuilder sb = new StringBuilder();
            for (Row r : t.rows) {
                if (!r.hasValue(col)) continue;
                double said = Double.NaN;
                for (String s : tooltip(r.stack)) {
                    java.util.regex.Matcher m = line.matcher(s);
                    if (m.find()) { said = Double.parseDouble(m.group(1).replace(',', '.')); break; }
                }
                if (Double.isNaN(said)) none++;
                else if (Math.abs(said - r.value(col)) < 0.06) same++;
                else if (other++ < 6) sb.append(" | ").append(r.id).append(": here ").append(r.cell(col, 2)).append(", tooltip ").append(said);
            }
            log("   " + name + ", " + labels[k] + ": " + same + " as in the game's tooltip, " + other + " other, " + none + " without such a line; the player's own damage " + damage.getBaseValue() + sb);
        }
    }

    // ------------------------------------------------------------------ the list of enchantments

    private static final Category[] GEAR = {Category.WEAPONS, Category.ARMOR};
    private static int gear, version, changedAt;
    private static volatile String serverSays;

    /** The list of enchantments in both tabs: what is in it, how long new numbers take, and the numbers of the game itself. */
    private static void list(Minecraft client, Screen screen) {
        if (gear == GEAR.length) {
            Screens.set(null);
            gear = 0;
            next();
            return;
        }
        Category c = GEAR[gear];
        if (ticks == 1) {
            com.bestinpack.config.Config.get().enchantments.clear();
            ItemIndex.ensureBuilt(client.level, client.player);
            Timed s = new Timed();
            Screens.set(s);
            s.selectCategoryForTest(c);
            check(s.layoutForTest().isEmpty() && s.columnsFitForTest(), c + ": everything is in line, and the columns fit: names " + s.columnWidthForTest("name") + " wide, mods " + s.columnWidthForTest("mod") + " " + s.layoutForTest());
            check(s.openEnchantmentsForTest(), c + ": the list of enchantments opens");
            log("   the menu says: " + s.chosenForTest());
            for (ItemIndex.EnchantmentEntry e : s.enchantmentsForTest()) {
                log("      " + (e.level() > 0 ? "[x] " : "[ ] ") + e.name() + " " + e.levelText(e.top()) + " (" + e.top() + ") [" + e.id() + "] " + e.modName() + (e.always() ? "" : ", sometimes") + (e.about().isEmpty() ? "" : " \"" + e.about() + "\""));
            }
            int[] b = s.menuBoundsForTest();
            log("   " + s.enchantmentsForTest().size() + " enchantments, " + b[4] + " lines on screen, " + b[2] + " by " + b[3]);
            check(b[0] >= 0 && b[1] >= 0 && b[0] + b[2] <= s.width && b[1] + b[3] <= s.height, "the list is inside the window");
            int more = s.enchantmentsForTest().size() - b[4];
            if (more > 0) {
                // a small window: the wheel and the bar move the list, and a click hits the line that is there then
                double x = b[0] + 20, y = b[1] + 40;
                s.wheelForTest(x, y, -1);
                boolean one = s.enchantmentsScrollForTest() == 1;
                s.wheelForTest(x, y, -100);
                boolean end = s.enchantmentsScrollForTest() == more;
                ItemIndex.EnchantmentEntry last = s.enchantmentsForTest().get(s.enchantmentsForTest().size() - 1);
                s.clickEnchantmentForTest(last.id(), "box");
                boolean hit = false;
                for (ItemIndex.EnchantmentEntry e : s.enchantmentsForTest()) if (e.id().equals(last.id())) hit = e.level() > 0 != last.level() > 0;
                s.clickEnchantmentForTest(last.id(), "box");
                end &= s.enchantmentsScrollForTest() == more;
                double[] bar = s.enchantmentsBarForTest();
                s.clickForTest(bar[0], bar[1], com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
                boolean top = s.enchantmentsScrollForTest() == 0;
                check(one && end && hit && top && s.enchantmentsOpenForTest(), "a longer list scrolls: one line " + one + ", to the end " + end + ", the last line can be ticked " + hit + ", the bar " + top);
            }
            serverSays = null;
            askServer(client, c);
            return;
        }
        BestInPackScreen s = (BestInPackScreen) screen;
        if (ticks == 40) {
            Screenshots.take(client, "pack_list_" + c.name().toLowerCase(Locale.ROOT));
            check(serverSays != null && !serverSays.startsWith("error"), c + " and the game's own numbers: " + serverSays);
            frames.clear();
            pauses.clear();
            version = ItemIndex.version();
            changedAt = 0;
            int some = 0;
            for (ItemIndex.EnchantmentEntry e : List.copyOf(s.enchantmentsForTest())) {
                if (e.always()) continue;
                s.clickEnchantmentForTest(e.id(), "box");
                some++;
            }
            log(c + ": " + some + " that only work sometimes");
            check(c != Category.ARMOR || some == 0, c + ": armor has only those that always work");
            if (some == 0) changedAt = ticks;   // nothing to wait for
        }
        if (ticks > 40 && changedAt == 0 && ItemIndex.version() != version) {
            changedAt = ticks;
            log(c + ": every enchantment ticked, the new numbers came after " + (ticks - 40) + " ticks; frames meanwhile: " + times(frames) + "; from tick to tick: " + times(pauses));
        }
        if (changedAt == 0 && ticks > 40 + 20 * 60) {
            check(false, c + ": the new numbers never came");
            changedAt = ticks;
        }
        if (changedAt != 0 && ticks == changedAt + 20) {
            Screenshots.take(client, "pack_list_" + c.name().toLowerCase(Locale.ROOT) + "_all");
            java.util.Map<String, Integer> used = new java.util.TreeMap<>(), only = new java.util.TreeMap<>();
            for (Row r : ItemIndex.enchantedTable(c).rows) {
                for (String w : r.with.split(", ")) if (!w.isEmpty()) used.merge(w, 1, Integer::sum);
                if (!r.only.isEmpty()) only.merge(r.only, 1, Integer::sum);
            }
            log("   in use: " + used + "; the numbers are for: " + only);
            s.clickMenuForTest("back");   // and how the menu names that many
            log("   the menu says: " + s.chosenForTest());
        }
        if (changedAt != 0 && ticks == changedAt + 30) {
            Screenshots.take(client, "pack_menu_" + c.name().toLowerCase(Locale.ROOT));
            s.clickMenuForTest("chosen");
            check(s.enchantmentsOpenForTest(), c + ": from the menu back to the list");
            // one level less of the first one: how fast is a single click
            ItemIndex.EnchantmentEntry e = s.enchantmentsForTest().get(0);
            version = ItemIndex.version();
            frames.clear();
            s.clickEnchantmentForTest(e.id(), "minus");
        }
        if (changedAt != 0 && ticks > changedAt + 30 && (ItemIndex.version() != version || ticks > changedAt + 600)) {
            log(c + ": one level less, the new numbers came after " + (ticks - changedAt - 30) + " ticks; frames meanwhile: " + times(frames));
            s.clickMenuForTest("reset");
            Screens.set(null);
            check(com.bestinpack.config.Config.get().enchantments.isEmpty(), c + ": Reset leaves nothing set");
            gear++;
            ticks = 0;
        }
    }

    /** What the game itself makes of a hit with the enchanted weapons, of the protection of the enchanted armor. */
    private static void askServer(Minecraft client, Category c) {
        //#if MC >= 1.21
        var server = client.getSingleplayerServer();
        Table t = ItemIndex.enchantedTable(c);
        int col = t.indexOf(c == Category.WEAPONS ? "damage" : "blocks");
        List<Row> rows = new ArrayList<>(t.order("").subList(0, Math.min(150, t.order("").size())));
        server.execute(() -> {
            try {
                var player = server.getPlayerList().getPlayers().get(0);
                net.minecraft.server.level.ServerLevel level = server.overworld();
                int same = 0, other = 0;
                StringBuilder sb = new StringBuilder();
                for (Row r : rows) {
                    if (!r.hasValue(col)) continue;
                    double game;
                    if (c == Category.WEAPONS) {
                        game = net.minecraft.world.item.enchantment.EnchantmentHelper.modifyDamage(level, r.stack, player, player.damageSources().playerAttack(player), (float) r.before[col]);
                    } else {
                        var slot = net.minecraft.world.entity.EquipmentSlot.valueOf(r.text(t.indexOf("slot")).equals("Head") ? "HEAD" : r.text(t.indexOf("slot")).equals("Chest") ? "CHEST" : r.text(t.indexOf("slot")).equals("Legs") ? "LEGS" : "FEET");
                        ItemStack worn = player.getItemBySlot(slot);
                        player.setItemSlot(slot, r.stack.copy());
                        float points = net.minecraft.world.item.enchantment.EnchantmentHelper.getDamageProtection(level, player, player.damageSources().mobAttack(player));
                        player.setItemSlot(slot, worn);
                        float left = net.minecraft.world.damagesource.CombatRules.getDamageAfterAbsorb(player, 10f, player.damageSources().generic(), (float) r.value(t.indexOf("armor")), (float) r.value(t.indexOf("toughness")));
                        game = (1 - net.minecraft.world.damagesource.CombatRules.getDamageAfterMagicAbsorb(left, points) / 10) * 100;
                    }
                    if (Math.abs(game - r.value(col)) <= 1e-3 * Math.max(1, Math.abs(game))) same++;
                    else if (other++ < 8) sb.append(" | ").append(r.id).append(": here ").append(r.value(col)).append(", the game ").append(game).append(" (").append(r.with).append(')');
                }
                serverSays = same + " the same, " + other + " other" + sb;
            } catch (Throwable e) {
                BestInPack.LOGGER.error("PACK: asking the server", e);
                serverSays = "error " + e;
            }
        });
        //#else
        //$$ serverSays = "(the numbers are asked from the game itself in this version)";
        //#endif
    }

    // ------------------------------------------------------------------ the settings files are edited

    private static String configFile, overridesFile, edited, hiddenMod;
    private static long editedAt;
    private static int rowsBefore;

    private static List<String> everything() {
        List<String> out = new ArrayList<>();
        for (Category c : Category.values()) for (Table t : new Table[]{ItemIndex.table(c), ItemIndex.enchantedTable(c)}) {
            if (t == null) continue;
            for (Row r : t.rows) out.add(c + " " + r.id + " " + r.name + " " + java.util.Arrays.toString(r.values) + " " + new java.util.TreeMap<>(r.ranks) + " " + r.with);
        }
        java.util.Collections.sort(out);
        return out;
    }

    private static void edited(String what) {
        log(what + " after " + ticks + " ticks, " + (System.nanoTime() - editedAt) / 1_000_000L + " ms after saving; " + ItemIndex.lastBuildMillis() + " ms of work in " + ItemIndex.lastSlices
                + " parts" + (ItemIndex.lastTakenOver ? "" : ", every item read") + "; from tick to tick: " + times(pauses));
        pauses.clear();
    }

    private static void save(java.nio.file.Path file, String text) throws java.io.IOException {
        java.nio.file.Files.writeString(file, text);
        editedAt = System.nanoTime();
        version = ItemIndex.version();
        pauses.clear();
        step++;
        ticks = 0;
    }

    /** How long it takes until a saved file counts in a pack of this size, with the screen open, and that nothing gets lost. */
    private static void edits(Minecraft client) throws java.io.IOException {
        java.nio.file.Path config = com.bestinpack.config.Config.path(), overrides = com.bestinpack.config.Overrides.path();
        Table weapons = ItemIndex.table(Category.WEAPONS);
        boolean done = ItemIndex.version() != version && ItemIndex.progress() < 0;
        if (step > 0 && !done && ticks < 20 * 240) return;
        switch (step) {
            case 0 -> {
                if (ticks < 20) return;
                configFile = java.nio.file.Files.readString(config);
                overridesFile = java.nio.file.Files.readString(overrides);
                BestInPackScreen s = new BestInPackScreen(null);
                Screens.set(s);
                s.selectCategoryForTest(Category.WEAPONS);
                ItemIndex.ensureBuilt(client.level, client.player);   // what the list of enchantments left to do
                Row last = weapons.order("").get(weapons.order("").size() / 2);
                edited = last.id;
                save(overrides, "{ \"values\": { \"" + edited + "\": { \"damage\": 123456789 } } }");
            }
            case 1 -> {
                edited("overrides.json: a weapon set to 123456789 damage");
                check(weapons.rows.stream().anyMatch(r -> r.id.equals(edited) && r.value(weapons.indexOf("damage")) == 123456789), "the new number is in the ranking");
                // the mod with the most weapons, but not the game itself
                java.util.Map<String, Integer> mods = new java.util.HashMap<>();
                for (Row r : weapons.rows) mods.merge(r.modId, 1, Integer::sum);
                mods.remove("minecraft");
                hiddenMod = mods.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).get().getKey();
                rowsBefore = weapons.rows.size();
                com.google.gson.JsonObject json = com.google.gson.JsonParser.parseString(configFile).getAsJsonObject();
                com.google.gson.JsonArray list = new com.google.gson.JsonArray();
                list.add(hiddenMod);
                json.add("hiddenMods", list);
                save(config, json.toString());
            }
            case 2 -> {
                edited("hiddenMods: " + hiddenMod + ", " + rowsBefore + " -> " + weapons.rows.size() + " weapons,");
                check(weapons.rows.stream().noneMatch(r -> r.modId.equals(hiddenMod)), "the hidden mod is gone");
                save(config, configFile);
            }
            case 3 -> {
                edited(hiddenMod + " shown again, " + weapons.rows.size() + " weapons,");
                List<String> quick = everything();
                ItemIndex.rebuild(client.level, client.player);
                List<String> fresh = everything();
                int differ = Math.abs(quick.size() - fresh.size());
                String example = "";
                for (int i = 0; i < Math.min(quick.size(), fresh.size()); i++) if (!quick.get(i).equals(fresh.get(i))) {
                    if (example.isEmpty()) example = ": " + quick.get(i) + " <> " + fresh.get(i);
                    differ++;
                }
                check(differ == 0 && weapons.rows.size() == rowsBefore, "the rankings are what reading every item gives (" + quick.size() + " rows, " + differ + " differ" + example + "); that took " + ItemIndex.lastBuildMillis() + " ms");
                save(overrides, overridesFile);
            }
            default -> {
                edited("overrides.json as it was");
                Screens.set(null);
                next();
            }
        }
    }

    // ------------------------------------------------------------------ pictures

    /** What is photographed: the tab and what is switched on in it. */
    private static final String[] PICTURES = {"food", "armor", "weapons", "fuel", "armor_details", "weapons_have", "armor_enchanted", "weapons_enchanted", "weapons_enchanted_menu"};
    private static int picture, since;

    /** Noon, clear sky and empty hands, and a few weapons in the bag for "Only items I have". */
    private static void backdrop(Minecraft client) {
        var server = client.getSingleplayerServer();
        List<String> commands = new ArrayList<>(List.of("time set 6000", "weather clear", "gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "gamerule announceAdvancements false", "clear @a"));
        List<Row> order = ItemIndex.table(Category.WEAPONS).order("");
        int slot = 0;
        for (int at : new int[]{8, 21, 60, 150, 400, 900}) {
            if (at < order.size()) commands.add("item replace entity @a inventory." + slot++ + " with " + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(order.get(at).item));
        }
        server.execute(() -> {
            for (String c : commands) SmokeTest.serverCommand(server, c);
        });
        SmokeTest.xraw("mousemove", "2", "2");
    }

    private static void pictures(Minecraft client, Screen screen) {
        if (picture == PICTURES.length) {
            Screens.set(null);
            picture = 0;
            next();
            return;
        }
        BestInPackScreen s = (BestInPackScreen) screen;
        String name = PICTURES[picture];
        Category c = Category.valueOf(name.split("_")[0].toUpperCase(Locale.ROOT));
        if (since++ == 0) {
            if (picture == 0) backdrop(client);
            s.selectCategoryForTest(c);
            if (name.contains("details") != s.detailsForTest()) check(s.clickOptionForTest("details"), "the switch for all columns works");
            if (name.contains("have") != s.haveForTest()) check(s.clickOptionForTest("have"), "the switch for the items in the bag works");
            if (name.contains("enchanted") != s.enchantedForTest()) check(s.clickOptionForTest("enchanted"), "the switch for enchantments works");
            if (name.endsWith("_menu")) s.clickForTest(s.widgetCenterForTest("options")[0], s.widgetCenterForTest("options")[1], com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
            return;
        }
        // on a slow machine the icons take their time
        if (since < 50 || s.iconsWaitingForTest() > 0 && since < 2400) return;
        check(s.iconsWaitingForTest() == 0, name + ": every icon is drawn after " + since + " ticks, sorted by " + s.sortedByForTest() + ", " + s.visibleRowCountForTest() + " lines, first " + s.firstNamesForTest(3));
        check(s.layoutForTest().isEmpty(), name + ": everything is in line, names " + s.columnWidthForTest("name") + " wide " + s.layoutForTest());
        Screenshots.take(client, "pack_" + picture + "_" + name);
        picture++;
        since = 0;
    }
}
