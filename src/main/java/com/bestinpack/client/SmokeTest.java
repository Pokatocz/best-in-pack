package com.bestinpack.client;

import com.bestinpack.BestInPack;
import com.bestinpack.client.gui.BestInPackScreen;
import com.bestinpack.compat.RecipeViewers;
import com.bestinpack.config.Config;
import com.bestinpack.index.Category;
import com.bestinpack.index.ItemIndex;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * In-game smoke test for every game version and loader (only with -Dbestinpack.selftest=true): creates a world,
 * checks the join messages, walks through every tab, search, sort, details, the open key over an inventory slot,
 * the tooltip rank line, the recipe viewer, and takes screenshots. Ends with "SMOKE OK" and closes the game.
 */
public final class SmokeTest {
    private SmokeTest() {}

    private static int phase, ticks, waited;
    private static boolean worldRequested;
    private static final List<String> FAILURES = new ArrayList<>();

    /** The loader passes a function that registers a per-tick callback. */
    public static void install(Consumer<Runnable> onTick) {
        if (Boolean.getBoolean("bestinpack.packtest")) {   // in a modpack
            onTick.accept(SmokeTestPack::tick);
            return;
        }
        try {
            Files.deleteIfExists(JoinMessages.welcomedFile());
        } catch (Exception ignored) {}
        onTick.accept(SmokeTest::tick);
        log("installed (" + com.bestinpack.platform.Platform.get().loader() + ")");
    }

    private static void log(String s) {
        BestInPack.LOGGER.info("SMOKE: {}", s);
    }

    private static void check(boolean ok, String what) {
        log((ok ? "PASS " : "FAIL ") + what);
        if (!ok) FAILURES.add(what);
    }

    private static void tick() {
        Minecraft client = Minecraft.getInstance();
        ticks++;
        checkHover();
        try {
            switch (phase) {
                case 0 -> waitForWorld(client);
                case 1 -> joined(client);
                case 2 -> tabs(client);
                case 3 -> inventory(client);
                case 4 -> {
                    if (!piecesDone) pieces(client);
                    else if (!overridesDone) overrides(client);
                    else if (!edgesDone) edges(client);
                    else if (!smoothDone) smooth(client);
                    else if (!enchantedDone) enchanted(client);
                    else if (!menuDone) menu(client);
                    else if (!choiceDone) choice(client);
                    else if (!editsDone) edits(client);
                    else finish(client);
                }
                case 5 -> survival(client);
                case 6 -> emiSearch(client);
                case 7 -> emiPanel(client);
                case 8 -> creativeSearch(client);
                case 9 -> recipeBookSearch(client);
                case 10 -> reiPanel(client);
                default -> {}
            }
        } catch (Throwable t) {
            BestInPack.LOGGER.error("SMOKE: FAIL exception", t);
            FAILURES.add("exception " + t);
            phase = 4;
            ticks = 0;
        }
    }

    private static void waitForWorld(Minecraft client) {
        Screen screen = Screens.current();
        if (ticks % 100 == 0) log("waiting, screen=" + (screen == null ? "none" : screen.getClass().getSimpleName()) + " level=" + (client.level != null));
        // NeoForge and Forge show a warning screen first when some mod loaded with warnings (REI's @OnlyIn on NeoForge
        // 26.3): go on to the title screen like a player pressing "Proceed to main menu".
        if (!worldRequested && client.level == null && screen != null && ticks > 100
                && screen.getClass().getSimpleName().equals("LoadingErrorScreen")) {
            log("leaving the loader's warning screen " + screen.getClass().getName());
            Screens.set(new TitleScreen());
            return;
        }
        if (!worldRequested && client.level == null && screen instanceof TitleScreen && ticks > 40) {
            worldRequested = true;
            log("creating world");
            WorldStarter.createOrLoad(client, "Test");
            return;
        }
        if (client.level != null && client.player != null && screen == null) {
            phase = 1;
            ticks = 0;
        } else if (ticks > 20 * 400) {
            FAILURES.add("world never loaded");
            phase = 4;
            ticks = 0;
        }
    }

    private static void joined(Minecraft client) {
        // The welcome message and the key note come 40 ticks after joining.
        if (ticks == 80) {
            boolean recorded = false;
            try {
                recorded = Files.readAllLines(JoinMessages.welcomedFile()).contains(Discovery.worldKey());
            } catch (Exception ignored) {}
            check(recorded, "welcome message shown and recorded for " + Discovery.worldKey());
            Component w = JoinMessages.welcomeText();
            log("welcome text = " + (w == null ? "null" : w.getString()));
            check(w != null && JoinMessages.hoverTextOf(w) != null && JoinMessages.hoverTextOf(w).contains("welcomeMessage"),
                    "welcome hover tells how to turn it off");
            check(!JoinMessages.welcome(client, Discovery.worldKey()), "no second welcome in the same world");
            Config cfg = Config.get();
            cfg.welcomeMessage = false;
            check(!JoinMessages.welcome(client, "world_smoke_off"), "welcomeMessage=false shows nothing");
            cfg.welcomeMessage = true;
            // openKey: the config's default key (for modpacks) – short names are understood, nonsense is refused.
            check("key.keyboard.n".equals(Config.normalizeKey("N")), "openKey accepts \"N\"");
            check("key.keyboard.left.alt".equals(Config.normalizeKey("left alt")), "openKey accepts \"left alt\"");
            check(Config.normalizeKey("nonsense key") == null, "openKey refuses unknown key names");
            check("key.keyboard.unknown".equals(Config.normalizeKey("none")), "openKey \"none\" means no key");
            String wanted = Config.get().openKey;
            check(BestInPackClient.openKey.getDefaultKey().getName().equals(wanted),
                    "default open key follows openKey in the config (" + wanted + ")");
            List<String> conflicts = JoinMessages.conflictsOf(BestInPackClient.openKey, client.options.keyMappings).stream().map(Component::getString).toList();
            log("real key conflicts = " + conflicts);
            check(conflicts.stream().noneMatch(c -> c.contains("Hitboxes")), "F3 debug keys are not reported as key conflicts");
            check(BestInPackClient.openKey != null && !BestInPackClient.openKey.isUnbound(), "open key registered: "
                    + (BestInPackClient.openKey == null ? "none" : BestInPackClient.openKey.getTranslatedKeyMessage().getString()));
            shot(client, "smoke_chat");
        }
        // F3 + B toggles hitboxes and must not open Best in Pack; B alone must. Real key presses, waited for.
        if (ticks == 84) {
            hitboxesBefore = hitboxesShown(client);
            xdotool("keydown", "F3", "key", "b", "keyup", "F3");
            keyStage = 1;
            return;
        }
        if (keyStage == 1) {
            boolean toggled = hitboxesShown(client) != hitboxesBefore;
            if (!toggled && ticks < 180) return;
            check(toggled, "F3 + B toggles hitboxes (after " + (ticks - 84) + " ticks)");
            check(!(Screens.current() instanceof BestInPackScreen), "F3 + B does not open Best in Pack");
            if (Screens.current() != null) Screens.set(null);
            String bound = BestInPackClient.openKey.saveString();
            String keysym = bound.matches("key\\.keyboard\\.[a-z0-9]") ? bound.substring("key.keyboard.".length()) : "b";
            log("open key is " + bound + ", pressing '" + keysym + "'");
            xdotool("keydown", "F3", "key", "b", "keyup", "F3", "key", keysym); // hitboxes off again, then the open key alone
            keyStage = 2;
            keyStageTick = ticks;
            return;
        }
        if (keyStage == 2) {
            boolean open = Screens.current() instanceof BestInPackScreen;
            if (!open && ticks < keyStageTick + 100) return;
            check(open, "the open key in the world opens Best in Pack (after " + (ticks - keyStageTick) + " ticks)");
            log("the screen opened " + (ItemIndex.ready() ? "with the rankings there" : "while the rankings were being made (" + ItemIndex.progress() + " %)"));
            keyStage = 3;
            keyStageTick = ticks;
            return;
        }
        if (keyStage == 3) {
            // The rankings are made while the game goes on; the screen shows them as soon as they are there.
            boolean there = ItemIndex.isBuilt() && Screens.current() instanceof BestInPackScreen s && s.listForTest();
            if (!there && ticks < keyStageTick + 1200) return;
            check(ItemIndex.isBuilt(), "index built after join (" + (ticks - keyStageTick) + " ticks after the screen opened, in " + ItemIndex.lastSlices
                    + " parts, " + ItemIndex.lastBuildMillis() + " ms together, the longest step " + Math.round(ItemIndex.lastLongestStep) + " ms)");
            check(there, "the screen that was open meanwhile shows the rankings");
            Screens.set(null);
            keyStage = 4;
            //#if MC >= 1.19.3
            check(com.bestinpack.index.CreativeItems.canRestore(), "the contents of the creative tabs can be put back after reading them");
            //#endif
            // Only items from the creative inventory are ranked; the config switch turns the filter off and on again.
            int skipped = ItemIndex.lastNotInCreative();
            skippedAtJoin = skipped;
            log("items not in the creative inventory skipped = " + skipped);
            check(skipped >= 0, "creative-inventory filter active");
            Config cfgc = Config.get();
            cfgc.onlyCreativeItems = false;
            ItemIndex.ensureBuilt(client.level, client.player);
            check(ItemIndex.lastNotInCreative() == -1, "onlyCreativeItems=false ranks every item");
            cfgc.onlyCreativeItems = true;
            ItemIndex.ensureBuilt(client.level, client.player);
            check(ItemIndex.lastNotInCreative() == skipped, "onlyCreativeItems=true filters again");
            check(!ItemIndex.ranksFor(Items.DIAMOND_SWORD).isEmpty() && !ItemIndex.ranksFor(Items.COOKED_BEEF).isEmpty(),
                    "creative items still ranked (diamond sword, steak)");
            Screens.set(new BestInPackScreen(null));
            phase = 2;
            ticks = 0;
        }
    }

    private static int cat;

    private static void tabs(Minecraft client) {
        if (ticks % 30 != 0) return;
        Category[] cats = Category.values();
        if (cat == cats.length + 2) {
            Screen now = Screens.current();
            log("screen after row click = " + (now == null ? "none" : now.getClass().getName()));
            if ("EMI".equals(RecipeViewers.available())) {
                check(now != null && now.getClass().getName().startsWith("dev.emi.emi.screen."), "the row click opened EMI's recipe screen");
                check(RecipeViewers.isRecipeKey(InputConstants.KEY_R, 0) && RecipeViewers.isUsesKey(InputConstants.KEY_U, 0)
                        && !RecipeViewers.isRecipeKey(InputConstants.KEY_U, 0), "EMI's recipe and uses keys (R, U) are recognised");
            }
            if ("REI".equals(RecipeViewers.available())) {
                check(now != null && now.getClass().getName().startsWith("me.shedaniel.rei."), "the row click opened REI's recipe screen");
                check(RecipeViewers.isRecipeKey(InputConstants.KEY_R, 0) && RecipeViewers.isUsesKey(InputConstants.KEY_U, 0)
                        && !RecipeViewers.isRecipeKey(InputConstants.KEY_U, 0), "REI's recipe and uses keys (R, U) are recognised");
            }
            shot(client, "smoke_viewer");
            Screens.set(null);
            phase = 6;
            ticks = 0;
            return;
        }
        if (lateStart == 1) {   // the inventory has been open for 30 ticks: back to the rankings, then click the row again
            log("after the first inventory screen: " + RecipeViewers.available() + " started = " + RecipeViewers.hidingReady());
            Screens.set(new BestInPackScreen(null));
            lateStart = 2;
            return;
        }
        if (!(Screens.current() instanceof BestInPackScreen screen)) {
            FAILURES.add("Best in Pack screen not open");
            phase = 4;
            ticks = 0;
            return;
        }
        if (cat < cats.length) {
            screen.selectCategoryForTest(cats[cat]);
            screen.resetSortForTest();
            int rows = screen.visibleRowCountForTest();
            log(cats[cat].id + ": " + rows + " rows, top " + screen.firstNamesForTest(5));
            check(rows > 0, cats[cat].id + " tab has rows");
            if (cats[cat] == Category.FUEL) {
                check(ItemIndex.fmtCompact(107_374_182.4, 1).equals("107.4M") && ItemIndex.fmtGrouped(107_374_182.4, 1).equals("107 374 182.4"),
                        "compact fuel numbers");
            }
            cat++;
            return;
        }
        if (cat == cats.length) {
            shot(client, "smoke_fuel");
            screen.selectCategoryForTest(Category.WEAPONS);
            screen.setSearchForTest("@minecraft sword");
            List<String> swords = screen.firstNamesForTest(10);
            log("search '@minecraft sword' = " + swords);
            check(!swords.isEmpty() && swords.stream().allMatch(s -> s.contains("Sword")), "@mod search");
            screen.setSearchForTest("sword -diamond");
            check(screen.firstNamesForTest(20).stream().noneMatch(s -> s.contains("Diamond")), "-word search");
            screen.setSearchForTest("");
            int before = screen.shownColumnCountForTest();
            boolean clicked = screen.clickOptionForTest("details");
            log("All columns: on=" + screen.detailsForTest() + " columns " + before + " -> " + screen.shownColumnCountForTest() + " focused=" + screen.getFocused());
            check(clicked && screen.detailsForTest() && screen.shownColumnCountForTest() > before && screen.getFocused() == null, "\"All columns\" in the menu shows all columns");
            check(screen.clickOptionForTest("details") && screen.shownColumnCountForTest() == before, "and only the usual ones after a second click");
            screen.selectCategoryForTest(Category.ARMOR);
            screen.resetSortForTest();
            screen.toggleSortForTest("armor");
            List<String> asc = screen.firstNamesForTest(3);
            screen.toggleSortForTest("armor");
            log("armor sorted ascending " + asc + ", descending " + screen.firstNamesForTest(3));
            check(!asc.equals(screen.firstNamesForTest(3)), "column sort toggles");
            cat++;
            return;
        }
        if (cat == cats.length + 1) {
            shot(client, "smoke_armor");
            String viewer = RecipeViewers.available();
            log("recipe viewer = " + viewer);
            if (viewer != null) {
                screen.selectCategoryForTest(Category.WEAPONS);
                screen.resetSortForTest();
                boolean opened = screen.openRecipesForTest();
                if (!opened && !RecipeViewers.hidingReady() && lateStart == 0) {
                    // The viewer has not started although the world was joined long ago. JEI for Forge 1.20.2 does
                    // that: it misses the tags of the new configuration phase and only starts when the first
                    // inventory screen opens (its log says so). Until then a row click can only say "still loading".
                    // Open the inventory once, the way a player would, and click the row again.
                    log(viewer + " has not started yet - opening the inventory once, which is when it starts late");
                    Screens.set(new InventoryScreen(client.player));
                    lateStart = 1;
                    return;
                }
                check(opened, "row click opens " + viewer + (lateStart == 2 ? " (after its late start with the first inventory screen)" : ""));
            }
            cat++;
        }
    }

    /** 0: the viewer started normally; 1: it had not, the inventory is open to start it; 2: back in the rankings. */
    private static int lateStart;

