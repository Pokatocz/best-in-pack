package com.bestinpack.client;

import com.bestinpack.BestInPack;
import com.bestinpack.client.gui.BestInPackScreen;
import com.bestinpack.config.Config;
import com.bestinpack.index.Category;
import com.bestinpack.index.ItemIndex;
import com.bestinpack.index.Row;
import com.bestinpack.index.Table;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Which enchantments are chosen where they stand in each other's way, and the keys in a list of more than a few – with
 * enchantments made for it (tools/enchanttest.sh, never in a release).
 */
final class SmokeTestEnchantments {
    private SmokeTestEnchantments() {}

    private static final String OWN = "bestinpacktest:";
    private static final List<String> FAILURES = new ArrayList<>();

    private static void check(boolean ok, String what) {
        BestInPack.LOGGER.info("SMOKE: {}", (ok ? "PASS " : "FAIL ") + what);
        if (!ok) FAILURES.add(what);
    }

    static void run(Minecraft client) {
        try {
            armor(client);
            weapons(client);
            keys(client);
        } catch (Throwable t) {
            BestInPack.LOGGER.error("SMOKE: test of the choice of enchantments", t);
            check(false, "the test ran (" + t + ")");
        }
        Config.get().enchantments.clear();
        BestInPack.LOGGER.info("SMOKE: {}", FAILURES.isEmpty() ? "SMOKE OK" : "SMOKE FAILED " + FAILURES);
    }

    /** The table with these enchantments switched off (or on, for those that do not always work). */
    private static Table table(Minecraft client, Category c, Map<String, Integer> set) {
        Config.get().enchantments.clear();
        set.forEach((id, level) -> Config.get().enchantment(id, level));
        ItemIndex.ensureBuilt(client.level, client.player);
        return ItemIndex.enchantedTable(c);
    }

    private static Row row(Table t, Item item) {
        for (Row r : t.rows) if (r.item == item) return r;
        throw new IllegalStateException("no row for " + item);
    }

    private static void armor(Minecraft client) {
        Map<Item, Double> best = new HashMap<>(), with = new HashMap<>();
        Table protection = table(client, Category.ARMOR, Map.of(OWN + "plating", 0));
        int blocks = protection.indexOf("blocks");
        for (Row r : protection.rows) best.put(r.item, r.value(blocks));
        for (Row r : table(client, Category.ARMOR, Map.of("minecraft:protection", 0)).rows) {
            with.put(r.item, r.value(blocks));
            best.merge(r.item, r.value(blocks), Math::max);
        }
        Table both = table(client, Category.ARMOR, Map.of());
        int plating = 0, wrong = 0;
        for (Row r : both.rows) {
            if (r.with.contains("Plating")) plating++;
            if (Math.abs(r.value(blocks) - best.get(r.item)) > 1e-6) wrong++;
        }
        Row boots = row(both, Items.IRON_BOOTS), chestplate = row(both, Items.NETHERITE_CHESTPLATE);
        check(boots.with.contains("Protection IV") && !boots.with.contains("Plating") && boots.value(blocks) > with.get(Items.IRON_BOOTS),
                "iron boots get Protection, which blocks more than five points of armor: " + boots.value(blocks) + " % with " + boots.with + ", " + with.get(Items.IRON_BOOTS) + " % with Plating");
        check(chestplate.with.contains("Plating"), "and a netherite chestplate gets the armor: " + chestplate.value(blocks) + " % with " + chestplate.with);
        check(wrong == 0 && plating > 0 && plating < both.rows.size(), "every piece has the one that blocks more (" + plating + " of " + both.rows.size() + " with Plating, " + wrong + " wrong)");
    }

    private static void weapons(Minecraft client) {
        Map<String, Integer> plain = new HashMap<>(Map.of("minecraft:sharpness", 0, "minecraft:efficiency", 0));
        Table t = table(client, Category.WEAPONS, plain);
        int damage = t.indexOf("damage");
        Row sword = row(t, Items.DIAMOND_SWORD);
        check(sword.value(damage) == 19 && sword.with.contains("Small One") && sword.with.contains("Small Four") && !sword.with.contains("Big"),
                "twice two small ones instead of twice a big one: " + sword.value(damage) + " with " + sword.with);
        plain.put(OWN + "small_two", 0);
        sword = row(table(client, Category.WEAPONS, plain), Items.DIAMOND_SWORD);
        check(sword.value(damage) == 18 && sword.with.contains("Big One") && sword.with.contains("Small Three"), "a big one where only one small one is left: " + sword.value(damage) + " with " + sword.with);
        Map<String, Integer> hunter = new HashMap<>(plain);
        for (String id : new String[]{"big_one", "big_two", "small_one", "small_two", "small_three", "small_four"}) hunter.put(OWN + id, 0);
        hunter.put(OWN + "hunter", -1);
        sword = row(table(client, Category.WEAPONS, hunter), Items.DIAMOND_SWORD);
        check(sword.value(damage) == 15, "one that does more to some mobs than to others counts with the most it does: " + sword.value(damage) + " with " + sword.with + " (" + sword.only + ")");
    }

    private static BestInPackScreen screen;

    private static void press(int... keys) {
        for (int key : keys) screen.keyForTest(key);
    }

    private static void keys(Minecraft client) {
        table(client, Category.WEAPONS, Map.of());
        screen = new BestInPackScreen(null);
        Screens.set(screen);
        screen.selectCategoryForTest(Category.WEAPONS);
        screen.openEnchantmentsForTest();
        int all = screen.enchantmentsForTest().size();
        for (int i = 0; i < 7; i++) press(InputConstants.KEY_DOWN);
        ItemIndex.EnchantmentEntry seventh = screen.enchantmentsForTest().get(6);
        press(InputConstants.KEY_RIGHT, InputConstants.KEY_RIGHT);
        int up = screen.enchantmentsForTest().get(6).level();
        boolean stays = screen.menuSelectedForTest() == 6;
        press(InputConstants.KEY_LEFT);
        check(all > 7 && up == seventh.level() + 2 && stays && screen.menuSelectedForTest() == 6 && screen.enchantmentsOpenForTest() && screen.enchantmentsForTest().get(6).level() == up - 1,
                "the seventh of " + all + " stays selected while its level changes: " + seventh.name() + " " + seventh.level() + ", " + up + ", " + screen.enchantmentsForTest().get(6).level());
        for (int i = 6; i < all; i++) press(InputConstants.KEY_DOWN);
        boolean onReset = screen.menuSelectedForTest() == all;
        press(InputConstants.KEY_RETURN);
        check(onReset && Config.get().enchantments.isEmpty() && screen.enchantmentsOpenForTest(), "behind the last one comes Reset");
    }
}