    private static void inventory(Minecraft client) {
        if (ticks == 1) {
            client.player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_CHESTPLATE));
            Screens.set(new InventoryScreen(client.player));
        }
        if (ticks == 20) {
            Screen inv = Screens.current();
            check(inv instanceof InventoryScreen || inv instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen, "inventory open");
            check(!(inv instanceof InventoryScreen) || BestInPackClient.buttonOf(inv) != null, "BiP button on the inventory");
            // Issue #3: reading the creative tabs for the rankings must not leave the game's own creative search empty.
            if (inv instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen) {
                int hits = creativeSearchHits(client, "diamond");
                check(hits > 0, "the game's creative search finds items when the creative inventory first opens (diamond: " + hits + ")");
            }
            // Hover a slot holding the chestplate and press the open key: the screen must jump to the chestplate's row.
            // (The test world is creative, so this is usually the creative inventory – find the slot instead of guessing.)
            int[] at = inv instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> acs
                    ? slotCenter(acs, Items.DIAMOND_CHESTPLATE) : null;
            log("chestplate slot at " + (at == null ? "none" : at[0] + "," + at[1]));
            if (at != null) hover(client, at[0], at[1]);
        }
        if (ticks == 30) fixHover(client);
        // Software rendering on the test display is slow: wait (up to 3 s) until the game itself reports the chestplate
        // slot as hovered before pressing the key, so the test checks the mod and not the frame rate.
        if (ticks >= 40 && keyTick < 0) {
            net.minecraft.world.inventory.Slot hs = Screens.current() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> acs
                    ? com.bestinpack.platform.Platform.get().hoveredSlot(acs) : null;
            boolean ready = hs != null && hs.getItem().getItem() == Items.DIAMOND_CHESTPLATE;
            if (ready && !shiftLook(client, "smoke_shift")) {
                // the tooltip with Shift held is being photographed
            } else if (ready || ticks >= 100) {
                releaseShift();
                log("hovered slot after " + ticks + " ticks: " + (hs == null ? "none" : "index " + hs.index + " item " + hs.getItem().getItem()));
                shot(client, "smoke_inventory");
                keyTick = ticks;
            }
        }
        if (ticks == keyTick) {
            Screen inv = Screens.current();
            double scale = client.getWindow().getGuiScale();
            Object slot = inv instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> acs
                    ? com.bestinpack.platform.Platform.get().hoveredSlot(acs) : "n/a";
            log("before key: screen=" + (inv == null ? "none" : inv.getClass().getSimpleName()) + " mouse="
                    + (Keys.mouseX() / scale) + "," + (Keys.mouseY() / scale) + " gui=" + client.getWindow().getGuiScaledWidth()
                    + "x" + client.getWindow().getGuiScaledHeight() + " scale=" + scale + " hoveredSlot=" + slot);
            int key = BestInPackClient.openKey == null ? InputConstants.KEY_B : Keys.code(BestInPackClient.openKey.saveString());
            boolean used = inv != null && BestInPackClient.onScreenKey(inv, key, 0);
            Screen now = Screens.current();
            log("open key in inventory used=" + used + " -> " + (now == null ? "none" : now.getClass().getSimpleName()));
            check(now instanceof BestInPackScreen, "open key works in the inventory");
            if (now instanceof BestInPackScreen sc) {
                List<String> rows = sc.firstNamesForTest(40);
                log("rows after jump = " + rows.subList(0, Math.min(3, rows.size())));
                check(rows.stream().anyMatch(r -> r.startsWith("Diamond Chestplate")), "jumped to the hovered item (Diamond Chestplate)");
            }
        }
        if (keyTick > 0 && ticks == keyTick + 20) {
            keyTick = -1;
            shot(client, "smoke_jump");
            Config cfg = Config.get();
            Config.TooltipRank old = cfg.tooltipRank;
            cfg.tooltipRank = Config.TooltipRank.ALWAYS;
            List<Component> lines = new ArrayList<>();
            BestInPackClient.onTooltip(new ItemStack(Items.DIAMOND_SWORD), lines);
            log("tooltip lines = " + lines.stream().map(Component::getString).toList());
            check(!lines.isEmpty() && lines.get(0).getString().startsWith("Best in Pack: #"), "tooltip rank line");
            cfg.tooltipRank = Config.TooltipRank.OFF;
            List<Component> none = new ArrayList<>();
            BestInPackClient.onTooltip(new ItemStack(Items.DIAMOND_SWORD), none);
            check(none.isEmpty(), "tooltipRank OFF hides the line");
            cfg.tooltipRank = old;
            Screens.set(null);
            phase = 5;
            ticks = 0;
        }
    }

    private static int emiAsked = -1;

    /** EMI keeps its search box outside the screen's widgets: typing B there must not open Best in Pack. */
    private static void emiSearch(Minecraft client) {
        if (!com.bestinpack.platform.Platform.get().isModLoaded("emi")) {
            phase = 3;
            ticks = 0;
            return;
        }
        if (ticks == 1) Screens.set(new InventoryScreen(client.player));
        if (ticks == 10) {
            try {
                Object search = Class.forName("dev.emi.emi.screen.EmiScreenManager").getField("search").get(null);
                ((net.minecraft.client.gui.components.EditBox) search).setFocused(true);
                xdotool("key", "b");
                emiAsked = ticks;
            } catch (Throwable t) {
                log("EMI search test could not start: " + t);
            }
        }
        if (ticks > 10) {
            String text = "?";
            try {
                //#if MC < 1.20
                //$$ text = emiSearchText();
                //#else
                text = String.valueOf(Class.forName("dev.emi.emi.api.EmiApi").getMethod("getSearchText").invoke(null));
                //#endif
            } catch (Throwable t) {
                log("EMI search test could not read EMI: " + t);
            }
            Screen now = Screens.current();
            // Slow software rendering can take a while to deliver the key: wait for it to land somewhere (max 5 s).
            boolean landed = !text.isEmpty() || now instanceof BestInPackScreen;
            if (landed || ticks >= 110) {
                log("EMI search after typing B = '" + text + "' after " + (ticks - emiAsked) + " ticks, screen = "
                        + (now == null ? "none" : now.getClass().getSimpleName()));
                check(!(now instanceof BestInPackScreen), "typing B in EMI's search does not open Best in Pack");
                check(text.toLowerCase(java.util.Locale.ROOT).contains("b"), "the B reached EMI's search box");
                try {
                    //#if MC < 1.20
                    //$$ emiSetSearchText("");
                    //#else
                    Class.forName("dev.emi.emi.api.EmiApi").getMethod("setSearchText", String.class).invoke(null, "");
                    //#endif
                    Object search = Class.forName("dev.emi.emi.screen.EmiScreenManager").getField("search").get(null);
                    ((net.minecraft.client.gui.components.EditBox) search).setFocused(false);
                } catch (Throwable ignored) {}
                Screens.set(null);
                phase = 3;
                ticks = 0;
            }
        }
    }

    /** The survival inventory: the BiP button is there and must not cover buttons other mods put on the screen. */
    private static void survival(Minecraft client) {
        var server = client.getSingleplayerServer();
        if (ticks == 1 && server != null) {
            server.execute(() -> server.getPlayerList().getPlayers().forEach(p -> p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL)));
        }
        if (ticks == 20) Screens.set(new InventoryScreen(client.player));
        if (ticks == 40) {
            Screen inv = Screens.current();
            check(inv instanceof InventoryScreen, "survival inventory open");
            net.minecraft.client.gui.components.AbstractWidget bip = inv == null ? null : BestInPackClient.buttonOf(inv);
            check(bip != null, "BiP button on the survival inventory");
            if (inv != null && bip != null) {
                List<String> others = new ArrayList<>();
                List<String> overlapping = new ArrayList<>();
                for (net.minecraft.client.gui.components.events.GuiEventListener l : inv.children()) {
                    if (!(l instanceof net.minecraft.client.gui.components.AbstractWidget w) || w == bip || !w.visible) continue;
                    String d = w.getClass().getSimpleName() + "@" + w.getX() + "," + w.getY() + " " + w.getWidth() + "x" + w.getHeight();
                    others.add(d);
                    boolean hit = w.getX() < bip.getX() + bip.getWidth() && bip.getX() < w.getX() + w.getWidth()
                            && w.getY() < bip.getY() + bip.getHeight() && bip.getY() < w.getY() + w.getHeight();
                    if (hit) overlapping.add(d);
                }
                log("BiP button at " + bip.getX() + "," + bip.getY() + " " + bip.getWidth() + "x" + bip.getHeight() + "; other widgets " + others);
                check(overlapping.isEmpty(), "BiP button covers no other button " + overlapping);
            }
            shot(client, "smoke_survival");
        }
        //#if MC < 1.20
        //$$ // For the eye: the tooltip of the BiP button (before 1.19.3 it is drawn by the mod's own button class).
        //$$ if (ticks == 42 && Screens.current() instanceof InventoryScreen && BestInPackClient.buttonOf(Screens.current()) != null) {
        //$$     net.minecraft.client.gui.components.AbstractWidget bip = BestInPackClient.buttonOf(Screens.current());
        //$$     hover(client, bip.getX() + bip.getWidth() / 2.0, bip.getY() + bip.getHeight() / 2.0);
        //$$ }
        //$$ if (ticks == 52) fixHover(client);
        //$$ if (ticks == 130) shot(client, "smoke_invbutton");
        //$$ int end = 135;
        //#else
        int end = 50;
        //#endif
        // The settings of the button are edited while the inventory is open. It follows with the next frame, and a busy
        // machine draws one only every few ticks.
        try {
            var bip = Screens.current() == null ? null : BestInPackClient.buttonOf(Screens.current());
            if (ticks == end) {
                buttonFile = Files.readString(Config.path());
                edit(Config.path(), json -> {
                    json.addProperty("inventoryButtonX", 40);
                    json.addProperty("inventoryButtonY", 9);
                });
                buttonStep = 1;
                buttonAt = ticks;
            } else if (buttonStep == 1) {
                int x = bip == null ? 0 : (Screens.current().width - 176) / 2 + 148 + 40, y = bip == null ? 0 : (Screens.current().height - 166) / 2 - 22 + 9;
                boolean there = bip != null && bip.getX() == x && bip.getY() == y;
                if (!there && ticks < buttonAt + 80) return;
                check(there, "the button moves as soon as the file is saved (" + x + ", " + y + "; after " + (ticks - buttonAt) + " ticks)");
                shot(client, "smoke_survival_moved");
                edit(Config.path(), json -> json.addProperty("inventoryButton", false));
                buttonStep = 2;
                buttonAt = ticks;
            } else if (buttonStep == 2) {
                boolean hidden = false;
                net.minecraft.client.gui.components.AbstractWidget w = bip;
                if (w != null) hidden = !w.visible;
                if (!hidden && ticks < buttonAt + 80) return;
                check(hidden, "and it is hidden as soon as the file says so (after " + (ticks - buttonAt) + " ticks)");
                buttonStep = 0;
                Files.writeString(Config.path(), buttonFile);
                Config.reload();
                Screens.set(null);
                phase = 9;   // still in survival: the recipe book's search box
                ticks = 0;
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String buttonFile;
    private static int buttonStep, buttonAt;

    private static int bookStage, bookTick;
    private static java.lang.reflect.Field bookSearchField;

    private static net.minecraft.client.gui.components.EditBox recipeBookSearchBox(Object book) {
        try {
            if (bookSearchField == null) {
                for (java.lang.reflect.Field f : net.minecraft.client.gui.screens.recipebook.RecipeBookComponent.class.getDeclaredFields()) {
                    if (f.getType() == net.minecraft.client.gui.components.EditBox.class) {
                        f.setAccessible(true);
                        bookSearchField = f;
                        break;
                    }
                }
            }
            return bookSearchField == null ? null : (net.minecraft.client.gui.components.EditBox) bookSearchField.get(book);
        } catch (Throwable t) {
            log("recipe book search box not readable: " + t);
            return null;
        }
    }

    private static void afterRecipeBook(Minecraft client) {
        Screens.set(null);
        ticks = 0;
        if (com.bestinpack.platform.Platform.get().isModLoaded("emi")) {
            phase = 7;   // stay in survival: its inventory leaves room for EMI's item panel
            return;
        }
        if ("REI".equals(RecipeViewers.available())) {
            phase = 10;  // the same for REI's
            return;
        }
        var server = client.getSingleplayerServer();
        if (server != null) {
            server.execute(() -> server.getPlayerList().getPlayers().forEach(p -> p.setGameMode(net.minecraft.world.level.GameType.CREATIVE)));
        }
        phase = 8;
    }

    /**
     * The recipe book of the survival inventory: its search box takes the keys without being the screen's focused text
     * field, so typing the open key's letter there must stay typing. Real clicks and a real key press.
     */
    @SuppressWarnings("rawtypes")
    private static void recipeBookSearch(Minecraft client) {
        Screen inv = Screens.current();
        if (bookStage == 0) {
            if (ticks < 5) return;
            Screens.set(new InventoryScreen(client.player));
            bookStage = 1;
            bookTick = ticks;
            return;
        }
        if (inv instanceof BestInPackScreen) {
            check(false, "typing in the recipe book's search box does not open Best in Pack");
            shot(client, "smoke_recipe_book");
            afterRecipeBook(client);
            return;
        }
        net.minecraft.client.gui.screens.recipebook.RecipeBookComponent book = null;
        net.minecraft.client.gui.components.AbstractWidget w = null;   // the recipe book button
        if (inv instanceof InventoryScreen) {
            for (net.minecraft.client.gui.components.events.GuiEventListener l : inv.children()) {
                if (l instanceof net.minecraft.client.gui.screens.recipebook.RecipeBookComponent) book = (net.minecraft.client.gui.screens.recipebook.RecipeBookComponent) l;
                if (w == null && l instanceof net.minecraft.client.gui.components.ImageButton img && img.getWidth() == 20 && img.getHeight() == 18) w = img;
            }
        }
        if (book == null || w == null) {
            log("recipe book test skipped: " + (inv == null ? "no screen" : inv.getClass().getSimpleName()) + ", book " + (book != null) + ", button " + (w != null));
            afterRecipeBook(client);
            return;
        }
        int at = ticks - bookTick;
        if (bookStage == 1) {   // open the book with its button
            if (book.isVisible()) {
                bookStage = 2;
                bookTick = ticks;
                return;
            }
            if (at == 10) hover(client, w.getX() + 10, w.getY() + 9);
            if (at == 18) fixHover(client);
            if (at == 26) xraw("click", "1");
            if (at > 150) {
                // EMI turns the button into its own "craftables" switch, so there is no book to test there.
                boolean emi = com.bestinpack.platform.Platform.get().isModLoaded("emi");
                log("the recipe book did not open" + (emi ? " (EMI uses its button)" : ""));
                if (!emi) check(false, "the recipe book opens with its button");
                afterRecipeBook(client);
            }
            return;
        }
        net.minecraft.client.gui.components.EditBox box = recipeBookSearchBox(book);
        if (box == null) {
            check(false, "the recipe book has a search box");
            afterRecipeBook(client);
            return;
        }
        if (bookStage == 2) {   // click into the search box
            if (box.isFocused() && at > 5) {
                log("recipe book search box focused after " + at + " ticks, counts as typing = " + com.bestinpack.compat.HoveredItem.typing(inv));
                xraw("key", "b");
                bookStage = 3;
                bookTick = ticks;
                return;
            }
            if (at == 10) hover(client, box.getX() + box.getWidth() / 2.0, box.getY() + box.getHeight() / 2.0);
            if (at == 18) fixHover(client);
            if (at == 26) xraw("click", "1");
            if (at > 150) {
                log("the search box is at " + box.getX() + "," + box.getY() + " " + box.getWidth() + "x" + box.getHeight() + ", the mouse at " + Keys.mouseX() / client.getWindow().getGuiScale() + "," + Keys.mouseY() / client.getWindow().getGuiScale()
                        + ", focused " + inv.getFocused() + ", what is on this screen " + inv.children().size());
                shot(client, "smoke_recipe_book");
                // REI 18 (1.21.4) keeps that click for itself, with every version of Best in Pack: nothing to test there then
                if (com.bestinpack.platform.Platform.get().isModLoaded("roughlyenoughitems")) log("a click does not get into the recipe book's search box with REI");
                else check(false, "a click focuses the recipe book's search box");
                afterRecipeBook(client);
            }
            return;
        }
        if (bookStage == 3) {
            String typed = box.getValue();
            if (!typed.contains("b") && at < 150) return;
            log("recipe book search box = '" + typed + "' after " + at + " ticks");
            check(true, "typing in the recipe book's search box does not open Best in Pack");
            check(typed.contains("b"), "the B reached the recipe book's search box");
            bookStage = 4;
            bookTick = ticks;
            return;
        }
        if (bookStage == 4 && at == 20) {   // a second later: the picture is the last frame drawn
            shot(client, "smoke_recipe_book");
            box.setValue("");
            book.toggleVisibility();   // closed again for the next tests
            afterRecipeBook(client);
        }
    }

    // ------------------------------------------------------------------ EMI (by name: this class is also compiled
    // into builds for game versions EMI does not exist for)

    private static Object emiStackOf(ItemStack stack) throws ReflectiveOperationException {
        return Class.forName("dev.emi.emi.api.stack.EmiStack").getMethod("of", ItemStack.class).invoke(null, stack);
    }

    /** The item EMI's panels show at this GUI position, or null. */
    private static net.minecraft.world.item.Item emiItemAt(int x, int y) throws ReflectiveOperationException {
        Object hit = Class.forName("dev.emi.emi.api.EmiApi").getMethod("getHoveredStack", int.class, int.class, boolean.class).invoke(null, x, y, false);
        Object ingredient = Class.forName("dev.emi.emi.api.stack.EmiStackInteraction").getMethod("getStack").invoke(hit);
        List<?> stacks = (List<?>) Class.forName("dev.emi.emi.api.stack.EmiIngredient").getMethod("getEmiStacks").invoke(ingredient);
        for (Object st : stacks) {
            ItemStack item = (ItemStack) Class.forName("dev.emi.emi.api.stack.EmiStack").getMethod("getItemStack").invoke(st);
            if (item != null && !item.isEmpty()) return item.getItem();
        }
        return null;
    }

    /** Centre (GUI pixels) of the cell in EMI's panels that shows the item, or null. */
    private static int[] findInEmi(Minecraft client, net.minecraft.world.item.Item item) throws ReflectiveOperationException {
        int w = client.getWindow().getGuiScaledWidth(), h = client.getWindow().getGuiScaledHeight();
        for (int y = 2; y < h; y += 5) {
            for (int x = 2; x < w; x += 5) {
                if (emiItemAt(x, y) != item) continue;
                int x0 = x, x1 = x, y0 = y, y1 = y;
                while (x0 > 0 && emiItemAt(x0 - 1, y) == item) x0--;
                while (x1 < w - 1 && emiItemAt(x1 + 1, y) == item) x1++;
                while (y0 > 0 && emiItemAt(x, y0 - 1) == item) y0--;
                while (y1 < h - 1 && emiItemAt(x, y1 + 1) == item) y1++;
                return new int[]{(x0 + x1) / 2, (y0 + y1) / 2};
            }
        }
        return null;
    }

    private static void emiSetHidden(ItemStack stack, boolean hidden) throws ReflectiveOperationException {
        Class.forName("dev.emi.emi.runtime.EmiHidden")
                .getMethod("setVisibility", Class.forName("dev.emi.emi.api.stack.EmiIngredient"), boolean.class, boolean.class)
                .invoke(null, emiStackOf(stack), hidden, false);
    }

    //#if MC < 1.20
    //$$ // EMI 0.4 – 0.7 (Fabric 1.18.2, 1.19, 1.19.1): no search text in the API before 0.5, no hiding before 1.0.
    //$$ private static net.minecraft.client.gui.components.EditBox emiSearchBox() throws ReflectiveOperationException {
    //$$     return (net.minecraft.client.gui.components.EditBox) Class.forName("dev.emi.emi.screen.EmiScreenManager").getField("search").get(null);
    //$$ }
    //$$
    //$$ private static String emiSearchText() throws ReflectiveOperationException {
    //$$     try {
    //$$         return String.valueOf(Class.forName("dev.emi.emi.api.EmiApi").getMethod("getSearchText").invoke(null));
    //$$     } catch (NoSuchMethodException e) {
    //$$         return emiSearchBox().getValue();
    //$$     }
    //$$ }
    //$$
    //$$ private static void emiSetSearchText(String text) throws ReflectiveOperationException {
    //$$     try {
    //$$         Class.forName("dev.emi.emi.api.EmiApi").getMethod("setSearchText", String.class).invoke(null, text);
    //$$     } catch (NoSuchMethodException e) {
    //$$         emiSearchBox().setValue(text);
    //$$     }
    //$$ }
    //$$
    //$$ private static boolean emiCanHide() {
    //$$     try {
    //$$         Class.forName("dev.emi.emi.runtime.EmiHidden");
    //$$         return true;
    //$$     } catch (Throwable t) {
    //$$         return false;
    //$$     }
    //$$ }
    //$$
    //#endif
    private static int[] emiAt;
    private static int emiFound = -1, emiPressed = -1;

    /**
     * EMI's item panel next to the survival inventory: the open key over a stack there jumps to that item's row,
     * and what the player hides in EMI disappears from the rankings (and comes back).
     */
    private static void emiPanel(Minecraft client) {
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        try {
            if (ticks == 1) {
                Screens.set(new InventoryScreen(client.player));
                //#if MC < 1.20
                //$$ emiSetSearchText("diamond sword");
                //#else
                Class.forName("dev.emi.emi.api.EmiApi").getMethod("setSearchText", String.class).invoke(null, "diamond sword");
                //#endif
            }
            // EMI searches on its own thread and lays its panel out while drawing: look for the sword for up to 15 s.
            if (ticks >= 20 && emiAt == null && ticks % 10 == 0) {
                emiAt = findInEmi(client, Items.DIAMOND_SWORD);
                if (emiAt != null) {
                    log("EMI shows the Diamond Sword at " + emiAt[0] + "," + emiAt[1] + " after " + ticks + " ticks");
                    hover(client, emiAt[0], emiAt[1]);
                    emiFound = ticks;
                } else if (ticks >= 300) {
                    check(false, "Diamond Sword found in EMI's item panel");
                    emiFound = emiPressed = -2;
                }
            }
            if (emiFound > 0 && ticks == emiFound + 10) fixHover(client);
            if (emiFound > 0 && emiPressed < 0 && ticks >= emiFound + 20) {
                // slow software rendering: wait (up to 5 s) until EMI itself reports the sword under the real pointer
                Screen inv = Screens.current();
                ItemStack hovered = inv == null ? ItemStack.EMPTY : com.bestinpack.compat.HoveredItem.get(inv);
                boolean ready = hovered.getItem() == Items.DIAMOND_SWORD;
                if (ready && !shiftLook(client, "smoke_emi_shift")) {
                    // the tooltip with Shift held is being photographed
                } else if (ready || ticks >= emiFound + 120) {
                    releaseShift();
                    log("hovered in EMI after " + (ticks - emiFound) + " ticks: " + hovered.getItem());
                    check(ready, "EMI reports the stack under the mouse (Diamond Sword)");
                    shot(client, "smoke_emi_panel");
                    int key = BestInPackClient.openKey == null ? InputConstants.KEY_B : Keys.code(BestInPackClient.openKey.saveString());
                    boolean used = inv != null && BestInPackClient.onScreenKey(inv, key, 0);
                    Screen now = Screens.current();
                    log("open key over EMI's panel used=" + used + " -> " + (now == null ? "none" : now.getClass().getSimpleName()));
                    check(now instanceof BestInPackScreen, "open key works over EMI's item panel");
                    if (now instanceof BestInPackScreen sc) {
                        List<String> rows = sc.firstNamesForTest(60);
                        check(rows.stream().anyMatch(r -> r.startsWith("Diamond Sword")), "jumped to the item hovered in EMI (Diamond Sword)");
                    }
                    emiPressed = ticks;
                }
            }
            if (emiPressed > 0 && ticks == emiPressed + 20) {
                shot(client, "smoke_emi_jump");
                check(RecipeViewers.hidingReady() && !RecipeViewers.isHidden(sword), "EMI lists the Diamond Sword (not hidden)");
                check(!ItemIndex.ranksFor(Items.DIAMOND_SWORD).isEmpty(), "Diamond Sword is ranked with EMI installed");
                //#if MC < 1.20
                //$$ if (!emiCanHide()) {
                //$$     log("note: this EMI cannot hide stacks yet (EMI before 1.0) - the hiding checks are skipped");
                //$$     emiPressed = -2;
                //$$ } else
                //#endif
                emiSetHidden(sword, true);
            }
            if (emiPressed > 0 && ticks == emiPressed + 40) {
                ItemIndex.ensureBuilt(client.level, client.player);
                check(RecipeViewers.isHidden(sword), "a stack hidden in EMI counts as hidden");
                check(ItemIndex.ranksFor(Items.DIAMOND_SWORD).isEmpty() && ItemIndex.ranksFor(sword).isEmpty() && rowOf(sword) == null,
                        "a stack hidden in EMI leaves the rankings, also as the piece in the player's hand");
                emiSetHidden(sword, false);
            }
            if (emiPressed > 0 && ticks == emiPressed + 60) {
                ItemIndex.ensureBuilt(client.level, client.player);
                check(!RecipeViewers.isHidden(sword) && !ItemIndex.ranksFor(Items.DIAMOND_SWORD).isEmpty() && !ItemIndex.ranksFor(sword).isEmpty(),
                        "shown again in EMI, it is ranked again");
            }
        } catch (Throwable t) {
            log("EMI panel test failed: " + t);
            check(false, "EMI panel test ran (" + t + ")");
            emiFound = emiPressed = -2;
        }
        if (emiPressed == -2 || (emiPressed > 0 && ticks >= emiPressed + 70)) {
            try {
                //#if MC < 1.20
                //$$ emiSetSearchText("");
                //#else
                Class.forName("dev.emi.emi.api.EmiApi").getMethod("setSearchText", String.class).invoke(null, "");
                //#endif
            } catch (Throwable ignored) {}
            Screens.set(null);
            var server = client.getSingleplayerServer();
            if (server != null) {
                server.execute(() -> server.getPlayerList().getPlayers().forEach(p -> p.setGameMode(net.minecraft.world.level.GameType.CREATIVE)));
            }
            phase = 8;
            ticks = 0;
        }
    }

    // ------------------------------------------------------------------ REI (by name for the same reason)

    private static Object rei(String type, String method, Object on) throws ReflectiveOperationException {
        return Class.forName("me.shedaniel.rei.api." + type).getMethod(method).invoke(on);
    }

    private static Object reiRuntime() throws ReflectiveOperationException {
        return rei("client.REIRuntime", "getInstance", null);
    }

    /** REI's search box. */
    private static Object reiSearch() throws ReflectiveOperationException {
        return rei("client.REIRuntime", "getSearchTextField", reiRuntime());
    }

    private static String reiSearchText() throws ReflectiveOperationException {
        return String.valueOf(rei("client.gui.widgets.TextField", "getText", reiSearch()));
    }

    private static void reiSetSearch(String text, boolean focused) throws ReflectiveOperationException {
        Class<?> field = Class.forName("me.shedaniel.rei.api.client.gui.widgets.TextField");
        field.getMethod("setText", String.class).invoke(reiSearch(), text);
        field.getMethod("setFocused", boolean.class).invoke(reiSearch(), focused);
    }

    /** Centre (GUI pixels) of the cell in REI's list that shows the item, or null. */
    private static int[] findInRei(net.minecraft.world.item.Item item) throws ReflectiveOperationException {
        Object overlay = ((java.util.Optional<?>) rei("client.REIRuntime", "getOverlay", reiRuntime())).orElse(null);
        Object list = overlay == null ? null : rei("client.overlay.ScreenOverlay", "getEntryList", overlay);
        if (!(list instanceof net.minecraft.client.gui.components.events.ContainerEventHandler cells)) return null;
        Class<?> slot = Class.forName("me.shedaniel.rei.api.client.gui.widgets.Slot");
        for (Object cell : cells.children()) {
            if (!slot.isInstance(cell)) continue;
            Object value = rei("common.entry.EntryStack", "getValue", rei("client.gui.widgets.Slot", "getCurrentEntry", cell));
            if (!(value instanceof ItemStack s) || s.getItem() != item) continue;
            Object box = rei("client.gui.widgets.WidgetWithBounds", "getBounds", cell);
            return new int[]{((Number) box.getClass().getMethod("getCenterX").invoke(box)).intValue(),
                    ((Number) box.getClass().getMethod("getCenterY").invoke(box)).intValue()};
        }
        return null;
    }

    /** Takes the item out of REI's list, or puts it back, like a modpack's script. */
    private static void reiSetHidden(ItemStack stack, boolean hidden) throws ReflectiveOperationException {
        Class<?> type = Class.forName("me.shedaniel.rei.api.client.registry.entry.EntryRegistry");
        Object registry = type.getMethod("getInstance").invoke(null);
        Object entry = Class.forName("me.shedaniel.rei.api.common.util.EntryStacks").getMethod("of", ItemStack.class).invoke(null, stack);
        type.getMethod(hidden ? "removeEntry" : "addEntry", Class.forName("me.shedaniel.rei.api.common.entry.EntryStack")).invoke(registry, entry);
        type.getMethod("refilter").invoke(registry);
    }

    private static int[] reiAt;
    private static int reiFound = -1, reiPressed = -1, reiAsked = -1;

    /**
     * REI's item list next to the survival inventory: the open key over an item there jumps to its row, what leaves
     * REI's list leaves the rankings (and comes back), and a B typed into REI's search stays a letter.
     */
    private static void reiPanel(Minecraft client) {
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        boolean done = false;
        try {
            if (ticks == 1) Screens.set(new InventoryScreen(client.player));
            if (ticks == 10) reiSetSearch("diamond sword", false);
            // REI searches on its own threads: look for the sword for up to 15 s.
            if (ticks >= 20 && reiAt == null && ticks % 10 == 0) {
                reiAt = findInRei(Items.DIAMOND_SWORD);
                if (reiAt != null) {
                    log("REI shows the Diamond Sword at " + reiAt[0] + "," + reiAt[1] + " after " + ticks + " ticks");
                    hover(client, reiAt[0], reiAt[1]);
                    reiFound = ticks;
                } else if (ticks >= 300) {
                    check(false, "Diamond Sword found in REI's item list");
                    done = true;
                }
            }
            if (reiFound > 0 && ticks == reiFound + 10) fixHover(client);
            if (reiFound > 0 && reiPressed < 0 && ticks >= reiFound + 20) {
                // slow software rendering: wait (up to 5 s) until REI itself reports the sword under the real pointer
                Screen inv = Screens.current();
                ItemStack hovered = inv == null ? ItemStack.EMPTY : com.bestinpack.compat.HoveredItem.get(inv);
                boolean ready = hovered.getItem() == Items.DIAMOND_SWORD;
                if (ready && !shiftLook(client, "smoke_rei_shift")) {
                    // the tooltip with Shift held is being photographed
                } else if (ready || ticks >= reiFound + 120) {
                    releaseShift();
                    log("hovered in REI after " + (ticks - reiFound) + " ticks: " + hovered.getItem());
                    check(ready, "REI reports the item under the mouse (Diamond Sword)");
                    shot(client, "smoke_rei_panel");
                    int key = BestInPackClient.openKey == null ? InputConstants.KEY_B : Keys.code(BestInPackClient.openKey.saveString());
                    boolean used = inv != null && BestInPackClient.onScreenKey(inv, key, 0);
                    Screen now = Screens.current();
                    log("open key over REI's list used=" + used + " -> " + (now == null ? "none" : now.getClass().getSimpleName()));
                    check(now instanceof BestInPackScreen, "open key works over REI's item list");
                    if (now instanceof BestInPackScreen sc) {
                        List<String> rows = sc.firstNamesForTest(60);
                        check(rows.stream().anyMatch(r -> r.startsWith("Diamond Sword")), "jumped to the item hovered in REI (Diamond Sword)");
                    }
                    reiPressed = ticks;
                }
            }
            if (reiPressed > 0 && ticks == reiPressed + 20) {
                shot(client, "smoke_rei_jump");
                check(RecipeViewers.hidingReady() && !RecipeViewers.isHidden(sword), "REI lists the Diamond Sword (not hidden)");
                check(!ItemIndex.ranksFor(Items.DIAMOND_SWORD).isEmpty(), "Diamond Sword is ranked with REI installed");
                reiSetHidden(sword, true);
            }
            if (reiPressed > 0 && ticks == reiPressed + 50) {
                ItemIndex.ensureBuilt(client.level, client.player);
                check(RecipeViewers.isHidden(sword), "an item that is not in REI's list counts as hidden");
                check(ItemIndex.ranksFor(Items.DIAMOND_SWORD).isEmpty() && ItemIndex.ranksFor(sword).isEmpty() && rowOf(sword) == null,
                        "an item hidden in REI leaves the rankings, also as the piece in the player's hand");
                reiSetHidden(sword, false);
            }
            if (reiPressed > 0 && ticks == reiPressed + 80) {
                ItemIndex.ensureBuilt(client.level, client.player);
                check(!RecipeViewers.isHidden(sword) && !ItemIndex.ranksFor(Items.DIAMOND_SWORD).isEmpty() && !ItemIndex.ranksFor(sword).isEmpty(),
                        "shown again in REI, it is ranked again");
                boolean uses = RecipeViewers.show(sword, true);
                Screen shown = Screens.current();
                check(uses && shown != null && shown.getClass().getName().startsWith("me.shedaniel.rei."), "REI shows what the Diamond Sword is used for");
                shot(client, "smoke_rei_uses");
                Screens.set(new InventoryScreen(client.player));
            }
            if (reiPressed > 0 && ticks == reiPressed + 100) {
                reiSetSearch("", true);
                xdotool("key", "b");
                reiAsked = ticks;
            }
            if (reiAsked > 0 && ticks > reiAsked) {
                // The key takes a while with slow software rendering: wait for it to land somewhere (max 5 s).
                String text = reiSearchText();
                Screen now = Screens.current();
                if (!text.isEmpty() || now instanceof BestInPackScreen || ticks >= reiAsked + 100) {
                    log("REI search after typing B = '" + text + "' after " + (ticks - reiAsked) + " ticks, screen = "
                            + (now == null ? "none" : now.getClass().getSimpleName()));
                    check(!(now instanceof BestInPackScreen), "typing B in REI's search does not open Best in Pack");
                    check(text.toLowerCase(java.util.Locale.ROOT).contains("b"), "the B reached REI's search box");
                    done = true;
                }
            }
        } catch (Throwable t) {
            log("REI panel test failed: " + t);
            check(false, "REI panel test ran (" + t + ")");
            done = true;
        }
        if (done) {
            releaseShift();
            try {
                reiSetSearch("", false);
            } catch (Throwable ignored) {}
            Screens.set(null);
            var server = client.getSingleplayerServer();
            if (server != null) {
                server.execute(() -> server.getPlayerList().getPlayers().forEach(p -> p.setGameMode(net.minecraft.world.level.GameType.CREATIVE)));
            }
            phase = 8;
            ticks = 0;
        }
    }

    private static int shiftAt = -1;
    private static boolean shiftShot;
    private static final java.util.Set<String> SHIFT_LOOKED = new java.util.HashSet<>();

    /**
     * For the eye, not a check: holds Shift for a moment over whatever the mouse is on and takes a screenshot, so the
     * rank line of the real, drawn tooltip can be looked at. Call every tick; true once the screenshot is taken and
     * Shift is up again.
     */
    private static boolean shiftLook(Minecraft client, String name) {
        if (SHIFT_LOOKED.contains(name)) return true;
        if (shiftAt < 0) {
            xraw("keydown", "Shift_L");
            shiftAt = ticks;
            shiftShot = false;
        } else if (!shiftShot && ticks >= shiftAt + 14) {
            shot(client, name);
            shiftShot = true;
        } else if (shiftShot && ticks >= shiftAt + 18) {
            releaseShift();
            SHIFT_LOOKED.add(name);
        }
        return false;
    }

    private static void releaseShift() {
        if (shiftAt < 0) return;
        xraw("keyup", "Shift_L");
        shiftAt = -1;
    }

    /** A key event without moving the pointer first (it has to stay on the hovered item). */
    static void xraw(String... args) {
        try {
            List<String> cmd = new ArrayList<>(List.of("xdotool"));
            cmd.addAll(List.of(args));
            new ProcessBuilder(cmd).inheritIO().start().waitFor();
        } catch (Exception e) {
            log("xdotool failed: " + e);
        }
    }

    //#if MC < 1.20
    //$$ private static int lookTick;
    //$$
    //$$ /**
    //$$  * For the eye, not a check: the tooltips of a type and of the gear button on the rankings screen, photographed
    //$$  * (before 1.19.3 they are drawn by the mod's own button classes, after the table). True once done.
    //$$  */
    //$$ private static boolean looked(Minecraft client) {
    //$$     if (lookTick < 0) return true;
    //$$     try {
    //$$         lookTick++;
    //$$         if (lookTick == 1 && client.level != null) Screens.set(new BestInPackScreen(null));
    //$$         if (Screens.current() instanceof BestInPackScreen s) {
    //$$             if (lookTick == 10) {
    //$$                 s.selectCategoryForTest(Category.WEAPONS);
    //$$                 double[] c = s.chipCenterForTest("Pickaxes");
    //$$                 hover(client, c[0], c[1]);
    //$$             }
    //$$             if (lookTick == 20 || lookTick == 70) fixHover(client);
    //$$             if (lookTick == 50) shot(client, "smoke_type");
    //$$             if (lookTick == 60) {
    //$$                 double[] c = s.widgetCenterForTest("gear");
    //$$                 hover(client, c[0], c[1]);
    //$$             }
    //$$             if (lookTick == 100) shot(client, "smoke_gear");
    //$$             if (lookTick < 105) return false;
    //$$         }
    //$$     } catch (Throwable t) {
    //$$         log("look at the button tooltips failed: " + t);
    //$$     }
    //$$     Screens.set(null);
    //$$     lookTick = -1;
    //$$     ticks = 0; // the result is logged on the next tick
    //$$     return false;
    //$$ }
    //$$
    //#endif
    private static int searchStage, searchTick, skippedAtJoin = -2;

    /** How many items the game's own creative search finds for this text - asked the way the creative screen asks. */
    private static int creativeSearchHits(Minecraft client, String text) {
        return creativeNameTree(client).search(text).size();
    }

    private static net.minecraft.client.searchtree.SearchTree<ItemStack> creativeNameTree(Minecraft client) {
        //#if MC >= 1.21
        return client.getConnection().searchTrees().creativeNameSearch();
        //#else
        //$$ return client.getSearchTree(net.minecraft.client.searchtree.SearchRegistry.CREATIVE_NAMES);
        //#endif
    }

    /** The search box of the creative screen (EMI adds a search box of its own class to the same screen). */
    private static net.minecraft.client.gui.components.EditBox creativeSearchBox(Screen screen) {
        for (net.minecraft.client.gui.components.events.GuiEventListener l : screen.children()) {
            if (l != null && l.getClass() == net.minecraft.client.gui.components.EditBox.class) return (net.minecraft.client.gui.components.EditBox) l;
        }
        return null;
    }

    //#if MC >= 1.19.3
    /** Items in the operator tab (found by the command block in it); 0 when the tab is hidden. */
    private static int operatorTabItems() {
        for (net.minecraft.world.item.CreativeModeTab tab : net.minecraft.world.item.CreativeModeTabs.allTabs()) {
            if (tab.getType() != net.minecraft.world.item.CreativeModeTab.Type.CATEGORY) continue;
            for (ItemStack s : tab.getDisplayItems()) if (s.getItem() == Items.COMMAND_BLOCK) return tab.getDisplayItems().size();
        }
        return 0;
    }
    //#endif

    /**
     * Issue #3 - the game's own creative search with Best in Pack installed. Types into the real search box like a
     * player (a word with the open key's letter in it), then checks that the rankings being rebuilt (also while the
     * creative inventory is open, also with the operator tab on) never leave the search empty or the tab missing.
     */
    private static void creativeSearch(Minecraft client) {
        Screen inv = Screens.current();
        if (searchStage == 0) {   // back in creative mode (the server was asked a moment ago): open the inventory
            boolean creativeMode = client.gameMode != null && client.gameMode.getPlayerMode() == net.minecraft.world.level.GameType.CREATIVE;
            if (ticks < 30 || (!creativeMode && ticks < 300)) return;
            Screens.set(new InventoryScreen(client.player));
            searchStage = 1;
            searchTick = ticks;
            return;
        }
        if (searchStage == 1) {
            if (ticks < searchTick + 20) return;
            boolean creative = inv instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
            check(creative, "creative inventory open for the search test");
            if (!creative) {
                Screens.set(null);
                phase = 4;
                ticks = 0;
                return;
            }
            int hits = creativeSearchHits(client, "diamond");
            check(hits > 0, "the game's creative search index is filled (diamond: " + hits + ")");
            xdotool("key", "t");   // the chat key jumps to the search tab
            searchStage = 2;
            searchTick = ticks;
            return;
        }
        if (inv instanceof BestInPackScreen && (searchStage == 2 || searchStage == 3)) {
            check(false, "typing in the creative search box does not open Best in Pack (stage " + searchStage + ")");
            shot(client, "smoke_creative_search");
            Screens.set(null);
            phase = 4;
            ticks = 0;
            return;
        }
        if (!(inv instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen screen)) {
            check(false, "the creative inventory stayed open during the search test (stage " + searchStage + ", screen "
                    + (inv == null ? "none" : inv.getClass().getSimpleName()) + ")");
            phase = 4;
            ticks = 0;
            return;
        }
        net.minecraft.client.gui.components.EditBox box = creativeSearchBox(screen);
        if (searchStage == 2) {   // wait for the search tab (slow software rendering), then type
            boolean ready = box != null && box.isVisible();
            if (!ready && ticks < searchTick + 100) return;
            check(ready, "the chat key selects the creative search tab (after " + (ticks - searchTick) + " ticks)");
            log("items in the search tab before typing = " + screen.getMenu().items.size() + ", typing counts as typing = "
                    + com.bestinpack.compat.HoveredItem.typing(screen));
            // "bed" has the open key's letter in it: Best in Pack must leave it to the search box.
            xdotool("type", "--delay", "150", "bed");
            searchStage = 3;
            searchTick = ticks;
            return;
        }
        if (searchStage == 3) {
            String typed = box == null ? "" : box.getValue();
            if (!typed.equals("bed") && ticks < searchTick + 200) return;
            int shown = screen.getMenu().items.size();
            log("creative search box = '" + typed + "' after " + (ticks - searchTick) + " ticks, items shown = " + shown);
            check(typed.equals("bed"), "typed \"bed\" into the creative search box (the B stays a letter)");
            check(shown > 0, "typing in the creative search box finds items (bed: " + shown + ")");
            boolean bed = false;
            for (ItemStack s : screen.getMenu().items) bed |= s.getItem().getDescriptionId().endsWith(".red_bed");   // no Items.RED_BED from 26.2
            check(bed, "the creative search for \"bed\" shows the Red Bed");
            searchStage = 4;
            searchTick = ticks;
            return;
        }
        //#if MC >= 1.19.3
        int at = ticks - searchTick;
        if (searchStage == 4 && at == 20) {
            shot(client, "smoke_creative_search");   // a second later: the picture is the last frame drawn
        } else if (searchStage == 4 && at == 25) {
            // The rankings are rebuilt while the creative inventory is open: the search must go on working.
            ItemIndex.rebuild(client.level, client.player);
        } else if (searchStage == 4 && at == 35) {
            int hits = creativeSearchHits(client, "diamond");
            check(hits > 0, "creative search still works after the rankings were rebuilt with the inventory open (diamond: " + hits + ")");
            // Now with the operator tab on (Options > Controls > Operator Items Tab): the tab must appear and stay.
            client.options.operatorItemsTab().set(true);
            Screens.set(null);
            Screens.set(new InventoryScreen(client.player));
        } else if (searchStage == 4 && at == 45) {
            int op = operatorTabItems();
            log("operator tab items = " + op + ", player may use them = " + client.player.canUseGameMasterBlocks());
            check(op > 0, "the operator tab is filled when it is turned on (" + op + " items)");
            ItemIndex.rebuild(client.level, client.player);   // rebuilt with the operator tab showing
        } else if (searchStage == 4 && at == 55) {
            int op = operatorTabItems();
            int hits = creativeSearchHits(client, "command block");
            check(op > 0, "the operator tab is still there after the rankings were rebuilt (" + op + " items)");
            check(hits > 0, "creative search finds operator items after the rebuild (command block: " + hits + ")");
            Screens.set(null);
            ItemIndex.rebuild(client.level, client.player);   // and once more with the inventory closed
            Screens.set(new InventoryScreen(client.player));
        } else if (searchStage == 4 && at == 65) {
            int op = operatorTabItems();
            int hits = creativeSearchHits(client, "command block");
            check(op > 0 && hits > 0, "operator tab and its search after a rebuild with the inventory closed (" + op + " items, command block: " + hits + ")");
            check(ItemIndex.lastNotInCreative() == skippedAtJoin && !ItemIndex.ranksFor(Items.DIAMOND_SWORD).isEmpty(),
                    "the operator tab does not change the rankings (" + ItemIndex.lastNotInCreative() + " items outside the creative inventory, as before)");
            client.options.operatorItemsTab().set(false);
            Screens.set(null);
            ItemIndex.rebuild(client.level, client.player);
            Screens.set(new InventoryScreen(client.player));
        } else if (searchStage == 4 && at == 75) {
            int op = operatorTabItems();
            int hits = creativeSearchHits(client, "diamond");
            check(op == 0, "the operator tab is hidden again when it is turned off");
            check(hits > 0, "creative search works after the operator tab was turned off (diamond: " + hits + ")");
            Screens.set(null);
            phase = 4;
            ticks = 0;
        }
        //#else
        //$$ if (searchStage == 4 && ticks == searchTick + 20) {
        //$$     shot(client, "smoke_creative_search");
        //$$     Screens.set(null);
        //$$     phase = 4;
        //$$     ticks = 0;
        //$$ }
        //#endif
    }

    // ------------------------------------------------------------------ pieces: gear ranked by its own numbers

    private static boolean piecesDone, silentGear;
    private static int pieceTick, pieceTries, piecesHeld;
    private static BestInPackScreen pieceScreen;
    private static ItemStack boosted, gearPiece;

    static void serverCommand(net.minecraft.server.MinecraftServer server, String command) {
        try {
            //#if MC >= 1.19
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
            //#else
            //$$ server.getCommands().performCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
            //#endif
        } catch (Throwable t) {
            log("command failed: " + command + " - " + t);
        }
    }

    /** A command whose answer (or what went wrong) goes to the log. */
    private static void serverCommandLogged(net.minecraft.server.MinecraftServer server, String command) {
        try {
            //#if MC >= 1.19
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
            //#else
            //$$ server.getCommands().performCommand(server.createCommandSourceStack(), command);
            //#endif
        } catch (Throwable t) {
            log("command failed: " + command + " - " + t);
        }
    }

    /** The row of a piece in the weapon table, or else in the armor table. */
    private static com.bestinpack.index.Row rowOf(ItemStack s) {
        com.bestinpack.index.Row w = ItemIndex.pieceRow(Category.WEAPONS, s);
        return w != null ? w : ItemIndex.pieceRow(Category.ARMOR, s);
    }

    /** The rows the creative inventory's variants gave (Silent Gear's sample pieces). */
    private static List<com.bestinpack.index.Row> variantRows(Minecraft client) {
        List<com.bestinpack.index.Row> out = new ArrayList<>();
        for (Category c : new Category[]{Category.WEAPONS, Category.ARMOR}) {
            com.bestinpack.index.Table t = ItemIndex.get(c, client.level, client.player);
            if (t != null) for (com.bestinpack.index.Row r : t.rows) if (r.variant) out.add(r);
        }
        return out;
    }

    /**
     * Gives the pieces to test with: an ordinary diamond sword, one with a bonus of its own (the way to write it
     * changed with the game versions - the ones this version does not know simply fail), and, with Silent Gear,
     * random gear by its own command, as its versions name it.
     */
    private static void givePieces(Minecraft client, List<com.bestinpack.index.Row> variants) {
        var server = client.getSingleplayerServer();
        if (server == null) return;
        java.util.Set<String> ids = new java.util.LinkedHashSet<>();
        if (silentGear) {
            ids.add("silentgear:sword");
            ids.add("silentgear:chestplate");
            ids.add("silentgear:pickaxe");
        }
        int tier = 2 + pieceTries;
        boolean first = pieceTries == 0;
        server.execute(() -> {
            if (first) {
                serverCommand(server, "give @a minecraft:diamond_sword");
                serverCommand(server, "give @a minecraft:diamond_sword{AttributeModifiers:[{AttributeName:\"minecraft:generic.attack_damage\",Name:\"bip\",Amount:20.0d,Operation:0,UUID:[I;11,22,33,44],Slot:\"mainhand\"}]}");
                serverCommand(server, "give @a minecraft:diamond_sword[attribute_modifiers=[{type:\"minecraft:generic.attack_damage\",name:\"bip\",amount:20.0d,operation:\"add_value\",uuid:[I;11,22,33,44],slot:\"mainhand\"}]]");
                serverCommand(server, "give @a minecraft:diamond_sword[attribute_modifiers=[{type:\"minecraft:generic.attack_damage\",id:\"bip:test\",amount:20.0d,operation:\"add_value\",slot:\"mainhand\"}]]");
                serverCommand(server, "give @a minecraft:diamond_sword[attribute_modifiers=[{type:\"minecraft:attack_damage\",id:\"bip:test\",amount:20.0d,operation:\"add_value\",slot:\"mainhand\"}]]");
            }
            for (String id : ids) {
                serverCommand(server, "sgear random @a " + id + " " + tier);
                serverCommand(server, "sgear_random_gear @a " + id + " " + tier);
            }
        });
    }

    private static int rankIn(ItemStack s, String group) {
        for (ItemIndex.RankEntry e : ItemIndex.ranksFor(s)) if (e.groupKey().equals(group)) return e.rank();
        return -1;
    }

    /**
     * Armor, weapons and tools are ranked by the numbers of the piece: an ordinary sword is its ranked row whatever
     * its wear, a sword with a bonus of its own (and Silent Gear's gear built from parts) gets the place it would
     * take and a row of its own, and the screen lists it - under the open key and under "Have".
     */
    private static void pieces(Minecraft client) {
        pieceTick++;
        if (client.level == null || client.player == null) {
            piecesDone = true;
            ticks = 0;
            return;
        }
        if (pieceTick == 1) {
            Screens.set(null);
            silentGear = false;
            for (net.minecraft.world.item.Item it : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
                if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it).getNamespace().equals("silentgear")) { silentGear = true; break; }
            }
            List<com.bestinpack.index.Row> rows = variantRows(client);
            log("pieces: Silent Gear " + (silentGear ? "installed" : "not installed") + ", " + rows.size() + " rows from creative-inventory variants of "
                    + ItemIndex.pieceRankedItems().size() + " items (" + com.bestinpack.index.CreativeItems.summary + ")");
            if (!rows.isEmpty()) {
                com.bestinpack.index.Row ranked = null, other = null;
                for (com.bestinpack.index.Row r : rows) if (!ItemIndex.ranksFor(r.stack).isEmpty()) { ranked = r; break; }
                check(ranked != null, "a ranked piece shows its place in the tooltip"
                        + (ranked == null ? "" : ": " + ranked.name + " " + ItemIndex.ranksFor(ranked.stack)));
                if (ranked != null) {
                    check(rowOf(ranked.stack.copy()) == ranked, "a copy of a ranked piece is that ranked piece");
                    for (com.bestinpack.index.Row r : rows) {
                        if (r.item == ranked.item && r != ranked && !java.util.Arrays.equals(r.values, ranked.values)) { other = r; break; }
                    }
                    if (other != null) check(rowOf(other.stack) == other && other != ranked,
                            "two pieces of one item with different stats are told apart (" + ranked.name + " / " + other.name + ")");
                    else log("no second piece of " + ranked.id + " with other stats");
                }
            }
            givePieces(client, rows);
        }
        if (pieceTick == 60) {
            ItemStack plain = null;
            ItemStack bonus = null, gear = null;
            int held = 0, gearHeld = 0, gearOwn = 0;
            var inv = client.player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack s = inv.getItem(i);
                if (s.isEmpty()) continue;
                com.bestinpack.index.Row r = rowOf(s);
                if (r == null) continue;
                held++;
                String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
                if (id.equals("minecraft:diamond_sword")) {
                    if (r.own) bonus = s;
                    else plain = s;
                } else if (id.startsWith("silentgear:")) {
                    gearHeld++;
                    if (r.own) {
                        gearOwn++;
                        if (gear == null && !ItemIndex.ranksFor(s).isEmpty()) gear = s;
                    }
                }
            }
            piecesHeld = held;
            log("pieces held: " + held + " (Silent Gear " + gearHeld + ", of them with numbers of their own " + gearOwn + ")");
            if (silentGear && gear == null && pieceTries < 3) {
                pieceTries++;
                givePieces(client, variantRows(client));
                pieceTick = 20;
                return;
            }
            check(plain != null, "an ordinary diamond sword is its ranked row");
            if (plain != null) {
                ItemStack worn = plain.copy();
                worn.setDamageValue(7);
                check(rowOf(worn) == rowOf(plain) && ItemIndex.ranksFor(worn).equals(ItemIndex.ranksFor(plain)),
                        "wear does not change what a piece is ranked as " + ItemIndex.ranksFor(plain));
            }
            check(bonus != null, "a diamond sword with a bonus of its own has a row of its own");
            if (bonus != null && plain != null) {
                int mine = rankIn(bonus, "weapons"), usual = rankIn(plain, "weapons");
                check(mine >= 1 && usual >= 1 && mine < usual, "the sword with +20 damage ranks above the ordinary one (#" + mine + " against #" + usual
                        + "): " + ItemIndex.describePiece(bonus));
            }
            if (silentGear) {
                check(gear != null, "one of " + gearHeld + " random Silent Gear pieces has numbers of its own and a place"
                        + (gear == null ? "" : ": " + gear.getHoverName().getString() + " " + ItemIndex.ranksFor(gear)));
                if (gear != null) {
                    boolean sane = true;
                    for (ItemIndex.RankEntry e : ItemIndex.ranksFor(gear)) if (e.rank() < 1 || e.rank() > e.total()) sane = false;
                    check(sane, "the place of the Silent Gear piece is inside its ranking");
                }
            }
            boosted = bonus == null ? null : bonus.copy();
            gearPiece = gear == null ? null : gear.copy();
            if (boosted == null && gearPiece == null) {
                piecesDone = true;
                ticks = 0;
                return;
            }
            pieceScreen = BestInPackScreen.openAt(null, boosted != null ? boosted : gearPiece);
            Screens.set(pieceScreen);
        }
        if (pieceTick == 80 && pieceScreen != null) {
            ItemStack shown = boosted != null ? boosted : gearPiece;
            screenLists(shown, boosted != null ? "the sword with a bonus" : "the Silent Gear piece");
            if (boosted != null && gearPiece != null) {
                pieceScreen = BestInPackScreen.openAt(null, gearPiece);
                Screens.set(pieceScreen);
            } else {
                pieceTick = 100;
            }
        }
        if (pieceTick == 100 && boosted != null && gearPiece != null && pieceScreen != null) {
            screenLists(gearPiece, "the Silent Gear piece");
        }
        if (pieceTick >= 110) {
            Screens.set(null);
            piecesDone = true;
            ticks = 0;
        }
    }

    private static void screenLists(ItemStack piece, String what) {
        int at = pieceScreen.pieceRowForTest(piece);
        check(at >= 0, "the open key over " + what + " lists it where it would rank (row " + (at + 1) + " of "
                + pieceScreen.visibleRowCountForTest() + ")");
        pieceScreen.setHaveForTest(true);
        int rows = pieceScreen.visibleRowCountForTest();
        check(pieceScreen.pieceRowForTest(piece) >= 0 && rows >= 1 && rows <= piecesHeld + 1,
                "\"Have\" lists " + what + " as a row (" + rows + " rows for " + piecesHeld + " pieces held)");
    }

    // ------------------------------------------------------------------ overrides.json: the modpack's numbers and places

    private static boolean overridesDone;

    private static com.bestinpack.index.Row tableRow(Minecraft client, Category c, net.minecraft.world.item.Item item) {
        com.bestinpack.index.Table t = ItemIndex.get(c, client.level, client.player);
        if (t != null) for (com.bestinpack.index.Row r : t.rows) if (r.item == item) return r;
        return null;
    }

    private static double cell(Minecraft client, Category c, net.minecraft.world.item.Item item, String column) {
        com.bestinpack.index.Row r = tableRow(client, c, item);
        return r == null ? Double.NaN : r.value(ItemIndex.get(c, client.level, client.player).indexOf(column));
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) <= 1e-6 * Math.max(1, Math.abs(b));
    }

    private static boolean setIn(ItemStack s, String group) {
        for (ItemIndex.RankEntry e : ItemIndex.ranksFor(s)) if (e.groupKey().equals(group)) return e.set();
        return false;
    }

    /**
     * A modpack's overrides.json: numbers set, added to and multiplied (and the numbers that follow from them), items
     * placed on top of rankings, mistakes named and skipped – and everything as before once the file is back.
     */
    private static void overrides(Minecraft client) {
        overridesDone = true;   // one tick; whatever happens here, the test goes on
        ticks = 0;
        if (client.level == null || client.player == null) return;
        Path file = com.bestinpack.config.Overrides.path();
        String original = null;
        try {
            check(com.bestinpack.config.Overrides.COLUMNS.equals(ItemIndex.numberColumnKeys()), "overrides.json knows every number column");
            Config.reload();
            ItemIndex.ensureBuilt(client.level, client.player);
            original = Files.exists(file) ? Files.readString(file) : null;
            check(original != null && com.bestinpack.config.Overrides.get().isEmpty() && com.bestinpack.config.Overrides.get().problems.isEmpty(),
                    "an empty overrides.json is written when there is none");
            ItemStack gold = new ItemStack(Items.GOLDEN_SWORD), netherite = new ItemStack(Items.NETHERITE_SWORD);
            int goldBefore = rankIn(gold, "weapons"), netheriteBefore = rankIn(netherite, "weapons");
            int kelpBefore = rankIn(new ItemStack(Items.DRIED_KELP), "food");
            double woodScore = cell(client, Category.WEAPONS, Items.WOODEN_PICKAXE, "score");
            double stoneDamage = cell(client, Category.WEAPONS, Items.STONE_SWORD, "damage"), stoneSpeed = cell(client, Category.WEAPONS, Items.STONE_SWORD, "speed");
            double ironDps = cell(client, Category.WEAPONS, Items.IRON_SWORD, "dps");
            double breadSaturation = cell(client, Category.FOOD, Items.BREAD, "saturation");
            double coalBurn = cell(client, Category.FUEL, Items.COAL, "burn_time");
            check(goldBefore > 4 && !setIn(gold, "weapons"), "before: the golden sword is #" + goldBefore + " of the weapons, nothing set");

            Files.writeString(file, "{ this is not JSON");
            Config.reload();
            com.bestinpack.config.Overrides broken = com.bestinpack.config.Overrides.get();
            check(broken.isEmpty() && broken.problems.size() == 1 && Files.readString(file).equals("{ this is not JSON"),
                    "a file that cannot be read changes nothing, is named and is left alone " + broken.problems);

            Files.writeString(file, String.join("\n",
                    "{",
                    "  // what a modpack author writes; comments are fine",
                    "  \"showMarks\": false,",
                    "  \"values\": {",
                    "    \"minecraft:wooden_sword\": { \"dps\": 1000000 },",
                    "    \"minecraft:stone_sword\": { \"damage\": \"+100\" },",
                    "    \"minecraft:iron_sword\": { \"DPS\": \"x2\" },",
                    "    \"bread\": { \"hunger\": 20 },",
                    "    \"minecraft:coal\": { \"burn_time\": \"+50%\" },",
                    "    \"minecraft:leather_helmet\": { \"armor\": 100000 },",
                    "    \"minecraft:wooden_pickaxe\": { \"mining\": \"x4\" },",
                    "    \"minecraft:apple\": { \"nonsense\": 3, \"hunger\": \"many\" },",
                    "    \"nomod:nothing\": { \"dps\": 5 }",
                    "  },",
                    "  \"top\": {",
                    "    \"weapons\": [\"minecraft:golden_sword\", \"minecraft:wooden_axe\", \"minecraft:diamond_sword\"],",
                    "    \"pickaxes\": \"minecraft:golden_pickaxe\",",
                    "    \"food\": [\"minecraft:dried_kelp\"],",
                    "    \"chest\": [\"leather_chestplate\"],",
                    "    \"fuels\": [\"minecraft:stick\"],",
                    "    \"spoons\": [\"minecraft:stick\"]",
                    "  },",
                    "  \"extra\": 1",
                    "}"));
            Config.reload();
            com.bestinpack.config.Overrides o = com.bestinpack.config.Overrides.get();
            check(!o.showMarks, "showMarks: false is read");
            check(o.problems.size() == 4, "the four mistakes are named and skipped (unknown column, bad number, unknown ranking, unknown entry): " + o.problems);
            ItemIndex.ensureBuilt(client.level, client.player);

            check(rankIn(gold, "weapons") == 1 && rankIn(new ItemStack(Items.WOODEN_AXE), "weapons") == 2
                            && rankIn(new ItemStack(Items.DIAMOND_SWORD), "weapons") == 3,
                    "\"top\" puts the golden sword, the wooden axe and the diamond sword on #1, #2, #3 of the weapons (#"
                            + rankIn(gold, "weapons") + ", #" + rankIn(new ItemStack(Items.WOODEN_AXE), "weapons") + ", #" + rankIn(new ItemStack(Items.DIAMOND_SWORD), "weapons") + ")");
            check(rankIn(new ItemStack(Items.WOODEN_SWORD), "weapons") == 4, "a set number ranks: the wooden sword with 1 000 000 DPS is #"
                    + rankIn(new ItemStack(Items.WOODEN_SWORD), "weapons") + " (first after the three on top)");
            check(setIn(gold, "weapons") && setIn(new ItemStack(Items.WOODEN_SWORD), "weapons") && !setIn(netherite, "weapons"),
                    "the tooltip knows what the modpack set (golden and wooden sword) and what it did not (netherite sword)");
            check(rankIn(netherite, "weapons") > netheriteBefore, "the weapons below move down (netherite sword #" + netheriteBefore + " -> #" + rankIn(netherite, "weapons") + ")");
            com.bestinpack.index.Row stone = tableRow(client, Category.WEAPONS, Items.STONE_SWORD);
            com.bestinpack.index.Table weapons = ItemIndex.get(Category.WEAPONS, client.level, client.player);
            int dpsCol = weapons.indexOf("dps"), dmgCol = weapons.indexOf("damage"), durCol = weapons.indexOf("durability");
            check(stone != null && near(stone.value(dmgCol), stoneDamage + 100) && near(stone.value(dpsCol), (stoneDamage + 100) * stoneSpeed),
                    "\"+100\" adds to the damage and the DPS follows (" + (stone == null ? "no row" : stone.value(dmgCol) + " / " + stone.value(dpsCol)) + ")");
            check(stone != null && stone.changed(dmgCol) && stone.changed(dpsCol) && !stone.changed(durCol) && near(stone.game[dmgCol], stoneDamage),
                    "the row knows which numbers were changed and what the game said");
            check(near(cell(client, Category.WEAPONS, Items.IRON_SWORD, "dps"), ironDps * 2), "\"x2\" multiplies (iron sword DPS " + ironDps + " -> "
                    + cell(client, Category.WEAPONS, Items.IRON_SWORD, "dps") + "), column names in any case");
            check(near(cell(client, Category.WEAPONS, Items.WOODEN_PICKAXE, "score"), woodScore * 2), "the tool score follows the mining speed (x4 speed = x2 score: "
                    + woodScore + " -> " + cell(client, Category.WEAPONS, Items.WOODEN_PICKAXE, "score") + ")");
            check(rankIn(new ItemStack(Items.GOLDEN_PICKAXE), "pickaxes") == 1, "one item id instead of a list is fine (golden pickaxe #1 of the pickaxes)");
            check(near(cell(client, Category.FOOD, Items.BREAD, "hunger"), 20) && near(cell(client, Category.FOOD, Items.BREAD, "total"), 20 + breadSaturation),
                    "an id without \"minecraft:\" works and Total follows the hunger (bread " + cell(client, Category.FOOD, Items.BREAD, "total") + ")");
            check(rankIn(new ItemStack(Items.DRIED_KELP), "food") == 1 && kelpBefore > 1, "dried kelp on top of the food (#" + kelpBefore + " -> #1)");
            check(rankIn(new ItemStack(Items.LEATHER_HELMET), "helmets") == 1, "a set armor value makes the leather helmet #1 of the helmets");
            check(rankIn(new ItemStack(Items.LEATHER_CHESTPLATE), "chestplates") == 1, "\"chest\" is understood as chestplates (leather chestplate #1)");
            if (ItemIndex.hasFuelData()) {
                check(near(cell(client, Category.FUEL, Items.COAL, "burn_time"), coalBurn * 1.5) && near(cell(client, Category.FUEL, Items.COAL, "smelts"), coalBurn * 1.5 / 10),
                        "\"+50%\" on the burn time, and the items smelted follow (coal " + coalBurn + " s -> " + cell(client, Category.FUEL, Items.COAL, "burn_time") + " s)");
                check(rankIn(new ItemStack(Items.STICK), "fuels") == 1, "sticks on top of the fuels");
            }
            if (boosted != null) {
                check(rankIn(boosted, "weapons") == 3, "a player's own piece of an item on top has that item's place (sword with a bonus #" + rankIn(boosted, "weapons") + ")");
            }

            BestInPackScreen screen = BestInPackScreen.openAt(null, gold);
            Screens.set(screen);
            List<String> first = screen.firstNamesForTest(4);
            check(first.size() == 4 && first.get(0).startsWith("Golden Sword #1/r1") && first.get(1).startsWith("Wooden Axe #2/r2")
                    && first.get(2).startsWith("Diamond Sword #3/r3") && first.get(3).startsWith("Wooden Sword #4/r4"), "the screen lists them in that order " + first);
            screen.toggleSortForTest("durability");
            List<String> byDurability = screen.firstNamesForTest(1);
            check(!byDurability.isEmpty() && !byDurability.get(0).startsWith("Golden Sword"), "sorted by another column the list is by that column " + byDurability);
            shot(client, "smoke_overrides");
            Screens.set(null);
        } catch (Throwable t) {
            BestInPack.LOGGER.error("SMOKE: overrides test", t);
            check(false, "overrides test ran (" + t + ")");
        } finally {
            try {
                if (original != null) Files.writeString(file, original);
                else Files.deleteIfExists(file);
            } catch (Exception e) {
                log("could not put overrides.json back: " + e);
            }
            Config.reload();
            ItemIndex.ensureBuilt(client.level, client.player);
        }
        check(com.bestinpack.config.Overrides.get().isEmpty() && rankIn(new ItemStack(Items.GOLDEN_SWORD), "weapons") > 4,
                "with the file back, the rankings are the game's again (golden sword #" + rankIn(new ItemStack(Items.GOLDEN_SWORD), "weapons") + ")");
    }

    // ------------------------------------------------------------------ edges: what a walk through the screen does not meet

    private static boolean edgesDone;
    private static int edgeTick;

    private static com.google.gson.JsonObject jsonOf(Path file) throws java.io.IOException {
        com.google.gson.stream.JsonReader reader = new com.google.gson.stream.JsonReader(new java.io.StringReader(Files.readString(file)));
        reader.setLenient(true);
        return com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
    }

    /**
     * Hidden items in the player's hands, settings files with mistakes in them, the gear button and a file edited
     * meanwhile, numbers a rounding apart, pieces with the same numbers in another slot, tools whose rules only
     * allow, and a mining speed of 0.
     */
    private static void edges(Minecraft client) {
        edgeTick++;
        if (client.level == null || client.player == null) {
            edgesDone = true;
            ticks = 0;
            return;
        }
        if (edgeTick == 1) {
            Screens.set(null);
            // The creative-inventory test closed its screen without closing its menu. With that menu still current
            // the client files what the server puts into the main inventory (not the hotbar) under the menu's slots.
            if (client.player.containerMenu != client.player.inventoryMenu) client.player.closeContainer();
            edgesHidden(client);
            edgesNumbers(client);
            edgesConfig(client);
            edgesOverrides(client);
            System.gc();
            log("inventory screens still remembered after a GC: " + BestInPackClient.buttonsRemembered());
            log("free inventory slots before the tools are given: " + freeSlots(client));
            var server = client.getSingleplayerServer();
            if (server != null) server.execute(() -> {
                //#if MC >= 1.20.5
                // Tools whose rules only allow: a stick for stone, a pickaxe for all a pickaxe mines, a stick for dirt
                // and a stick for all a shovel mines.
                serverCommandLogged(server, "give @a minecraft:stick[tool={rules:[{blocks:\"minecraft:stone\",speed:6.0,correct_for_drops:true}]}]");
                serverCommandLogged(server, "give @a minecraft:wooden_pickaxe[tool={rules:[{blocks:\"#minecraft:mineable/pickaxe\",speed:7.0,correct_for_drops:true}]}]");
                serverCommandLogged(server, "give @a minecraft:stick[tool={rules:[{blocks:\"minecraft:dirt\",speed:5.0,correct_for_drops:true}]}]");
                serverCommandLogged(server, "give @a minecraft:stick[tool={rules:[{blocks:\"#minecraft:mineable/shovel\",speed:5.5,correct_for_drops:true}]}]");
                //#endif
                // onlyDiscovered masks in survival only.
                server.getPlayerList().getPlayers().forEach(p -> p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL));
            });
        }
        // The gives and the game mode come from the server thread: wait for them instead of counting on a tick.
        if (edgeStage == 0 && edgeTick > 1) {
            boolean arrived = !client.player.isCreative();
            //#if MC >= 1.20.5
            arrived &= count(client, Items.STICK) >= 3 && count(client, Items.WOODEN_PICKAXE) >= 1;
            //#endif
            if (!arrived && edgeTick < 600) return;
            log("the server's answer took " + edgeTick + " ticks");
            if (!arrived) dumpInventories(client);
            //#if MC >= 1.20.5
            edgesTools(client);
            //#endif
            edgesDiscovery(client);
            jeiHid = false;
            jeiSword = new ItemStack(Items.IRON_SWORD);
            try {
                if ("JEI".equals(RecipeViewers.available()) && RecipeViewers.hidingReady() && !ItemIndex.ranksFor(jeiSword).isEmpty()) {
                    RecipeViewers.setHiddenForTest(jeiSword, true);
                    jeiHid = true;
                }
            } catch (Throwable t) {
                log("could not hide a stack in JEI: " + t);
            }
            haveScreen = new BestInPackScreen(null);
            Screens.set(haveScreen);
            edgeStage = 1;
            edgeMark = edgeTick;
            return;
        }
        if (edgeStage == 1 && edgeTick == edgeMark + 20) {
            // JEI told that the iron sword is hidden now: the rankings follow without a new join.
            if (jeiHid) {
                ItemIndex.ensureBuilt(client.level, client.player);
                if (!RecipeViewers.isHidden(jeiSword)) {
                    log("note: this JEI cannot tell what is hidden - the live hiding checks are skipped");
                    jeiHid = false;
                    RecipeViewers.setHiddenForTest(jeiSword, false);
                } else {
                    check(ItemIndex.ranksFor(Items.IRON_SWORD).isEmpty() && ItemIndex.ranksFor(jeiSword).isEmpty() && rowOf(jeiSword) == null,
                            "an item hidden in JEI while playing leaves the rankings, also as the piece in the hand");
                    RecipeViewers.setHiddenForTest(jeiSword, false);
                }
            }
            // "Have" follows what is picked up while the screen is open.
            if (Screens.current() == haveScreen) {
                haveScreen.selectCategoryForTest(Category.FOOD);
                haveScreen.setHaveForTest(true);
                haveBefore = haveScreen.visibleRowCountForTest();
                var server = client.getSingleplayerServer();
                if (server != null) server.execute(() -> serverCommandLogged(server, "give @a minecraft:rabbit_stew"));
            } else {
                haveBefore = -1;
                check(false, "the rankings screen stayed open for the \"Have\" test");
            }
            edgeStage = 2;
            edgeMark = edgeTick;
            return;
        }
        if (edgeStage == 2) {
            // The stew is in the inventory, and the screen has looked at the inventory since (it does every 10 ticks).
            if (stewTick == 0 && count(client, Items.RABBIT_STEW) > 0) stewTick = edgeTick;
            boolean done = (stewTick > 0 && edgeTick >= stewTick + 25 && edgeTick >= edgeMark + 40) || edgeTick >= edgeMark + 600;
            if (!done) return;
            if (jeiHid) {
                ItemIndex.ensureBuilt(client.level, client.player);
                check(!RecipeViewers.isHidden(jeiSword) && !ItemIndex.ranksFor(jeiSword).isEmpty(), "shown again in JEI, it is ranked again");
            }
            if (haveBefore >= 0) {
                int now = haveScreen.visibleRowCountForTest();
                check(now == haveBefore + 1, "\"Have\" lists a food picked up while the screen is open (" + haveBefore + " -> " + now
                        + " rows, the stew came after " + (stewTick == 0 ? "never" : (stewTick - edgeMark) + " ticks") + ")");
            }
            Screens.set(null);
            var server = client.getSingleplayerServer();
            if (server != null) server.execute(() -> server.getPlayerList().getPlayers().forEach(p -> p.setGameMode(net.minecraft.world.level.GameType.CREATIVE)));
            edgesDone = true;
            ticks = 0;
        }
    }

    private static int edgeStage, edgeMark, stewTick;

    /** What the client and the server hold as the player's inventory, for a test that waited in vain. */
    private static void dumpInventories(Minecraft client) {
        StringBuilder sb = new StringBuilder();
        var inv = client.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (!inv.getItem(i).isEmpty()) sb.append(i).append('=').append(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(inv.getItem(i).getItem()).getPath()).append(' ');
        }
        log("client inventory (creative " + client.player.isCreative() + ", alive " + client.player.isAlive() + ", menu " + client.player.containerMenu.getClass().getSimpleName()
                + ", screen " + (Screens.current() == null ? "none" : Screens.current().getClass().getSimpleName()) + "): " + sb);
        var server = client.getSingleplayerServer();
        if (server != null) server.execute(() -> server.getPlayerList().getPlayers().forEach(p -> {
            StringBuilder s2 = new StringBuilder();
            var si = p.getInventory();
            for (int i = 0; i < si.getContainerSize(); i++) {
                if (!si.getItem(i).isEmpty()) s2.append(i).append('=').append(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(si.getItem(i).getItem()).getPath()).append(' ');
            }
            log("server inventory (alive " + p.isAlive() + ", menu " + p.containerMenu.getClass().getSimpleName() + "): " + s2);
        }));
    }

    private static int count(Minecraft client, net.minecraft.world.item.Item item) {
        int n = 0;
        var inv = client.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).getItem() == item) n++;
        return n;
    }

    private static int freeSlots(Minecraft client) {
        int free = 0;
        var inv = client.player.getInventory();
        for (int i = 0; i < 36 && i < inv.getContainerSize(); i++) if (inv.getItem(i).isEmpty()) free++;
        return free;
    }

    private static ItemStack jeiSword;
    private static boolean jeiHid;
    private static BestInPackScreen haveScreen;
    private static int haveBefore = -1;

    //#if MC >= 1.20.5
    /** Tools whose rules only allow: their tier is what they really harvest, and a stick with such rules is a tool. */
    private static void edgesTools(Minecraft client) {
        try {
            com.bestinpack.index.Table weapons = ItemIndex.get(Category.WEAPONS, client.level, client.player);
            int tierCol = weapons.indexOf("tier"), miningCol = weapons.indexOf("mining"), scoreCol = weapons.indexOf("score"), typeCol = weapons.indexOf("type");
            com.bestinpack.index.Row stoneOnly = null, everything = null, dirtOnly = null, shovel = null;
            var inv = client.player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack s = inv.getItem(i);
                if (s.isEmpty() || (s.getItem() != Items.WOODEN_PICKAXE && s.getItem() != Items.STICK)) continue;
                com.bestinpack.index.Row r = ItemIndex.pieceRow(Category.WEAPONS, s);
                if (r == null || !r.own) continue;
                if (near(r.value(miningCol), 6)) stoneOnly = r;
                else if (near(r.value(miningCol), 7)) everything = r;
                else if (near(r.value(miningCol), 5)) dirtOnly = r;
                else if (near(r.value(miningCol), 5.5)) shovel = r;
            }
            int sticks = 0, picks = 0;
            for (int i = 0; i < inv.getContainerSize(); i++) {
                if (inv.getItem(i).getItem() == Items.STICK) sticks++;
                if (inv.getItem(i).getItem() == Items.WOODEN_PICKAXE) picks++;
            }
            log("tools test: " + sticks + " stacks of sticks and " + picks + " wooden pickaxes in the inventory, " + freeSlots(client) + " free slots");
            check(stoneOnly != null && everything != null && dirtOnly != null && shovel != null,
                    "the four tools with rules of their own were given and read - a stick with a tool component is a tool");
            if (stoneOnly != null && everything != null) {
                check(stoneOnly.text(typeCol).equals("Pickaxe") && stoneOnly.text(tierCol).equals("Wood"),
                        "a stick whose only rule allows stone is a pickaxe that unlocks stone, not everything (tier "
                                + stoneOnly.text(tierCol) + ", score " + stoneOnly.value(scoreCol) + ")");
                check(everything.text(tierCol).equals("Any"), "a pickaxe whose only rule allows all a pickaxe mines unlocks everything (tier "
                        + everything.text(tierCol) + ", score " + everything.value(scoreCol) + ")");
            }
            if (dirtOnly != null && shovel != null) {
                check(dirtOnly.text(typeCol).equals("Shovel") && dirtOnly.text(tierCol).isEmpty() && !dirtOnly.hasValue(tierCol),
                        "a stick whose only rule allows dirt is a shovel without a tier (tier \"" + dirtOnly.text(tierCol) + "\", score " + dirtOnly.value(scoreCol) + ")");
                check(shovel.text(tierCol).equals("Any") && shovel.value(scoreCol) > dirtOnly.value(scoreCol) * 3,
                        "a stick whose only rule allows all a shovel mines is as good as any (tier " + shovel.text(tierCol) + ", score " + shovel.value(scoreCol) + ")");
            }
        } catch (Throwable t) {
            BestInPack.LOGGER.error("SMOKE: tool rules test", t);
            check(false, "tool rules test ran (" + t + ")");
        }
    }
    //#endif

    /**
     * onlyDiscovered: an item the player never had is a "???" row; its place is not told in a tooltip, and the open
     * key over it does not point at its row. Read from the file, as the screen reads the settings when it opens.
     */
    private static void edgesDiscovery(Minecraft client) {
        check("world_test_a".equals(Discovery.keyOf("world_test_a")) && "server_mc.example.net".equals(Discovery.keyOf("server_mc.example.net")),
                "a world or server whose name is plain keeps its key");
        check(!Discovery.keyOf("world_Test A").equals(Discovery.keyOf("world_Test_A")) && Discovery.keyOf("world_Test A").startsWith("world_test_a~")
                        && !Discovery.keyOf("world_Test A").equals(Discovery.keyOf("world_test_a")),
                "\"Test A\", \"Test_A\" and \"test_a\" are three worlds (" + Discovery.keyOf("world_Test A") + ", " + Discovery.keyOf("world_Test_A") + ")");
        Path file = Config.path();
        String original = null;
        try {
            original = Files.readString(file);
            com.google.gson.JsonObject json = jsonOf(file);
            json.addProperty("onlyDiscovered", true);
            json.addProperty("tooltipRank", "ALWAYS");
            Files.writeString(file, json.toString());
            Config.reload();
            ItemIndex.ensureBuilt(client.level, client.player);
            if (!Discovery.active()) {
                check(false, "onlyDiscovered masks in survival (the player is " + (client.player.isCreative() ? "still in creative" : "not in creative") + ")");
                return;
            }
            Discovery.addForTest(Items.DIAMOND_SWORD);
            net.minecraft.world.item.Item unknown = null;
            for (com.bestinpack.index.Row r : ItemIndex.get(Category.WEAPONS, client.level, client.player).rows) {
                if (!r.variant && !Discovery.isKnown(r.item) && !ItemIndex.ranksFor(r.stack).isEmpty()) { unknown = r.item; break; }
            }
            check(unknown != null, "a ranked weapon the player never had: " + unknown);
            if (unknown == null) return;
            List<Component> lines = new ArrayList<>();
            BestInPackClient.onTooltip(new ItemStack(unknown), lines);
            check(lines.isEmpty(), "onlyDiscovered: no place in the tooltip of an item the player never had");
            BestInPackClient.onTooltip(new ItemStack(Items.DIAMOND_SWORD), lines);
            check(!lines.isEmpty(), "onlyDiscovered: a discovered item shows its place");
            check(!BestInPackScreen.openAt(null, new ItemStack(unknown)).jumpsForTest(), "onlyDiscovered: the open key over an item never had does not point at its row");
            check(BestInPackScreen.openAt(null, new ItemStack(Items.DIAMOND_SWORD)).jumpsForTest(), "onlyDiscovered: over a discovered item it does");
        } catch (Throwable t) {
            BestInPack.LOGGER.error("SMOKE: discovery test", t);
            check(false, "discovery test ran (" + t + ")");
        } finally {
            try {
                if (original != null) Files.writeString(file, original);
            } catch (Exception e) {
                log("could not put bestinpack.json back: " + e);
            }
            Config.reload();
            ItemIndex.ensureBuilt(client.level, client.player);
        }
    }

    /** What the config hides stays hidden as the piece in the player's hands: no place, no row of its own. */
    private static void edgesHidden(Minecraft client) {
        Config cfg = Config.get();
        List<String> before = cfg.hiddenItems;
        try {
            ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
            ItemIndex.ensureBuilt(client.level, client.player);
            check(!ItemIndex.ranksFor(sword).isEmpty() && rowOf(sword) != null, "before hiding: a diamond sword in the hand is ranked");
            cfg.hiddenItems = new ArrayList<>(List.of("minecraft:diamond_sword"));
            ItemIndex.ensureBuilt(client.level, client.player);
            check(ItemIndex.ranksFor(Items.DIAMOND_SWORD).isEmpty() && ItemIndex.ranksFor(sword).isEmpty() && rowOf(sword) == null,
                    "a diamond sword in hiddenItems has no place in the hand either " + ItemIndex.ranksFor(sword));
            if (boosted != null) {
                check(ItemIndex.ranksFor(boosted).isEmpty() && rowOf(boosted) == null,
                        "nor does a hidden sword with a bonus of its own become a row of its own " + ItemIndex.ranksFor(boosted));
            }
            ItemStack worn = sword.copy();
            worn.setDamageValue(9);
            check(ItemIndex.ranksFor(worn).isEmpty(), "nor a worn one");
            check(!ItemIndex.ranksFor(new ItemStack(Items.IRON_SWORD)).isEmpty(), "the swords that are not hidden keep their places");
        } catch (Throwable t) {
            BestInPack.LOGGER.error("SMOKE: hidden pieces test", t);
            check(false, "hidden pieces test ran (" + t + ")");
        } finally {
            cfg.hiddenItems = before;
            ItemIndex.ensureBuilt(client.level, client.player);
        }
        check(!ItemIndex.ranksFor(new ItemStack(Items.DIAMOND_SWORD)).isEmpty(), "no longer hidden, the diamond sword is ranked again");
    }

    /** Rows a rounding apart are one line and one place; pieces with the same numbers in another slot or tier are two. */
    private static void edgesNumbers(Minecraft client) {
        try {
            com.bestinpack.index.Table food = ItemIndex.get(Category.FOOD, client.level, client.player);
            int total = food.indexOf("total");
            ItemStack apple = new ItemStack(Items.APPLE);
            com.bestinpack.index.Row a = new com.bestinpack.index.Row(apple, "minecraft:apple", "minecraft", "Minecraft", "A", food.columns.size());
            com.bestinpack.index.Row b = new com.bestinpack.index.Row(apple, "minecraft:apple", "minecraft", "Minecraft", "B", food.columns.size());
            com.bestinpack.index.Row c = new com.bestinpack.index.Row(apple, "minecraft:apple", "minecraft", "Minecraft", "C", food.columns.size());
            a.values[total] = 10;
            b.values[total] = 10.0000005;
            c.values[total] = 10.00001;
            java.util.Comparator<com.bestinpack.index.Row> rank = food.statsComparator(total, true);
            check(a.sameStats(b) && rank.compare(a, b) == 0, "two foods a rounding apart (10 and 10.0000005) are one line and share a place");
            check(!a.sameStats(c) && rank.compare(a, c) != 0, "two foods that differ (10 and 10.00001) are two lines and two places");
            a.values[total] = -0.0;
            b.values[total] = 0.0;
            check(a.sameStats(b) && rank.compare(a, b) == 0, "0 and -0 are one value");
            a.values[total] = 2e302;
            b.values[total] = 3e302;
            check(!a.sameStats(b) && rank.compare(a, b) != 0 && com.bestinpack.index.Row.q(Double.POSITIVE_INFINITY) == Double.POSITIVE_INFINITY,
                    "huge numbers stay themselves (2e302 and 3e302 are two values)");

            com.bestinpack.index.Table weapons = ItemIndex.get(Category.WEAPONS, client.level, client.player);
            int tier = weapons.indexOf("tier"), mining = weapons.indexOf("mining");
            ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
            com.bestinpack.index.Row p = new com.bestinpack.index.Row(pick, "minecraft:iron_pickaxe", "minecraft", "Minecraft", "P", weapons.columns.size());
            com.bestinpack.index.Row q = new com.bestinpack.index.Row(pick, "minecraft:iron_pickaxe", "minecraft", "Minecraft", "Q", weapons.columns.size());
            p.values[mining] = 6;
            q.values[mining] = 6.0000004;
            p.setFacet("Pickaxes");
            q.setFacet("Pickaxes");
            p.texts[tier] = "Iron";
            q.texts[tier] = "Iron";
            p.values[tier] = 2;
            q.values[tier] = 2;
            check(ItemIndex.samePieceForTest(Category.WEAPONS, p, q), "a piece with the numbers, type and tier of a row is that row");
            q.texts[tier] = "Diamond";
            q.values[tier] = 3;
            check(!ItemIndex.samePieceForTest(Category.WEAPONS, p, q), "the same numbers with another tier are another piece");
            q.texts[tier] = "Iron";
            q.values[tier] = 2;
            q.setFacet("Axes", "Weapons");
            check(!ItemIndex.samePieceForTest(Category.WEAPONS, p, q), "the same numbers under another type are another piece");
            int type = weapons.indexOf("type");
            p.setFacet("Weapons");
            q.setFacet("Weapons");
            p.texts[type] = "Sword";
            q.texts[type] = "Weapon";
            check(!ItemIndex.samePieceForTest(Category.WEAPONS, p, q), "a \"Sword\" and a \"Weapon\" with the same numbers are two pieces");
            q.texts[type] = "Sword";
            check(ItemIndex.samePieceForTest(Category.WEAPONS, p, q), "two swords with the same numbers are one");
        } catch (Throwable t) {
            BestInPack.LOGGER.error("SMOKE: numbers test", t);
            check(false, "numbers test ran (" + t + ")");
        }
    }

    /**
     * bestinpack.json with mistakes in it: a null inside hiddenItems costs only itself, an object as openKey is a
     * mistake and not "no key". And the gear button leaves a file alone that was edited while the screen was open.
     */
    private static void edgesConfig(Minecraft client) {
        Path file = Config.path();
        String original = null;
        try {
            original = Files.readString(file);
            String defaultKey = new Config().openKey;
            com.google.gson.JsonObject json = jsonOf(file);
            com.google.gson.JsonArray hidden = new com.google.gson.JsonArray();
            hidden.add("minecraft:barrier");
            hidden.add(com.google.gson.JsonNull.INSTANCE);
            hidden.add("minecraft:bedrock");
            hidden.add(new com.google.gson.JsonArray());
            hidden.add("minecraft:command_block");
            json.add("hiddenItems", hidden);
            json.add("openKey", new com.google.gson.JsonObject());
            Files.writeString(file, json.toString());
            Config c = Config.reload();
            check(c.hiddenItems.equals(List.of("minecraft:barrier", "minecraft:bedrock", "minecraft:command_block")),
                    "a null and a list inside hiddenItems cost only themselves " + c.hiddenItems);
            check(defaultKey.equals(c.openKey), "an object as openKey is a mistake, the key stays the default (" + c.openKey + ")");
            check(c.problems.size() == 2, "both mistakes are named " + c.problems);
            com.google.gson.JsonObject saved = jsonOf(file);
            check(saved.get("hiddenItems").getAsJsonArray().size() == 3 && saved.get("openKey").getAsString().equals(defaultKey),
                    "the file is written back with the good entries kept " + saved.get("hiddenItems"));

            // The gear button: the screen read the file, the file is edited, the button must not write the old one back.
            Files.writeString(file, original);
            BestInPackScreen screen = new BestInPackScreen(null);
            com.google.gson.JsonObject edited = jsonOf(file);
            int x = edited.get("inventoryButtonX").getAsInt() + 7;
            edited.addProperty("inventoryButtonX", x);
            Files.writeString(file, edited.toString());
            screen.prepareConfigFolder();
            check(jsonOf(file).get("inventoryButtonX").getAsInt() == x, "the gear button leaves a settings file alone that was edited while the screen was open");
            Files.delete(file);
            screen.prepareConfigFolder();
            check(Files.exists(file), "the gear button writes the settings file when there is none");
        } catch (Throwable t) {
            BestInPack.LOGGER.error("SMOKE: config edges test", t);
            check(false, "config edges test ran (" + t + ")");
        } finally {
            try {
                if (original != null) Files.writeString(file, original);
            } catch (Exception e) {
                log("could not put bestinpack.json back: " + e);
            }
            Config.reload();
            ItemIndex.ensureBuilt(client.level, client.player);
        }
    }

    /** overrides.json: a mining speed of 0 is a score of 0, a speed below 0 is a mistake, a null in a list costs only itself. */
    private static void edgesOverrides(Minecraft client) {
        Path file = com.bestinpack.config.Overrides.path();
        String original = null;
        try {
            Config.reload();
            ItemIndex.ensureBuilt(client.level, client.player);
            original = Files.exists(file) ? Files.readString(file) : null;
            double stoneMining = cell(client, Category.WEAPONS, Items.STONE_PICKAXE, "mining");
            double goldMining = cell(client, Category.WEAPONS, Items.GOLDEN_PICKAXE, "mining");
            check(cell(client, Category.WEAPONS, Items.WOODEN_PICKAXE, "score") > 0 && stoneMining > 0, "before: pickaxes have a mining speed and a score");
            Files.writeString(file, String.join("\n",
                    "{",
                    "  \"values\": {",
                    "    \"minecraft:wooden_pickaxe\": { \"mining\": 0 },",
                    "    \"minecraft:stone_pickaxe\": { \"mining\": -3 },",
                    "    \"minecraft:iron_pickaxe\": { \"mining\": \"-1000\" },",
                    "    \"minecraft:golden_pickaxe\": { \"mining\": \"x-2\" }",
                    "  },",
                    "  \"top\": {",
                    "    \"weapons\": [\"minecraft:golden_sword\", null, \"minecraft:wooden_axe\"]",
                    "  }",
                    "}"));
            Config.reload();
            com.bestinpack.config.Overrides o = com.bestinpack.config.Overrides.get();
            check(o.problems.size() == 3, "a speed set below 0, one multiplied below 0 and a null in a list are named: " + o.problems);
            ItemIndex.ensureBuilt(client.level, client.player);
            check(near(cell(client, Category.WEAPONS, Items.WOODEN_PICKAXE, "mining"), 0) && near(cell(client, Category.WEAPONS, Items.WOODEN_PICKAXE, "score"), 0),
                    "a mining speed of 0 is a tool score of 0 (" + cell(client, Category.WEAPONS, Items.WOODEN_PICKAXE, "score") + ")");
            check(near(cell(client, Category.WEAPONS, Items.STONE_PICKAXE, "mining"), stoneMining) && near(cell(client, Category.WEAPONS, Items.GOLDEN_PICKAXE, "mining"), goldMining),
                    "the speeds below 0 changed nothing");
            check(near(cell(client, Category.WEAPONS, Items.IRON_PICKAXE, "mining"), 0) && near(cell(client, Category.WEAPONS, Items.IRON_PICKAXE, "score"), 0),
                    "\"-1000\" on a mining speed stops at 0, and so does the score");
            check(rankIn(new ItemStack(Items.WOODEN_PICKAXE), "pickaxes") > rankIn(new ItemStack(Items.STONE_PICKAXE), "pickaxes"),
                    "the pickaxe with a score of 0 ranks below the stone pickaxe");
            check(rankIn(new ItemStack(Items.GOLDEN_SWORD), "weapons") == 1 && rankIn(new ItemStack(Items.WOODEN_AXE), "weapons") == 2,
                    "the ids around a null in \"top\" still lead the ranking");
        } catch (Throwable t) {
            BestInPack.LOGGER.error("SMOKE: overrides edges test", t);
            check(false, "overrides edges test ran (" + t + ")");
        } finally {
            try {
                if (original != null) Files.writeString(file, original);
                else Files.deleteIfExists(file);
            } catch (Exception e) {
                log("could not put overrides.json back: " + e);
            }
            Config.reload();
            ItemIndex.ensureBuilt(client.level, client.player);
        }
    }

    // ------------------------------------------------------------------ smooth: the rankings are made in small steps

    private static boolean smoothDone;
    private static int smoothTick;

    /** Everything the rankings say, as text: every row of every table with its numbers, notes and places. */
    private static List<String> everything() {
        List<String> out = new ArrayList<>();
        for (Category c : Category.values()) {
            for (com.bestinpack.index.Table t : new com.bestinpack.index.Table[]{ItemIndex.table(c), ItemIndex.enchantedTable(c)}) {
                if (t == null) continue;
                List<com.bestinpack.index.Row> rows = t.order("") == null ? t.rows : t.order("");
                for (com.bestinpack.index.Row r : rows) {
                    out.add(c + " " + r.id + " " + r.name + " " + java.util.Arrays.toString(r.values) + " " + java.util.Arrays.toString(r.texts) + " "
                            + new java.util.TreeMap<>(r.ranks) + " " + r.facets + " " + r.with + " " + (r.plain == null ? ItemIndex.ranksFor(r.stack) : ""));
                }
            }
        }
        return out;
    }

    //#if MC >= 1.19.3
    /** What the creative tabs hold, as the very objects: to see whether they were touched. */
    private static List<Object> tabContents() {
        List<Object> out = new ArrayList<>();
        for (net.minecraft.world.item.CreativeModeTab tab : net.minecraft.world.item.CreativeModeTabs.allTabs()) {
            out.add(tab.getDisplayItems());
            if (tab.getType() == net.minecraft.world.item.CreativeModeTab.Type.CATEGORY) out.add(tab.getSearchTabDisplayItems());
        }
        return out;
    }
    //#endif

    /**
     * The rankings are made in small steps while the game goes on: the result is the same as in one go, the old ones
     * stay in use meanwhile, the creative tabs are not touched, and the icons of a list come in over a few frames.
     */
    private static void smooth(Minecraft client) {
        smoothTick++;
        try {
            if (smoothTick == 1) {
                Screens.set(null);
                ItemIndex.rebuild(client.level, client.player);
                List<String> atOnce = everything();
                //#if MC >= 1.19.3
                List<Object> tabsBefore = tabContents();
                //#endif
                int versionBefore = ItemIndex.version(), looks = 0, gaps = 0;
                ItemIndex.markDirty();
                while (ItemIndex.version() == versionBefore && looks < 100_000) {
                    ItemIndex.tick(client.level, client.player, 1, true);
                    if (ItemIndex.ranksFor(Items.DIAMOND_SWORD).isEmpty() || ItemIndex.table(Category.FOOD) == null) gaps++;
                    looks++;
                }
                check(ItemIndex.isBuilt() && ItemIndex.lastSlices > 5, "made again a millisecond at a time: " + ItemIndex.lastSlices + " parts, "
                        + ItemIndex.lastBuildMillis() + " ms together, the longest step " + String.format(java.util.Locale.ROOT, "%.1f", ItemIndex.lastLongestStep) + " ms");
                check(gaps == 0, "the last rankings stay in use until the new ones are finished (" + looks + " looks, " + gaps + " without a rank)");
                List<String> inParts = everything();
                int differ = Math.abs(atOnce.size() - inParts.size());
                String example = "";
                for (int i = 0; i < Math.min(atOnce.size(), inParts.size()); i++) {
                    if (!atOnce.get(i).equals(inParts.get(i))) {
                        if (example.isEmpty()) example = ": " + atOnce.get(i) + " <> " + inParts.get(i);
                        differ++;
                    }
                }
                check(differ == 0 && atOnce.size() > 100, "in parts or at once, the rankings are the same (" + atOnce.size() + " rows, " + differ + " differ" + example + ")");
                //#if MC >= 1.19.3
                List<Object> tabsAfter = tabContents();
                boolean same = tabsBefore.size() == tabsAfter.size();
                for (int i = 0; same && i < tabsBefore.size(); i++) same = tabsBefore.get(i) == tabsAfter.get(i);
                check(same, "the creative tabs hold what they held before (" + tabsBefore.size() + " lists)");
                //#endif
                check(ItemIndex.fmt(12.5, 1).equals("12.5") && ItemIndex.fmt(3, 1).equals("3") && ItemIndex.fmt(1.25, 1).equals("1.3") && ItemIndex.fmt(0.04, 1).equals("0")
                        && ItemIndex.fmt(1.600000023841858, 2).equals("1.6") && ItemIndex.fmt(100, 1).equals("100") && ItemIndex.fmt(-2.55, 1).equals("-2.6")
                        && ItemIndex.fmt(Double.POSITIVE_INFINITY, 1).equals("∞") && ItemIndex.fmtCompact(999_950, 0).equals("1M") && ItemIndex.fmtCompact(874_800, 1).equals("874.8k"),
                        "numbers are written as before (12.5, 3, 1.3, 0, 1.6, 100, -2.6, ∞, 1M, 874.8k)");
                Screens.set(new BestInPackScreen(null));
            }
            if (smoothTick == 20 && Screens.current() instanceof BestInPackScreen s) {
                s.selectCategoryForTest(Category.WEAPONS);
                s.dragScrollbarForTest(0.5);
                // The list is made anew behind the screen: it stays where it is.
                double before = s.scrollForTest();
                int rows = s.visibleRowCountForTest();
                ItemIndex.rebuild(client.level, client.player);
                s.tick();
                check(s.scrollForTest() == before && s.visibleRowCountForTest() == rows, "new rankings behind an open screen: the list stays where it is (" + before + ", " + rows + " rows)");
            }
            if (smoothTick == 80) {
                boolean open = Screens.current() instanceof BestInPackScreen;
                check(open && ((BestInPackScreen) Screens.current()).iconsWaitingForTest() == 0, "every icon on screen is drawn"
                        + (open ? " (" + ((BestInPackScreen) Screens.current()).iconsWaitingForTest() + " still waiting)" : " (no screen)"));
                Screens.set(null);
                // Opened before there are any rankings, over an item: the screen says how far they are, then jumps to it.
                ItemIndex.clear();
                BestInPackScreen early = BestInPackScreen.openAt(null, new ItemStack(Items.DIAMOND_CHESTPLATE));
                Screens.set(early);
                check(!early.listForTest(), "without rankings the screen has no list yet");
                smoothMark = smoothTick;
            }
            if (smoothMark > 0 && smoothTick > smoothMark) {
                boolean there = Screens.current() instanceof BestInPackScreen s && s.listForTest();
                if (smoothTick == smoothMark + 2 && !there) shot(client, "smoke_ranking");
                if (!there && smoothTick < smoothMark + 1200) return;
                List<String> rows = there ? ((BestInPackScreen) Screens.current()).firstNamesForTest(40) : List.of();
                check(there && ItemIndex.isBuilt() && rows.stream().anyMatch(r -> r.startsWith("Diamond Chestplate")),
                        "the list came " + (smoothTick - smoothMark) + " ticks later, at the item the screen was opened over");
                Screens.set(null);
                smoothDone = true;
                ticks = 0;
            }
        } catch (Throwable t) {
            BestInPack.LOGGER.error("SMOKE: smooth test", t);
            check(false, "smooth test ran (" + t + ")");
            Screens.set(null);
            smoothDone = true;
            ticks = 0;
        }
    }

    private static int smoothMark;

    // ------------------------------------------------------------------ the switch for enchantments

    private static boolean enchantedDone;
    private static int enchantedTick;
    private static volatile String serverSays;

    /** The game's own numbers for an enchanted sword and an enchanted chestplate, asked on the server's thread. */
    private static void askServer(Minecraft client, ItemStack sword, float damage, ItemStack chestplate) {
        var server = client.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            try {
                var player = server.getPlayerList().getPlayers().get(0);
                //#if MC >= 1.21
                net.minecraft.server.level.ServerLevel level = server.overworld();
                float hit = net.minecraft.world.item.enchantment.EnchantmentHelper.modifyDamage(level, sword, player, player.damageSources().playerAttack(player), damage);
                ItemStack worn = player.getItemBySlot(EquipmentSlot.CHEST);
                player.setItemSlot(EquipmentSlot.CHEST, chestplate.copy());
                float points = net.minecraft.world.item.enchantment.EnchantmentHelper.getDamageProtection(level, player, player.damageSources().mobAttack(player));
                player.setItemSlot(EquipmentSlot.CHEST, worn);
                //#else
                //#if MC >= 1.20.5
                //$$ float hit = damage + net.minecraft.world.item.enchantment.EnchantmentHelper.getDamageBonus(sword, (net.minecraft.world.entity.EntityType<?>) null);
                //#else
                //$$ float hit = damage + net.minecraft.world.item.enchantment.EnchantmentHelper.getDamageBonus(sword, net.minecraft.world.entity.MobType.UNDEFINED);
                //#endif
                //#if MC >= 1.19.4
                //$$ var attack = player.damageSources().mobAttack(player);
                //#else
                //$$ var attack = net.minecraft.world.damagesource.DamageSource.mobAttack(player);
                //#endif
                //$$ float points = net.minecraft.world.item.enchantment.EnchantmentHelper.getDamageProtection(List.of(chestplate), attack);
                //#endif
                serverSays = hit + " " + points;
            } catch (Throwable t) {
                BestInPack.LOGGER.error("SMOKE: asking the server about enchantments", t);
                serverSays = "error " + t;
            }
        });
    }

    /** With the switch on, weapons, armor and tools have the numbers of the game with the best enchantments on them. */
    private static void enchanted(Minecraft client) {
        enchantedTick++;
        try {
            if (enchantedTick == 1) {
                ItemIndex.ensureBuilt(client.level, client.player);
                com.bestinpack.index.Table weapons = ItemIndex.enchantedTable(Category.WEAPONS), armor = ItemIndex.enchantedTable(Category.ARMOR);
                check(weapons != null && armor != null && ItemIndex.enchantedTable(Category.FOOD) == null, "armor and weapons have a table with enchantments, food has none");
                check(weapons.rows.size() == ItemIndex.table(Category.WEAPONS).rows.size() && armor.rows.size() == ItemIndex.table(Category.ARMOR).rows.size(),
                        "with the same items in it (" + weapons.rows.size() + " weapons and tools, " + armor.rows.size() + " pieces of armor)");
                com.bestinpack.index.Row sword = ItemIndex.enchanted(Category.WEAPONS, tableRow(client, Category.WEAPONS, Items.DIAMOND_SWORD));
                com.bestinpack.index.Row pickaxe = ItemIndex.enchanted(Category.WEAPONS, tableRow(client, Category.WEAPONS, Items.DIAMOND_PICKAXE));
                com.bestinpack.index.Row stick = ItemIndex.enchanted(Category.WEAPONS, tableRow(client, Category.WEAPONS, Items.SHEARS));
                com.bestinpack.index.Row chestplate = ItemIndex.enchanted(Category.ARMOR, tableRow(client, Category.ARMOR, Items.DIAMOND_CHESTPLATE));
                int dmg = weapons.indexOf("damage"), dps = weapons.indexOf("dps"), speed = weapons.indexOf("speed"), mining = weapons.indexOf("mining"), score = weapons.indexOf("score");
                int blocks = armor.indexOf("blocks"), points = armor.indexOf("armor");
                log("enchanted: Diamond Sword " + sword.before[dmg] + " -> " + sword.value(dmg) + " damage, " + sword.before[dps] + " -> " + sword.value(dps) + " DPS (" + sword.with + "); Diamond Pickaxe "
                        + pickaxe.before[mining] + " -> " + pickaxe.value(mining) + " (" + pickaxe.with + "); Diamond Chestplate " + chestplate.before[blocks] + " -> " + chestplate.value(blocks)
                        + " % (" + chestplate.with + "); Shears \"" + (stick == null ? "no row" : stick.with) + "\"");
                check(near(sword.before[dmg], 7) && sword.value(dmg) >= 10 - 1e-6 && sword.with.contains("Sharpness V") && near(sword.value(dps), sword.value(dmg) * sword.value(speed)),
                        "a diamond sword hits for " + sword.value(dmg) + " instead of 7 with " + sword.with + ", and the DPS follows");
                check(near(pickaxe.before[mining], 8) && pickaxe.value(mining) >= 34 - 1e-6 && pickaxe.value(score) > pickaxe.before[score] * 2, "a diamond pickaxe mines at " + pickaxe.value(mining)
                        + " instead of 8 with " + pickaxe.with + ", and the score follows");
                check(near(chestplate.before[blocks], 16) && chestplate.value(blocks) >= 29.44 - 1e-6 && near(chestplate.value(points), chestplate.before[points]) && chestplate.with.contains("Protection IV"),
                        "a diamond chestplate blocks " + chestplate.value(blocks) + " % instead of 16 % with " + chestplate.with);
                boolean sorted = true, dressed = true;
                for (int i = 1; i < armor.order("").size(); i++) if (armor.order("").get(i - 1).value(blocks) < armor.order("").get(i).value(blocks) - 1e-9) sorted = false;
                for (com.bestinpack.index.Row r : weapons.rows) if (!r.with.isEmpty() && !r.stack.isEnchanted()) dressed = false;
                check(sorted, "the armor is ranked by what it blocks");
                check(dressed, "every piece that counts enchantments wears them (their names are in its tooltip)");
                askServer(client, sword.stack.copy(), 7f, chestplate.stack.copy());
                enchantedHit = sword.value(dmg);
                enchantedBlocks = chestplate.value(blocks);
                enchantedScreen = new BestInPackScreen(null);
                Screens.set(enchantedScreen);
                enchantedScreen.selectCategoryForTest(Category.WEAPONS);
                enchantedScreen.selectFacetForTest("Weapons");
                enchantedScreen.resetSortForTest();
                enchantedScreen.setSearchForTest("diamond sword @minecraft");
                check("7".equals(enchantedScreen.cellForTest(0, "damage")) && !enchantedScreen.enchantedForTest(), "the switch is off at first: damage " + enchantedScreen.cellForTest(0, "damage"));
                check(enchantedScreen.clickOptionForTest("enchanted") && enchantedScreen.enchantedForTest(), "a click in the menu turns the switch on");
                enchantedScreen.setSearchForTest("diamond sword @minecraft");
                check(ItemIndex.fmtCompact(enchantedHit, 1).equals(enchantedScreen.cellForTest(0, "damage")), "and the list shows the damage with enchantments: " + enchantedScreen.cellForTest(0, "damage"));
                enchantedScreen.setSearchForTest("");
            }
            if (enchantedTick == 30) {
                shot(client, "smoke_enchanted_weapons");
                enchantedScreen.selectCategoryForTest(Category.ARMOR);
                check("blocks".equals(enchantedScreen.sortedByForTest()), "with the switch on, the armor tab opens sorted by what a piece blocks (sorted by " + enchantedScreen.sortedByForTest() + ")");
                enchantedScreen.setSearchForTest("diamond chestplate @minecraft");
                check(ItemIndex.fmtCompact(enchantedBlocks, 1).equals(enchantedScreen.cellForTest(0, "blocks")), "the armor tab has a column for what a piece blocks: " + enchantedScreen.cellForTest(0, "blocks"));
                enchantedScreen.setSearchForTest("");
                double[] cell = enchantedScreen.rowCenterForTest(2, "blocks");
                if (cell != null) hover(client, cell[0], cell[1]);
            }
            if (enchantedTick == 40) fixHover(client);
            if (enchantedTick == 70) {
                shot(client, "smoke_enchanted_armor");
                int rows = enchantedScreen.visibleRowCountForTest();
                enchantedScreen.setHaveForTest(true);
                enchantedScreen.setHaveForTest(false);
                check(enchantedScreen.visibleRowCountForTest() == rows, "\"Only items I have\" works with the switch on");
                enchantedScreen.selectCategoryForTest(Category.FOOD);
                check(!enchantedScreen.enchantedForTest() && !enchantedScreen.clickOptionForTest("enchanted") && enchantedScreen.visibleRowCountForTest() > 0, "the food tab has no such switch");
                enchantedScreen.selectCategoryForTest(Category.ARMOR);
                check(enchantedScreen.clickOptionForTest("enchanted") && !enchantedScreen.enchantedForTest() && enchantedScreen.cellForTest(0, "blocks") == null, "a second click turns it off");
                check("armor".equals(enchantedScreen.sortedByForTest()), "and the armor is ranked by its armor points again (sorted by " + enchantedScreen.sortedByForTest() + ")");
                Screens.set(null);
            }
            if (enchantedTick >= 70 && (serverSays != null || enchantedTick > 400)) {
                log("the server says: hit and protection points " + serverSays);
                String[] says = serverSays == null ? new String[0] : serverSays.split(" ");
                boolean fine = says.length == 2 && !says[0].equals("error");
                check(fine && near(Double.parseDouble(says[0]), enchantedHit), "the game itself gives the same damage for the enchanted sword (" + serverSays + ")");
                double blocks = fine ? (1 - (1 - 4 / 25.0) * (1 - Math.min(20, Double.parseDouble(says[1])) / 25)) * 100 : -1;
                check(fine && near(blocks, enchantedBlocks), "and the same protection for the chestplate (" + blocks + " %)");
                enchantedDone = true;
                ticks = 0;
            }
        } catch (Throwable t) {
            BestInPack.LOGGER.error("SMOKE: enchantments test", t);
            check(false, "enchantments test ran (" + t + ")");
            Screens.set(null);
            enchantedDone = true;
            ticks = 0;
        }
    }

    private static BestInPackScreen enchantedScreen;
    private static double enchantedHit, enchantedBlocks;

    // ------------------------------------------------------------------ the row above the table, and the menu under "Options"

    private static boolean menuDone;
    private static int menuTick;
    private static BestInPackScreen menuScreen;

    private static void clickAt(BestInPackScreen screen, double[] at) {
        screen.clickForTest(at[0], at[1], InputConstants.MOUSE_BUTTON_LEFT);
    }

    /** Presses keys one after the other in the open screen. */
    private static void keys(int... all) {
        for (int key : all) menuScreen.keyForTest(key);
    }

    /** Tabs, types and search box are in line with the table; the menu opens, switches, leads on and back, and closes. */
    private static void menu(Minecraft client) {
        menuTick++;
        try {
            if (menuTick == 1) {
                menuScreen = new BestInPackScreen(null);
                Screens.set(menuScreen);
                StringBuilder wrong = new StringBuilder(), narrow = new StringBuilder();
                for (Category c : Category.values()) {
                    menuScreen.selectCategoryForTest(c);
                    menuScreen.selectFacetForTest(null);
                    for (boolean all : new boolean[]{true, false}) {
                        menuScreen.setDetailsForTest(all);
                        String s = menuScreen.layoutForTest();
                        if (!s.isEmpty()) wrong.append(c.id).append(all ? " with all columns: " : ": ").append(s);
                    }
                    if (!menuScreen.columnsFitForTest()) narrow.append(c.id).append(' ');
                }
                log("window " + menuScreen.width + "x" + menuScreen.height + ", " + menuScreen.fullRowsForTest() + " whole rows, names " + menuScreen.columnWidthForTest("name") + " wide");
                check(wrong.length() == 0, "tabs, types, search box, \"Options\" and the table are in line " + wrong);
                check(narrow.length() == 0 || menuScreen.width < 420, "the usual columns of a tab fit without scrolling sideways " + narrow);

                StringBuilder types = new StringBuilder();
                for (Category c : new Category[]{Category.ARMOR, Category.WEAPONS}) {
                    menuScreen.selectCategoryForTest(c);
                    int all = menuScreen.visibleRowCountForTest();
                    for (String f : ItemIndex.table(c).facets()) {
                        clickAt(menuScreen, menuScreen.chipCenterForTest(f));
                        int some = menuScreen.visibleRowCountForTest();
                        if (!f.equals(menuScreen.facetForTest()) || some == 0 || some >= all) types.append(f).append(": ").append(some).append(" of ").append(all).append("; ");
                    }
                    clickAt(menuScreen, menuScreen.chipCenterForTest(null));
                    if (menuScreen.facetForTest() != null || menuScreen.visibleRowCountForTest() != all) types.append("All: ").append(menuScreen.visibleRowCountForTest()).append(" of ").append(all).append("; ");
                }
                check(types.length() == 0, "a click on the picture of a type shows that type, \"All\" shows everything " + types);
                menuScreen.selectCategoryForTest(Category.FUEL);
                check(menuScreen.chipCenterForTest(null) == null && menuScreen.chipCenterForTest("Axes") == null, "a tab without types has no such buttons");

                // what is in the menu
                double[] options = menuScreen.widgetCenterForTest("options");
                clickAt(menuScreen, options);
                check(menuScreen.menuForTest().equals("MENU") && menuScreen.menuCenterForTest("have") != null && menuScreen.menuCenterForTest("details") != null && menuScreen.menuCenterForTest("controls") != null
                        && menuScreen.menuCenterForTest("enchanted") == null && menuScreen.menuCenterForTest("chosen") == null, "\"Options\" opens the menu; for fuel it has no enchantments");
                clickAt(menuScreen, options);
                check(menuScreen.menuForTest().isEmpty(), "and closes it");
                menuScreen.selectCategoryForTest(Category.ARMOR);
                int all = menuScreen.visibleRowCountForTest();
                clickAt(menuScreen, options);
                check(menuScreen.menuCenterForTest("enchanted") != null && menuScreen.menuCenterForTest("chosen") == null, "for armor it has a switch for enchantments, and their list only when that is on");
                menuScreen.clickMenuForTest("have");
                int mine = menuScreen.visibleRowCountForTest();
                check(menuScreen.menuForTest().equals("MENU") && menuScreen.haveForTest() && mine > 0 && mine < all, "\"Only items I have\": " + mine + " of " + all + " lines, the menu stays open");
                // beside the menu: a line of the table, another tab, Done, the gear
                double[] row = menuScreen.rowCenterForTest(0, "name");
                clickAt(menuScreen, row);
                check(menuScreen.menuForTest().isEmpty() && Screens.current() == menuScreen, "a click on the table only closes the menu");
                clickAt(menuScreen, options);
                menuScreen.clickForTest(menuScreen.width / 2.0, menuScreen.height - 16, InputConstants.MOUSE_BUTTON_LEFT);
                check(menuScreen.menuForTest().isEmpty() && Screens.current() == menuScreen, "so does one on Done");
                clickAt(menuScreen, options);
                menuScreen.clickForTest(menuScreen.width / 8.0, 32, InputConstants.MOUSE_BUTTON_LEFT);
                check(menuScreen.menuForTest().isEmpty() && menuScreen.visibleRowCountForTest() == mine, "and one on another tab");
            }
            if (menuTick == 10) {
                shot(client, "smoke_have");
                check(menuScreen.clickOptionForTest("have") && !menuScreen.haveForTest(), "a second click shows everything again");
                menuScreen.selectCategoryForTest(Category.WEAPONS);
                double[] options = menuScreen.widgetCenterForTest("options");
                clickAt(menuScreen, options);
                menuScreen.clickMenuForTest("enchanted");
                StringBuilder on = new StringBuilder();
                for (ItemIndex.EnchantmentEntry e : ItemIndex.enchantments(Category.WEAPONS)) if (e.level() > 0) on.append(on.length() == 0 ? "" : ", ").append(e.name()).append(' ').append(e.levelText(e.level()));
                check(menuScreen.enchantedForTest() && menuScreen.menuCenterForTest("chosen") != null, "with the switch on, the menu says which enchantments count: " + menuScreen.chosenForTest());
                check(on.toString().startsWith(String.valueOf(menuScreen.chosenForTest()).replaceAll(" \\+\\d+$|…$", "")), "and says it right (" + on + ")");
                double before = menuScreen.scrollForTest();
                double[] row = menuScreen.rowCenterForTest(4, "name");
                menuScreen.wheelForTest(row[0], row[1], -1);
                check(menuScreen.scrollForTest() == before && menuScreen.menuForTest().equals("MENU"), "the wheel does not move the table under the menu");
            }
            if (menuTick == 20) {
                shot(client, "smoke_menu");
                double[] c = menuScreen.menuCenterForTest("enchanted");
                hover(client, c[0] - 60, c[1]);   // the tooltip comes up over the pictures of the menu
            }
            if (menuTick == 30) fixHover(client);
            if (menuTick == 55) {
                shot(client, "smoke_menu_tooltip");
                menuScreen.clickMenuForTest("controls");
                List<String> lines = menuScreen.controlsForTest();
                log("the controls: " + lines);
                check(menuScreen.menuForTest().equals("CONTROLS") && lines.size() >= 7 && lines.stream().noneMatch(l -> l.startsWith("TOO WIDE") || l.contains("§")) && lines.get(0).equals("Click header: sort"),
                        "the controls are listed in " + lines.size() + " lines");
                String open = Keys.name(BestInPackClient.openKey).getString();
                check(open.length() != 1 || open.equals("B") && lines.stream().anyMatch(l -> l.startsWith("B over an item")), "the open key is written like on the keyboard: " + open);
                int[] b = menuScreen.menuBoundsForTest();
                check(b[0] >= 0 && b[1] >= 0 && b[0] + b[2] <= menuScreen.width && b[1] + b[3] <= menuScreen.height, "inside the window: " + b[2] + " by " + b[3] + " at " + b[0] + "," + b[1]);
            }
            if (menuTick == 65) {
                shot(client, "smoke_controls");
                menuScreen.clickMenuForTest("back");
                check(menuScreen.menuForTest().equals("MENU"), "the head of the page leads back to the menu");
                keys(InputConstants.KEY_ESCAPE);
                check(menuScreen.menuForTest().isEmpty() && Screens.current() == menuScreen, "Esc closes the menu, not the screen");

                // the same with keys: have, details, the switch, its list, the controls
                clickAt(menuScreen, menuScreen.widgetCenterForTest("options"));
                boolean wide = menuScreen.detailsForTest();
                keys(InputConstants.KEY_DOWN, InputConstants.KEY_DOWN, InputConstants.KEY_RETURN);
                check(menuScreen.detailsForTest() != wide && menuScreen.menuSelectedForTest() == 1, "Down, Down, Enter: all columns");
                keys(InputConstants.KEY_SPACE, InputConstants.KEY_DOWN, InputConstants.KEY_DOWN, InputConstants.KEY_RIGHT);
                check(menuScreen.detailsForTest() == wide && menuScreen.enchantmentsOpenForTest(), "Space, Down, Down, Right: the usual columns, then the list of enchantments");
                String first = menuScreen.enchantmentsForTest().get(0).id();
                int top = menuScreen.enchantmentsForTest().get(0).level();
                keys(InputConstants.KEY_DOWN, InputConstants.KEY_RETURN);
                boolean off = menuScreen.enchantmentsForTest().get(0).level() == 0;
                keys(InputConstants.KEY_RETURN, InputConstants.KEY_LEFT);
                int lower = menuScreen.enchantmentsForTest().get(0).level();
                keys(InputConstants.KEY_RIGHT);
                check(off && lower == top - 1 && menuScreen.enchantmentsForTest().get(0).level() == top && Config.get().enchantment(first) == null, "there Enter ticks and unticks " + first + ", Left and Right change its level (" + top + ", " + lower + ")");
                int last = menuScreen.enchantmentsForTest().size();
                keys(InputConstants.KEY_LEFT, InputConstants.KEY_UP);
                boolean onReset = menuScreen.menuSelectedForTest() == last && Config.get().enchantment(first) == top - 1;
                keys(InputConstants.KEY_RETURN);
                check(onReset && Config.get().enchantments.isEmpty() && menuScreen.menuCenterForTest("reset") == null && menuScreen.enchantmentsOpenForTest() && menuScreen.menuSelectedForTest() == -1,
                        "Up from the first one leads to Reset, and Enter presses it");
                keys(InputConstants.KEY_ESCAPE);
                check(menuScreen.menuForTest().equals("MENU"), "Esc goes back to the menu first");
                keys(InputConstants.KEY_UP, InputConstants.KEY_RETURN);
                check(menuScreen.menuForTest().equals("CONTROLS"), "Up goes to the last line: the controls");
                keys(InputConstants.KEY_LEFT);
                check(menuScreen.menuForTest().equals("MENU"), "Left goes back");
                keys(InputConstants.KEY_ESCAPE);
                menuScreen.clickOptionForTest("enchanted");
                double[] c = menuScreen.chipCenterForTest("Pickaxes");
                clickAt(menuScreen, menuScreen.chipCenterForTest("Axes"));
                hover(client, c[0], c[1]);
            }
            if (menuTick == 75) fixHover(client);
            if (menuTick >= 100) {
                shot(client, "smoke_types");
                clickAt(menuScreen, menuScreen.chipCenterForTest(null));
                check(!menuScreen.enchantedForTest() && !menuScreen.detailsForTest() && !menuScreen.haveForTest(), "everything is switched off again");
                Screens.set(null);
                menuDone = true;
                ticks = 0;
            }
        } catch (Throwable t) {
            BestInPack.LOGGER.error("SMOKE: test of the menu", t);
            check(false, "the test of the menu ran (" + t + ")");
            Screens.set(null);
            menuDone = true;
            ticks = 0;
        }
    }

    // ------------------------------------------------------------------ the list of enchantments

    private static boolean choiceDone;
    private static int choiceTick;
    private static volatile String serverSaysChoice;
    private static String choiceFile;
    private static BestInPackScreen choiceScreen;
    private static double smiteHit, sharpHit, protectionBlocks;

    /** The game's own numbers for an enchantment that only works sometimes, and for levels it does not have. */
    private static void askServerAboutChoice(Minecraft client, ItemStack smite, ItemStack sharp, ItemStack chestplate) {
        var server = client.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            try {
                var player = server.getPlayerList().getPlayers().get(0);
                //#if MC >= 1.21
                net.minecraft.server.level.ServerLevel level = server.overworld();
                //#if MC >= 26.2
                //$$ var zombie = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                //#elif MC >= 1.21.2
                //$$ var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                //#else
                var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
                //#endif
                var attack = player.damageSources().playerAttack(player);
                float a = net.minecraft.world.item.enchantment.EnchantmentHelper.modifyDamage(level, smite, zombie, attack, 7f);
                float b = net.minecraft.world.item.enchantment.EnchantmentHelper.modifyDamage(level, sharp, player, attack, 7f);
                ItemStack worn = player.getItemBySlot(EquipmentSlot.CHEST);
                player.setItemSlot(EquipmentSlot.CHEST, chestplate.copy());
                float c = net.minecraft.world.item.enchantment.EnchantmentHelper.getDamageProtection(level, player, player.damageSources().mobAttack(player));
                player.setItemSlot(EquipmentSlot.CHEST, worn);
                //#else
                //#if MC >= 1.20.5
                //$$ float a = 7 + net.minecraft.world.item.enchantment.EnchantmentHelper.getDamageBonus(smite, net.minecraft.world.entity.EntityType.ZOMBIE);
                //$$ float b = 7 + net.minecraft.world.item.enchantment.EnchantmentHelper.getDamageBonus(sharp, net.minecraft.world.entity.EntityType.PIG);
                //#else
                //$$ float a = 7 + net.minecraft.world.item.enchantment.EnchantmentHelper.getDamageBonus(smite, net.minecraft.world.entity.MobType.UNDEAD);
                //$$ float b = 7 + net.minecraft.world.item.enchantment.EnchantmentHelper.getDamageBonus(sharp, net.minecraft.world.entity.MobType.UNDEFINED);
                //#endif
                //#if MC >= 1.19.4
                //$$ var plain = player.damageSources().mobAttack(player);
                //#else
                //$$ var plain = net.minecraft.world.damagesource.DamageSource.mobAttack(player);
                //#endif
                //$$ float c = net.minecraft.world.item.enchantment.EnchantmentHelper.getDamageProtection(List.of(chestplate), plain);
                //#endif
                serverSaysChoice = a + " " + b + " " + c;
            } catch (Throwable t) {
                BestInPack.LOGGER.error("SMOKE: asking the server about the chosen enchantments", t);
                serverSaysChoice = "error " + t;
            }
        });
    }

    private static ItemIndex.EnchantmentEntry listed(String id) {
        for (ItemIndex.EnchantmentEntry e : choiceScreen.enchantmentsForTest()) if (e.id().equals(id)) return e;
        return null;
    }

    /** The damage or the blocked part of a piece as the screen shows it now. */
    private static String shown(String item, String column) {
        choiceScreen.setSearchForTest(item + " @minecraft");
        String s = choiceScreen.cellForTest(0, column);
        choiceScreen.setSearchForTest("");
        return s;
    }

    private static com.bestinpack.index.Row dressed(Minecraft client, Category c, net.minecraft.world.item.Item item) {
        return ItemIndex.enchanted(c, tableRow(client, c, item));
    }

    private static String savedEnchantments() throws java.io.IOException {
        return String.valueOf(jsonOf(Config.path()).get("enchantments"));
    }

    /**
     * The list of enchantments in the menu: what is ticked and set there is what the pieces get, the numbers are the game's
     * own, and the choice is kept in the config file.
     */
    private static void choice(Minecraft client) {
        choiceTick++;
        if (styleTick > 0) {
            choiceStyles(client);
            return;
        }
        try {
            int dmg = ItemIndex.enchantedTable(Category.WEAPONS).indexOf("damage"), blocks = ItemIndex.enchantedTable(Category.ARMOR).indexOf("blocks");
            if (choiceTick == 1) {
                choiceFile = Files.readString(Config.path());
                choiceScreen = new BestInPackScreen(null);
                Screens.set(choiceScreen);
                choiceScreen.selectCategoryForTest(Category.WEAPONS);
                choiceScreen.selectFacetForTest(null);
                check(Config.get().enchantments.isEmpty() && savedEnchantments().equals("{}"), "nothing is set for the enchantments at first " + savedEnchantments());
                check(!choiceScreen.enchantedForTest() && choiceScreen.openEnchantmentsForTest() && choiceScreen.enchantedForTest(), "the line under the switch leads to the list");
                StringBuilder all = new StringBuilder();
                for (ItemIndex.EnchantmentEntry e : choiceScreen.enchantmentsForTest()) all.append(e.name()).append(' ').append(e.level()).append('/').append(e.top()).append(e.always() ? "" : " (sometimes)").append(", ");
                log("the list for weapons and tools: " + all);
                ItemIndex.EnchantmentEntry sharpness = listed("minecraft:sharpness"), smite = listed("minecraft:smite"), efficiency = listed("minecraft:efficiency");
                check(sharpness != null && sharpness.always() && sharpness.top() == 5 && sharpness.level() == 5 && efficiency != null && efficiency.level() == 5
                        && smite != null && !smite.always() && smite.top() == 5 && smite.level() == 0, "Sharpness and Efficiency are ticked at level V, Smite is not ticked");
                check(listed("minecraft:protection") == null && listed("minecraft:power") == null && listed("minecraft:unbreaking") == null, "what changes no number of the tab is not listed");
                check(choiceScreen.enchantmentsForTest().get(0).always(), "those that always work come first");
                check(choiceScreen.enchantmentCenterForTest("minecraft:sharpness", "plus") != null && choiceScreen.enchantmentCenterForTest("minecraft:smite", "plus") == null
                        && choiceScreen.menuCenterForTest("reset") == null, "only what is ticked has a level to change, and there is nothing to reset yet");
            }
            if (choiceTick == 10) {
                shot(client, "smoke_enchantments_list");
                check(choiceScreen.clickEnchantmentForTest("minecraft:smite", "box"), "a click on the box of Smite is one in the list");
                check(choiceScreen.enchantmentsOpenForTest() && listed("minecraft:smite").level() == 5 && choiceScreen.enchantmentCenterForTest("minecraft:smite", "plus") != null && choiceScreen.menuCenterForTest("reset") != null,
                        "it is ticked at its highest level, which can be changed now, and Reset is there");
            }
            if (choiceTick == 40) {   // no ensureBuilt: the new numbers have to come by themselves
                check("19.5".equals(shown("diamond sword", "damage")), "the list shows what a sword does to undead with Smite: " + shown("diamond sword", "damage"));
                com.bestinpack.index.Row sword = dressed(client, Category.WEAPONS, Items.DIAMOND_SWORD);
                smiteHit = sword.value(dmg);
                check(sword.with.contains("Smite V") && !sword.with.contains("Sharpness") && sword.only.equals("Smite"), "with Smite in place of Sharpness (\"" + sword.with + "\"), only when \"" + sword.only + "\" works");
                ItemStack smite = sword.stack.copy();
                shot(client, "smoke_enchantments_smite");
                choiceScreen.clickEnchantmentForTest("minecraft:smite", "box");
                check(listed("minecraft:smite").level() == 0 && Config.get().enchantments.isEmpty(), "a second click unticks it, and nothing is set any more");
                for (int i = 0; i < 2; i++) choiceScreen.clickEnchantmentForTest("minecraft:sharpness", "minus");
                ItemIndex.ensureBuilt(client.level, client.player);
                check(near(dressed(client, Category.WEAPONS, Items.DIAMOND_SWORD).value(dmg), 9) && dressed(client, Category.WEAPONS, Items.DIAMOND_SWORD).with.contains("Sharpness III"),
                        "two levels down: a sword with Sharpness III hits for " + dressed(client, Category.WEAPONS, Items.DIAMOND_SWORD).value(dmg));
                for (int i = 0; i < 4; i++) choiceScreen.clickEnchantmentForTest("minecraft:sharpness", "plus");
                ItemIndex.ensureBuilt(client.level, client.player);
                sword = dressed(client, Category.WEAPONS, Items.DIAMOND_SWORD);
                sharpHit = sword.value(dmg);
                check(near(sharpHit, 11) && sword.with.contains("Sharpness VII"), "four up, past the highest of the game: " + sword.with + " hits for " + sharpHit);
                check(near(dressed(client, Category.WEAPONS, Items.DIAMOND_PICKAXE).value(ItemIndex.enchantedTable(Category.WEAPONS).indexOf("mining")), 34), "Efficiency is what it was");
                ItemStack sharp = sword.stack.copy();
                check(savedEnchantments().equals("{}"), "the file is written when the menu is closed, not with every click");
                choiceScreen.selectCategoryForTest(Category.ARMOR);
                check(!choiceScreen.enchantmentsOpenForTest() && savedEnchantments().equals("{\"minecraft:sharpness\":7}"), "another tab closes the menu, and what was set is in the file: " + savedEnchantments());
                check(choiceScreen.openEnchantmentsForTest(), "the armor tab has a list of its own");
                check(listed("minecraft:protection") != null && listed("minecraft:protection").level() == 4 && listed("minecraft:sharpness") == null, "with Protection ticked at level IV");
                boolean always = true;
                for (ItemIndex.EnchantmentEntry e : choiceScreen.enchantmentsForTest()) always &= e.always();
                check(always && listed("minecraft:fire_protection") == null && listed("minecraft:blast_protection") == null && listed("minecraft:projectile_protection") == null
                        && listed("minecraft:feather_falling") == null, "without those that only protect from some hits (" + choiceScreen.enchantmentsForTest().size() + " in the list)");
                for (int i = 0; i < 2; i++) choiceScreen.clickEnchantmentForTest("minecraft:protection", "plus");
                com.bestinpack.index.Table weapons = ItemIndex.enchantedTable(Category.WEAPONS);
                ItemIndex.ensureBuilt(client.level, client.player);
                check(ItemIndex.enchantedTable(Category.WEAPONS) == weapons, "the weapons are not made anew when only armor changes");
                com.bestinpack.index.Row chestplate = dressed(client, Category.ARMOR, Items.DIAMOND_CHESTPLATE);
                protectionBlocks = chestplate.value(blocks);
                check(chestplate.with.contains("Protection VI") && chestplate.only.isEmpty() && protectionBlocks > enchantedBlocks, "a chestplate blocks more with a higher level: " + protectionBlocks + " % with " + chestplate.with);
                askServerAboutChoice(client, smite, sharp, chestplate.stack.copy());
            }
            if (choiceTick == 50) {
                shot(client, "smoke_enchantments_armor");
                double[] name = choiceScreen.enchantmentCenterForTest("minecraft:protection", "name");
                hover(client, name[0], name[1]);
            }
            if (choiceTick == 60) fixHover(client);
            if (choiceTick == 80) {
                shot(client, "smoke_enchantments_tooltip");
                int[] b = choiceScreen.menuBoundsForTest();
                double before = choiceScreen.scrollForTest();
                choiceScreen.wheelForTest(b[0] + 5, b[1] + 30, -1);
                check(choiceScreen.scrollForTest() == before, "the wheel over the list does not move the table");
                choiceScreen.clickMenuForTest("reset");
                check(Config.get().enchantments.size() == 1 && Config.get().enchantment("minecraft:sharpness") == 7, "Reset puts this tab back and leaves the other one alone " + Config.get().enchantments);
                check(listed("minecraft:protection").level() == 4 && choiceScreen.menuCenterForTest("reset") == null, "Protection has its highest level again, and Reset is gone");
                ItemIndex.ensureBuilt(client.level, client.player);
                check(near(dressed(client, Category.ARMOR, Items.DIAMOND_CHESTPLATE).value(blocks), enchantedBlocks), "and the chestplate blocks what it did before");

                choiceScreen.keyForTest(InputConstants.KEY_ESCAPE);
                choiceScreen.keyForTest(InputConstants.KEY_ESCAPE);
                check(choiceScreen.menuForTest().isEmpty() && Screens.current() == choiceScreen, "Esc leads from the list to the menu and out of it");
                choiceScreen.selectCategoryForTest(Category.WEAPONS);

                // everything off, and everything on
                choiceScreen.openEnchantmentsForTest();
                for (ItemIndex.EnchantmentEntry e : List.copyOf(choiceScreen.enchantmentsForTest())) if (e.level() > 0) choiceScreen.clickEnchantmentForTest(e.id(), "box");
                ItemIndex.ensureBuilt(client.level, client.player);
                com.bestinpack.index.Row bare = dressed(client, Category.WEAPONS, Items.DIAMOND_SWORD);
                choiceScreen.clickMenuForTest("back");
                check(choiceScreen.menuForTest().equals("MENU") && "None chosen".equals(choiceScreen.chosenForTest()), "with nothing ticked the menu says so: " + choiceScreen.chosenForTest());
                choiceScreen.clickMenuForTest("chosen");
                check(near(bare.value(dmg), 7) && bare.with.isEmpty() && ItemIndex.enchantedTable(Category.WEAPONS).rows.size() == ItemIndex.table(Category.WEAPONS).rows.size(), "with nothing ticked the numbers are the plain ones");
                for (ItemIndex.EnchantmentEntry e : List.copyOf(choiceScreen.enchantmentsForTest())) choiceScreen.clickEnchantmentForTest(e.id(), "box");
                ItemIndex.ensureBuilt(client.level, client.player);
                check(near(dressed(client, Category.WEAPONS, Items.DIAMOND_SWORD).value(dmg), Math.max(19.5, sharpHit)), "with everything ticked a sword gets the best of them: "
                        + dressed(client, Category.WEAPONS, Items.DIAMOND_SWORD).with);
                choiceScreen.clickMenuForTest("back");
                String all = String.valueOf(choiceScreen.chosenForTest());
                check(all.startsWith("Efficiency V, Sharpness VII, Bane of Arthropods V") && all.matches(".*( \\+\\d+|Smite V)"), "the menu names what has room and counts the rest: " + all);
                choiceScreen.clickMenuForTest("chosen");
                Screens.set(null);
            }
            if (choiceTick == 82) {   // not in the same tick: Forge 67.0 does not tell a screen that it was closed
                check(savedEnchantments().contains("\"minecraft:smite\":\"on\""), "closing the screen saves what was set: " + savedEnchantments());
            }
            if (choiceTick >= 82 && (serverSaysChoice != null || choiceTick > 400)) {
                log("the server says: Smite, Sharpness VII, Protection VI " + serverSaysChoice);
                String[] says = serverSaysChoice == null ? new String[0] : serverSaysChoice.split(" ");
                boolean fine = says.length == 3 && !says[0].equals("error");
                check(fine && near(Double.parseDouble(says[0]), smiteHit), "the game gives the same damage against a zombie (" + smiteHit + ")");
                check(fine && near(Double.parseDouble(says[1]), sharpHit), "and for a level it does not have itself (" + sharpHit + ")");
                double protection = fine ? (1 - (1 - 4 / 25.0) * (1 - Math.min(20, Double.parseDouble(says[2])) / 25)) * 100 : -1;
                check(fine && near(protection, protectionBlocks), "and the same protection (" + protection + " %)");
                choiceConfig(client);
                Files.writeString(Config.path(), choiceFile);
                styleTick = 1;
            }
        } catch (Throwable t) {
            BestInPack.LOGGER.error("SMOKE: test of the list of enchantments", t);
            check(false, "the test of the list of enchantments ran (" + t + ")");
            Screens.set(null);
            choiceDone = true;
            ticks = 0;
        }
        if (choiceDone) choiceEnd(client);
    }

    private static void choiceEnd(Minecraft client) {
        try {
            if (choiceFile != null) Files.writeString(Config.path(), choiceFile);
        } catch (Exception e) {
            log("could not put bestinpack.json back: " + e);
        }
        Config.reload();
        ItemIndex.ensureBuilt(client.level, client.player);
    }

    // ------------------------------------------------------------------ the files are edited while the game runs

    private static boolean editsDone;
    private static int editsTick, editsWait, editsVersion;
    private static String editsConfig, editsOverrides;
    private static BestInPackScreen editsScreen;
    private static double editsBefore;

    /** Everything in the tables, without the order of rows that are equal. */
    private static List<String> everythingSorted() {
        List<String> all = everything();
        java.util.Collections.sort(all);
        return all;
    }

    private static void sameAsFresh(Minecraft client, String what) {
        ItemIndex.ensureBuilt(client.level, client.player);
        boolean takenOver = ItemIndex.lastTakenOver;
        List<String> quick = everythingSorted();
        ItemIndex.rebuild(client.level, client.player);
        List<String> fresh = everythingSorted();
        int differ = Math.abs(quick.size() - fresh.size());
        String example = "";
        for (int i = 0; i < Math.min(quick.size(), fresh.size()); i++) {
            if (quick.get(i).equals(fresh.get(i))) continue;
            if (example.isEmpty()) example = ": " + quick.get(i) + " <> " + fresh.get(i);
            differ++;
        }
        check(takenOver && !ItemIndex.lastTakenOver && differ == 0, what + ": made from the last rankings they are what reading every item gives (" + quick.size() + " rows, " + differ + " differ" + example + ")");
    }

    private static void edit(Path file, java.util.function.Consumer<com.google.gson.JsonObject> change) throws java.io.IOException {
        com.google.gson.JsonObject json = jsonOf(file);
        change.accept(json);
        Files.writeString(file, json.toString());
    }

    private static com.google.gson.JsonArray listOf(String... all) {
        com.google.gson.JsonArray list = new com.google.gson.JsonArray();
        for (String s : all) list.add(s);
        return list;
    }

    /** Waits for what an edit does, up to four seconds, and until it was drawn; the ticks it took are in {@link #editsWait}. */
    private static boolean waitFor(java.util.function.BooleanSupplier done) {
        if (done.getAsBoolean()) return ++editsHeld > 4;
        editsHeld = 0;
        return ++editsWait > 80;
    }

    private static int editsHeld;

    private static void nextEdit() {
        editsTick++;
        editsWait = 0;
        editsHeld = 0;
    }

    /** bestinpack.json and overrides.json are saved by an editor while the screen, then the inventory is open. */
    private static void edits(Minecraft client) {
        Path file = Config.path(), over = com.bestinpack.config.Overrides.path();
        try {
            int damage = ItemIndex.table(Category.WEAPONS).indexOf("damage");
            switch (editsTick) {
                case 0 -> {
                    editsConfig = Files.readString(file);
                    editsOverrides = Files.readString(over);
                    editsScreen = new BestInPackScreen(null);
                    Screens.set(editsScreen);
                    editsScreen.selectCategoryForTest(Category.WEAPONS);
                    editsScreen.selectFacetForTest(null);
                    if (editsScreen.enchantedForTest()) editsScreen.clickOptionForTest("enchanted");
                    editsScreen.setSearchForTest("sword @minecraft");
                    check(editsScreen.styleForTest() == Config.Style.DARK && editsScreen.firstNamesForTest(9).toString().contains("Diamond Sword"), "before: the dark style, with a diamond sword in the list");
                    edit(file, json -> {
                        json.addProperty("style", "BOOK");
                        json.addProperty("tooltipRank", "OFF");
                        json.add("hiddenItems", listOf("minecraft:diamond_sword"));
                    });
                    nextEdit();
                }
                case 1 -> {
                    if (!waitFor(() -> Config.get().style == Config.Style.BOOK && !editsScreen.firstNamesForTest(9).toString().contains("Diamond Sword"))) return;
                    check(Screens.current() == editsScreen && editsScreen.styleForTest() == Config.Style.BOOK && Config.get().tooltipRank == Config.TooltipRank.OFF,
                            "a saved bestinpack.json counts at once in the open screen (" + editsWait + " ticks): " + editsScreen.statusForTest());
                    check(!editsScreen.firstNamesForTest(9).toString().contains("Diamond Sword") && editsScreen.firstNamesForTest(9).toString().contains("Netherite Sword"),
                            "the hidden sword is gone, the search is still there " + editsScreen.firstNamesForTest(9));
                    check(ItemIndex.ranksFor(new ItemStack(Items.DIAMOND_SWORD)).isEmpty(), "and has no rank in tooltips");
                    shot(client, "smoke_edited");
                    sameAsFresh(client, "one item hidden");
                    edit(file, json -> {
                        json.add("hiddenItems", new com.google.gson.JsonArray());
                        json.add("hiddenMods", listOf("minecraft"));
                    });
                    nextEdit();
                }
                case 2 -> {
                    if (!waitFor(() -> ItemIndex.table(Category.FOOD).rows.stream().noneMatch(r -> r.modId.equals("minecraft")) && ItemIndex.progress() < 0)) return;
                    check(ItemIndex.table(Category.WEAPONS).rows.stream().noneMatch(r -> r.modId.equals("minecraft")), "a whole mod hidden (" + editsWait + " ticks)");
                    edit(file, json -> json.add("hiddenMods", new com.google.gson.JsonArray()));
                    nextEdit();
                }
                case 3 -> {
                    if (!waitFor(() -> editsScreen.firstNamesForTest(9).toString().contains("Diamond Sword"))) return;
                    check(editsScreen.firstNamesForTest(9).toString().contains("Diamond Sword"), "and back again, read anew (" + editsWait + " ticks)");
                    sameAsFresh(client, "a mod no longer hidden");
                    editsBefore = cell(client, Category.WEAPONS, Items.WOODEN_SWORD, "damage");
                    Files.writeString(over, "{ \"values\": { \"minecraft:wooden_sword\": { \"damage\": \"+500\" }, \"minecraft:bread\": { \"hunger\": 77 } }, \"top\": { \"weapons\": [\"minecraft:golden_sword\"] } }");
                    nextEdit();
                }
                case 4 -> {
                    if (!waitFor(() -> ItemIndex.table(Category.WEAPONS).order("").get(0).item == Items.WOODEN_SWORD)) return;
                    check(near(cell(client, Category.WEAPONS, Items.WOODEN_SWORD, "damage"), editsBefore + 500) && rankIn(new ItemStack(Items.GOLDEN_SWORD), "weapons") == 1,
                            "a saved overrides.json counts at once (" + editsWait + " ticks)");
                    check(editsScreen.firstNamesForTest(1).toString().contains("Wooden Sword"), "also in the open list " + editsScreen.firstNamesForTest(2));
                    sameAsFresh(client, "numbers and places set");
                    // half a line: the author is still writing
                    Files.writeString(over, "{ \"values\": { \"minecraft:wooden_sword\": { \"dam");
                    editsVersion = ItemIndex.version();
                    nextEdit();
                }
                case 5 -> {
                    if (!waitFor(() -> editsScreen.statusForTest().contains("overrides.json"))) return;
                    check(editsScreen.statusForTest().startsWith("overrides.json: the file cannot be read") && ItemIndex.version() == editsVersion
                                    && near(cell(client, Category.WEAPONS, Items.WOODEN_SWORD, "damage"), editsBefore + 500),
                            "a file that cannot be read is named and changes nothing: " + editsScreen.statusForTest());
                    Files.writeString(over, editsOverrides);
                    Files.writeString(file, "{ \"style\": \"LIST\", \"hiddenItems\": [\"minecraft:di");
                    nextEdit();
                }
                case 6 -> {
                    if (!waitFor(() -> editsScreen.statusForTest().contains("bestinpack.json") && near(cell(client, Category.WEAPONS, Items.WOODEN_SWORD, "damage"), editsBefore))) return;
                    check(editsScreen.statusForTest().startsWith("bestinpack.json: the file cannot be read") && editsScreen.styleForTest() == Config.Style.BOOK
                                    && Files.readString(file).endsWith("minecraft:di") && !Files.exists(file.resolveSibling("bestinpack.json.bak")),
                            "neither does a broken bestinpack.json, and it is left alone: " + editsScreen.statusForTest());
                    check(near(cell(client, Category.WEAPONS, Items.WOODEN_SWORD, "damage"), editsBefore), "overrides.json is empty again, and so are its numbers");
                    BestInPackScreen other = new BestInPackScreen(null);
                    check(other.styleForTest() == Config.Style.BOOK && Files.readString(file).endsWith("minecraft:di"), "opening the screen does not write over it either");
                    com.google.gson.JsonObject json = com.google.gson.JsonParser.parseString(editsConfig).getAsJsonObject();
                    json.addProperty("style", "DRAK");
                    json.addProperty("inventoryButtonX", 40);
                    json.addProperty("inventoryButtonY", 9);
                    Files.writeString(file, json.toString());
                    nextEdit();
                }
                case 7 -> {
                    if (!waitFor(() -> Config.get().inventoryButtonX == 40)) return;
                    check(editsScreen.styleForTest() == Config.Style.DARK && editsScreen.statusForTest().contains("\"style\" should be one of") && jsonOf(file).get("style").getAsString().equals("DRAK"),
                            "a wrong value counts as its default, is named, and stays in the file to be put right: " + editsScreen.statusForTest());
                    Screens.set(null);
                    // the mod's own writing is no edit
                    Files.writeString(file, editsConfig);
                    Config.reload();
                    int edits = Config.edits();
                    Config.get().enchantment("minecraft:smite", -1);
                    Config.get().saveEnchantments(true);
                    check(!Config.follow() && !Config.follow() && Config.edits() == edits && savedEnchantments().contains("smite"), "what the mod writes itself is not read again");
                    // set in the game, and the file edited before that was written
                    Config.get().enchantment("minecraft:smite", 2);
                    edit(file, json -> json.addProperty("style", "LIST"));
                    Config.follow();
                    Config.follow();
                    check(Config.get().style == Config.Style.LIST && Config.get().enchantment("minecraft:smite") == 2, "an edit does not lose the enchantments that were set a moment before");
                    Config.get().saveEnchantments(true);
                    check(savedEnchantments().equals("{\"minecraft:smite\":2}") && jsonOf(file).get("style").getAsString().equals("LIST"), "and saving those keeps the edit " + savedEnchantments());
                    editsEnd(client);
                }
                default -> editsEnd(client);
            }
        } catch (Throwable t) {
            BestInPack.LOGGER.error("SMOKE: test of edited files", t);
            check(false, "the test of edited files ran (" + t + ")");
            editsEnd(client);
        }
    }

    private static void editsEnd(Minecraft client) {
        Screens.set(null);
        try {
            if (editsConfig != null) Files.writeString(Config.path(), editsConfig);
            if (editsOverrides != null) Files.writeString(com.bestinpack.config.Overrides.path(), editsOverrides);
        } catch (Exception e) {
            log("could not put the settings files back: " + e);
        }
        Config.reload();
        ItemIndex.ensureBuilt(client.level, client.player);
        editsDone = true;
        ticks = 0;
    }

    private static int styleTick;

    private static final int STYLE_TICKS = 27;

    /** The menu, the list and the controls in every style of the screen, over the table with its icons. */
    private static void choiceStyles(Minecraft client) {
        Config.Style[] all = Config.Style.values();
        int n = (styleTick - 1) / STYLE_TICKS, at = (styleTick - 1) % STYLE_TICKS;
        styleTick++;
        try {
            if (n == all.length) {
                Screens.set(null);
                choiceDone = true;
                ticks = 0;
                choiceEnd(client);
                return;
            }
            String style = all[n].name().toLowerCase(java.util.Locale.ROOT);
            if (at == 0) {
                com.google.gson.JsonObject json = jsonOf(Config.path());
                json.addProperty("style", all[n].name());
                Files.writeString(Config.path(), json.toString());
                choiceScreen = new BestInPackScreen(null);
                Screens.set(choiceScreen);
                choiceScreen.selectCategoryForTest(Category.WEAPONS);
                check(choiceScreen.layoutForTest().isEmpty() && choiceScreen.openEnchantmentsForTest(), "the list opens in the style " + all[n] + " " + choiceScreen.layoutForTest());
                choiceScreen.clickEnchantmentForTest("minecraft:sharpness", "plus");
            }
            if (at == 8) {
                shot(client, "smoke_style_" + style + "_list");
                choiceScreen.clickMenuForTest("back");
            }
            if (at == 14) {
                shot(client, "smoke_style_" + style + "_menu");
                choiceScreen.clickMenuForTest("controls");
            }
            if (at == 20) {
                shot(client, "smoke_style_" + style + "_controls");
                choiceScreen.keyForTest(InputConstants.KEY_ESCAPE);
                choiceScreen.keyForTest(InputConstants.KEY_ESCAPE);
            }
            if (at == 26) shot(client, "smoke_style_" + style);
        } catch (Throwable t) {
            BestInPack.LOGGER.error("SMOKE: test of the menu in every style", t);
            check(false, "the menu in every style (" + t + ")");
            Screens.set(null);
            choiceDone = true;
            ticks = 0;
            choiceEnd(client);
        }
    }

    /** The enchantments in the config file: how they can be written, mistakes, and that saving them keeps what else was edited. */
    private static void choiceConfig(Minecraft client) throws java.io.IOException {
        Path file = Config.path();
        com.google.gson.JsonObject json = jsonOf(file);
        com.google.gson.JsonObject set = new com.google.gson.JsonObject();
        set.addProperty("Smite", true);
        set.addProperty("minecraft:sharpness", "3");
        set.addProperty("efficiency", "off");
        set.addProperty("minecraft:protection", 2);
        set.addProperty("minecraft:fire_protection", 9);
        set.addProperty("minecraft:feather_falling", "on");
        set.addProperty("othermod:strength", "max");
        set.addProperty("minecraft:impaling", "very much");
        set.addProperty("minecraft:unbreaking", -4);
        json.add("enchantments", set);
        Files.writeString(file, json.toString());
        Config c = Config.reload();
        check(c.enchantment("minecraft:smite") == -1 && c.enchantment("minecraft:sharpness") == 3 && c.enchantment("minecraft:efficiency") == 0 && c.enchantment("minecraft:protection") == 2
                && c.enchantment("othermod:strength") == -1 && c.enchantment("minecraft:impaling") == null && c.enchantment("minecraft:unbreaking") == null, "the file may say it in many ways " + c.enchantments);
        check(c.problems.size() == 2, "what makes no sense is named " + c.problems);
        ItemIndex.ensureBuilt(client.level, client.player);
        com.bestinpack.index.Row sword = dressed(client, Category.WEAPONS, Items.DIAMOND_SWORD), chestplate = dressed(client, Category.ARMOR, Items.DIAMOND_CHESTPLATE), pickaxe = dressed(client, Category.WEAPONS, Items.DIAMOND_PICKAXE);
        check(sword.with.contains("Smite V") && chestplate.with.contains("Protection II") && !chestplate.with.contains("Protection III") && !pickaxe.with.contains("Efficiency"),
                "the tables follow the file: " + sword.with + "; " + chestplate.with + "; \"" + pickaxe.with + "\"");
        com.bestinpack.index.Row boots = dressed(client, Category.ARMOR, Items.DIAMOND_BOOTS);
        check(!chestplate.with.contains("Fire") && !boots.with.contains("Falling") && chestplate.only.isEmpty() && boots.only.isEmpty(), "protections that only work sometimes do not count, whatever the file says: " + boots.with);

        // The file is edited while the screen is open: only the enchantments are written.
        com.google.gson.JsonObject edited = jsonOf(file);
        edited.addProperty("inventoryButtonY", 31);
        Files.writeString(file, edited.toString());
        c.enchantment("minecraft:smite", null);
        c.saveEnchantments(true);
        com.google.gson.JsonObject now = jsonOf(file);
        check(now.get("inventoryButtonY").getAsInt() == 31 && !now.getAsJsonObject("enchantments").has("minecraft:smite") && now.getAsJsonObject("enchantments").get("minecraft:sharpness").getAsInt() == 3
                && now.getAsJsonObject("enchantments").get("othermod:strength").getAsString().equals("on"), "saving the enchantments keeps what else was edited in the file " + now.get("enchantments"));
        Files.writeString(file, "{ \"style\": ");
        c.enchantment("minecraft:smite", -1);
        c.saveEnchantments(true);
        check(Files.readString(file).equals("{ \"style\": "), "a file somebody is in the middle of editing is not written over");
        choiceFiles();
    }

    /**
     * Settings files with a bracket too many, and what is set in the game while somebody else edits the file or while it cannot
     * be written at all.
     */
    private static void choiceFiles() throws java.io.IOException {
        Path file = Config.path(), over = com.bestinpack.config.Overrides.path(), bak = file.resolveSibling("bestinpack.json.bak");
        String numbers = Files.readString(over);

        // as at the start of the game: a bracket that closes too early
        String early = "{\n  \"style\": \"BOOK\" }, // here\n  \"hiddenMods\": [\"somemod\"],\n  \"openKey\": \"N\"\n}";
        Files.writeString(file, early);
        Config c = Config.reload();
        check(Files.readString(file).equals(early) && !Files.exists(bak) && c.style == Config.Style.DARK && String.valueOf(Config.trouble()).contains("the } in line 2 is too early"),
                "a bracket too early is named, and nothing is written over what follows it: " + Config.trouble());
        c.enchantment("minecraft:smite", 4);
        c.saveEnchantments(true);
        check(Files.readString(file).equals(early), "not even when an enchantment is set in the game");
        Files.writeString(file, early.replace("\" }, // here", "\", // put right"));
        Config.follow();
        check(Config.follow() && Config.trouble() == null, "the file that was put right is read");
        c = Config.get();
        c.saveEnchantments(true);
        check(c.style == Config.Style.BOOK && c.hiddenMods.equals(List.of("somemod")) && c.enchantment("minecraft:smite") == 4 && savedEnchantments().equals("{\"minecraft:smite\":4}")
                && jsonOf(file).get("openKey").getAsString().equals("N"), "with everything in it, and what was set meanwhile is saved: " + savedEnchantments());
        StringBuilder wrong = new StringBuilder();
        for (String end : new String[]{"}", " // the end", "\n}\n", ";", " /* \"style\": \"DARK\" */"}) {
            Files.writeString(file, "{ \"style\": \"LIST\" }" + end);
            if (Config.reload().style != Config.Style.LIST || Config.trouble() != null) wrong.append(end).append(": ").append(Config.trouble()).append("; ");
        }
        check(wrong.length() == 0, "a bracket or a comment behind the end does no harm " + wrong);
        Files.writeString(file, "{} {");
        Config.reload();
        check(Files.readString(file).equals("{} {") && Config.trouble() != null, "two times { } is a mistake: " + Config.trouble());
        Files.write(file, new byte[]{'{', '"', (byte) 0xE1, '"', ':', '1', '}'});
        Config.reload();
        check(Files.size(file) == 7 && String.valueOf(Config.trouble()).contains("UTF-8"), "so is another encoding, and that is said: " + Config.trouble());
        Files.writeString(file, " \n");
        Config.reload();
        check(Config.trouble() == null && jsonOf(file).has("style"), "an empty file gets the defaults");
        Files.writeString(over, "{ \"values\": { \"minecraft:wooden_sword\": { \"dps\": 5 } } }, \"top\": { \"weapons\": [\"minecraft:stick\"] } }");
        Config.reload();
        check(com.bestinpack.config.Overrides.get().isEmpty() && String.valueOf(Config.trouble()).startsWith("overrides.json: the file cannot be read (the } in line 1 is too early"),
                "the same in overrides.json: " + Config.trouble());
        byte[] ansi = {'{', '}', ' ', '/', '/', ' ', (byte) 0xE8, 'e'};   // a comment in the letters of one country, from an old editor
        Files.write(over, ansi);
        Config.reload();
        check(java.util.Arrays.equals(Files.readAllBytes(over), ansi) && String.valueOf(Config.trouble()).startsWith("overrides.json: the file cannot be read (it is not saved as UTF-8"),
                "also for an overrides.json that is not saved as UTF-8: " + Config.trouble());
        Files.writeString(over, numbers);

        // a file that is there but cannot be read for a moment (here: a folder has its name) is asked for again, though not for ever
        Config.reload();
        for (Path one : new Path[]{file, over}) {
            Path aside = one.resolveSibling("aside.json");
            Files.move(one, aside);
            Files.createDirectory(one);
            int asked = 0, first = 0;
            for (int i = 1; i <= 40; i++) {
                if (Config.follow()) asked++;
                if (first == 0 && Config.trouble() != null) first = asked;
            }
            String said = Config.trouble();
            Files.delete(one);
            Files.move(aside, one);
            Config.follow();
            Config.follow();
            check(asked == first && asked > 1 && asked <= 6 && said.startsWith(one.getFileName() + ": the file cannot be read") && Config.trouble() == null,
                    one.getFileName() + " is asked for " + asked + " times before it is named, and read when it is back: " + said + ", " + Config.trouble());
        }

        // the file is edited while something else is set in the game: both count
        Config.reload();
        edit(file, json -> json.add("enchantments", com.google.gson.JsonParser.parseString("{\"Smite\": \"on\", \"Fire Aspect\": \"on\", \"sharpness\": 2}")));
        c = Config.get();
        c.enchantment("minecraft:sharpness", 3);
        c.enchantment("minecraft:fire_aspect", null);
        c.saveEnchantments(true);
        check(savedEnchantments().equals("{\"Smite\":\"on\",\"minecraft:sharpness\":3}"), "only what was set in the game is written: " + savedEnchantments());
        Config.follow();
        Config.follow();
        c = Config.get();
        check(c.enchantment("minecraft:smite") == -1 && c.enchantment("minecraft:sharpness") == 3 && c.enchantment("minecraft:fire_aspect") == null, "and what was edited counts in the game " + c.enchantments);

        // the file cannot be written (something is in the way): nothing is lost
        Path way = file.resolveSibling("bestinpack.json.tmp"), stone = way.resolve("stone");
        Files.createDirectories(stone);
        String before = Files.readString(file);
        c.enchantment("minecraft:smite", 2);
        c.saveEnchantments(true);
        boolean same = Files.readString(file).equals(before);
        Files.delete(stone);
        Files.delete(way);
        c.saveEnchantments(false);
        boolean waits = Files.readString(file).equals(before);
        c.saveEnchantments(true);
        check(same && waits && savedEnchantments().contains("\"minecraft:smite\":2") && !Files.exists(way), "what could not be saved is saved later " + savedEnchantments());
        Files.createDirectories(stone);
        c.enchantment("minecraft:smite", 5);
        c.saveEnchantments(true);
        Files.delete(stone);
        Files.delete(way);
        edit(file, json -> json.addProperty("style", "COMPACT"));
        c.saveEnchantments(false);
        check(savedEnchantments().contains("\"minecraft:smite\":5") && jsonOf(file).get("style").getAsString().equals("COMPACT"), "with the next version of the file at once " + savedEnchantments());
    }

    private static void finish(Minecraft client) {
        //#if MC < 1.20
        //$$ if (!looked(client)) return;
        //#endif
        if (ticks == 1) {
            if (FAILURES.isEmpty()) log("SMOKE OK");
            else log("SMOKE FAILED " + FAILURES);
        }
        if (ticks == 40) client.stop();
    }

    /** Screen position (GUI pixels) of the centre of the first visible slot holding this item. */
    private static int[] slotCenter(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen,
                                    net.minecraft.world.item.Item item) {
        int left, top;
        try {
            java.lang.reflect.Field l = net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class.getDeclaredField("leftPos");
            java.lang.reflect.Field t = net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class.getDeclaredField("topPos");
            l.setAccessible(true);
            t.setAccessible(true);
            left = l.getInt(screen);
            top = t.getInt(screen);
        } catch (ReflectiveOperationException e) {
            // Obfuscated production game (Fabric on 1.21.x): vanilla centres both inventories, so work it out.
            boolean creative = screen instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
            left = (screen.width - (creative ? 195 : 176)) / 2;
            top = (screen.height - (creative ? 136 : 166)) / 2;
        }
        for (net.minecraft.world.inventory.Slot slot : screen.getMenu().slots) {
            if (slot.isActive() && slot.getItem().getItem() == item) return new int[]{left + slot.x + 8, top + slot.y + 8};
        }
        return null;
    }

    private static double hoverX = -1, hoverY = -1;
    private static int keyStage, keyStageTick;
    private static boolean hitboxesBefore;

    private static boolean hitboxesShown(Minecraft client) {
        //#if MC >= 1.21.9
        //$$ return client.debugEntries.isCurrentlyEnabled(net.minecraft.client.gui.components.debug.DebugScreenEntries.ENTITY_HITBOXES);
        //#else
        return client.getEntityRenderDispatcher().shouldRenderHitBoxes();
        //#endif
    }

    /**
     * Real key presses through the X server, into the game window. The test display has no window manager, so keys
     * go to the window under the pointer: put the pointer over the game first (focusing it directly fails for the
     * SDL window of 26.3+), then press.
     */
    private static void xdotool(String... args) {
        try {
            Minecraft client = Minecraft.getInstance();
            int x = client.getWindow().getScreenWidth() / 2, y = client.getWindow().getScreenHeight() / 2;
            new ProcessBuilder("xdotool", "search", "--onlyvisible", "--limit", "1", "--name", "Minecraft", "mousemove", "--window", "%1",
                    String.valueOf(x), String.valueOf(y)).inheritIO().start().waitFor();
            List<String> cmd = new ArrayList<>(List.of("xdotool"));
            cmd.addAll(List.of(args));
            new ProcessBuilder(cmd).inheritIO().start().waitFor();
        } catch (Exception e) {
            log("xdotool failed: " + e);
        }
    }
    private static int keyTick = -1;

    /** Ticks until the pointer is looked at again after {@link #fixHover} has moved it; 0 = not at all. */
    private static int hoverCheck;

    /** How far the pointer is from where {@link #hover} has put it, as the game sees it; null when it is there. */
    private static int[] hoverError() {
        int dx = (int) Math.round(hoverX - Keys.mouseX()), dy = (int) Math.round(hoverY - Keys.mouseY());
        return Math.abs(dx) <= 2 && Math.abs(dy) <= 2 ? null : new int[]{dx, dy};
    }

    /**
     * Puts the pointer right where the game sees it somewhere else. Most often it is in its place and only the news of it
     * got lost: a small move to and fro tells the game. What is still wrong three ticks later (window placement differs
     * per windowing backend) is corrected by the error.
     */
    private static void fixHover(Minecraft client) {
        int[] off = hoverX < 0 ? null : hoverError();
        if (off == null) return;
        log("the game sees the pointer " + off[0] + "," + off[1] + " beside its place – moving it a little");
        xraw("mousemove_relative", "--", "4", "0");
        xraw("mousemove_relative", "--", "-4", "0");
        hoverCheck = 3;
    }

    private static void checkHover() {
        if (hoverCheck == 0 || --hoverCheck > 0) return;
        int[] off = hoverError();
        if (off == null) return;
        log("pointer off by " + off[0] + "," + off[1] + " – correcting");
        xraw("mousemove_relative", "--", String.valueOf(off[0]), String.valueOf(off[1]));
    }

    /** The size of the test display, in whose middle the game opens its window. */
    private static int[] display() {
        try {
            String[] wh = new String(new ProcessBuilder("xdotool", "getdisplaygeometry").start().getInputStream().readAllBytes()).trim().split(" ");
            return new int[]{Integer.parseInt(wh[0]), Integer.parseInt(wh[1])};
        } catch (Exception e) {
            return new int[]{1280, 720};
        }
    }

    private static void hover(Minecraft client, double guiX, double guiY) {
        double scale = client.getWindow().getGuiScale();
        hoverX = guiX * scale;
        hoverY = guiY * scale;
        // Move the real X pointer (works for GLFW and SDL alike), relative to the game window – the game centres
        // its window on the test display, so absolute screen coordinates would land somewhere else.
        String px = String.valueOf((int) (guiX * scale)), py = String.valueOf((int) (guiY * scale));
        try {
            int exit = new ProcessBuilder("xdotool", "search", "--onlyvisible", "--limit", "1", "--name", "Minecraft", "mousemove", "--window", "%1", px, py)
                    .inheritIO().start().waitFor();
            if (exit != 0) {
                int[] display = display();
                int ox = (display[0] - client.getWindow().getScreenWidth()) / 2, oy = (display[1] - client.getWindow().getScreenHeight()) / 2;
                new ProcessBuilder("xdotool", "mousemove", String.valueOf(ox + (int) (guiX * scale)), String.valueOf(oy + (int) (guiY * scale)))
                        .inheritIO().start().waitFor();
            }
        } catch (Exception ignored) {}
        try {
            java.lang.reflect.Field fx = net.minecraft.client.MouseHandler.class.getDeclaredField("xpos");
            java.lang.reflect.Field fy = net.minecraft.client.MouseHandler.class.getDeclaredField("ypos");
            fx.setAccessible(true);
            fy.setAccessible(true);
            fx.setDouble(client.mouseHandler, guiX * scale);
            fy.setDouble(client.mouseHandler, guiY * scale);
            Keys.setCursor(guiX * scale, guiY * scale);
        } catch (ReflectiveOperationException e) {
            // A remapped production JAR (Fabric up to 1.21.11, Forge up to 1.20.4): the fields have other names there,
            // so the X pointer event alone has to carry the position. Do not warp the GLFW cursor as well - GLFW drops
            // the motion event that lands exactly where it was just told to put the cursor, and the game would never
            // hear about the move.
        }
    }

    private static void shot(Minecraft client, String name) {
        try {
            Screenshots.take(client, name);
        } catch (Throwable t) {
            log("screenshot failed: " + t);
        }
    }

    /** Where screenshots go (for the log). */
    public static Path screenshotDir(Minecraft client) {
        return client.gameDirectory.toPath().resolve("screenshots");
    }
}
