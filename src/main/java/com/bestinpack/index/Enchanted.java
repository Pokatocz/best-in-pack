package com.bestinpack.index;

import com.bestinpack.BestInPack;
import com.bestinpack.config.Config;
import com.bestinpack.index.Enchantments.Adds;
import com.bestinpack.index.Enchantments.Case;
import com.bestinpack.index.Enchantments.Option;
import net.minecraft.client.Minecraft;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
//#if MC < 1.21
//$$ import net.minecraft.world.item.enchantment.Enchantment;
//$$ import net.minecraft.world.item.enchantment.EnchantmentHelper;
//#endif

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

/**
 * The armor or the weapon table with enchantments: every piece gets the best it can have of those that count. Unless the
 * player set something else in the list under "Enchanted", these are the ones that always work, at their highest level. One
 * that only works sometimes, like Smite, has to be set there; the numbers of a weapon it is good on are then those for a hit
 * it works for.
 */
final class Enchanted {
    /** More enchantments than this on one piece are not looked for. */
    private static final int MAX_ON_A_PIECE = 16;
    /** The highest level the game can store. */
    static final int MAX_LEVEL = 255;

    /** An enchantment that counts, and the level it gets. */
    private static final class On {
        final Option option;
        final int level;
        final Adds adds;

        On(Option option, int level) {
            this.option = option;
            this.level = level;
            this.adds = option.adds(level);
        }
    }

    private final Enchantments all;
    private final boolean armor;
    private final Map<Option, On> counted = new IdentityHashMap<>();
    /** The kinds of hits the numbers can be for: a plain one, and those that the enchantments need that count. */
    private final List<Case> cases = new ArrayList<>();
    /** The enchantments that count and their levels: two tables with the same are the same. */
    final String signature;

    Enchanted(Enchantments all, boolean armor, Config config) {
        this.all = all;
        this.armor = armor;
        cases.add(armor ? all.plainTaken : all.plainDealt);
        StringBuilder sb = new StringBuilder();
        for (Option o : all.options) {
            if (!(armor ? o.protects : o.hits || o.mines)) continue;
            int level = level(o, armor, config);
            if (level <= 0) continue;
            counted.put(o, new On(o, level));
            if (!o.always(armor)) cases.add(o.dealt);
            sb.append(o.id).append(' ').append(level).append(' ');
        }
        signature = sb.toString();
    }

    /** The level an enchantment gets in a table, 0 when it does not count there. */
    static int level(Option o, boolean armor, Config config) {
        Integer set = config.enchantment(o.id);
        if (set == null) return o.always(armor) ? o.top : 0;
        return set < 0 ? o.top : Math.min(set, MAX_LEVEL);
    }

    // ------------------------------------------------------------------ which ones a piece gets

    private static double with(double value, List<On> chosen, Function<Adds, double[]> attribute) {
        double add = 0, base = 0, total = 1;
        for (On o : chosen) {
            double[] v = attribute.apply(o.adds);
            add += v[0];
            base += v[1];
            total *= v[2];
        }
        return (value + add) * (1 + base) * total;
    }

    /** Adds the enchantments that make the most of a piece, one after another, as long as they go together. */
    private static double add(List<On> from, List<On> except, List<On> chosen, ToDoubleFunction<List<On>> worth) {
        double now = worth.applyAsDouble(chosen);
        while (chosen.size() < MAX_ON_A_PIECE) {
            On best = null;
            double most = now + 1e-6;
            for (On o : from) {
                if (except.contains(o) || chosen.contains(o) || !goesWith(o, chosen)) continue;
                chosen.add(o);
                double w = worth.applyAsDouble(chosen);
                chosen.remove(chosen.size() - 1);
                if (w > most) {
                    best = o;
                    most = w;
                }
            }
            if (best == null) break;
            chosen.add(best);
            now = most;
        }
        return now;
    }

    private static boolean goesWith(On o, List<On> chosen) {
        for (On c : chosen) if (!o.option.goesWith(c.option)) return false;
        return true;
    }

    /**
     * The same, where one enchantment may stand in the way of two others that are worth more together. One that does is left
     * out; then the others are looked at again, because there may be more of them.
     */
    private static void choose(List<On> from, List<On> chosen, ToDoubleFunction<List<On>> worth) {
        if (from.isEmpty()) return;
        List<On> start = List.copyOf(chosen), out = new ArrayList<>(2);
        double now = add(from, out, chosen, worth);
        for (int i = start.size(); i < chosen.size() && out.size() < MAX_ON_A_PIECE; i++) {
            On o = chosen.get(i);
            if (!shutsOutTwo(o, from, chosen)) continue;
            List<On> without = new ArrayList<>(start);
            out.add(o);
            double w = add(from, out, without, worth);
            if (w <= now + 1e-6) {
                out.remove(o);
                continue;
            }
            now = w;
            chosen.clear();
            chosen.addAll(without);
            i = start.size() - 1;
        }
    }

    /** True when two others that go together are not on the piece because of this one. */
    private static boolean shutsOutTwo(On o, List<On> from, List<On> chosen) {
        List<On> shut = new ArrayList<>(4);
        for (On x : from) if (x != o && !chosen.contains(x) && !x.option.goesWith(o.option)) shut.add(x);
        for (int i = 0; i < shut.size(); i++) {
            for (int j = i + 1; j < shut.size(); j++) if (shut.get(i).option.goesWith(shut.get(j).option)) return true;
        }
        return false;
    }

    /** The enchantments out of these that make the most of a piece for one kind of hit. */
    private List<On> choose(Row plain, List<On> can, Case c) {
        List<On> chosen = new ArrayList<>(2);
        if (armor) {
            // What the table is ranked by. Where that stays the same – a piece that blocks everything, toughness that does
            // nothing against this hit – more is still better: one protection point takes off as much as one of armor.
            choose(can, chosen, l -> {
                double points = points(l, c), armor = with(or0(plain, ItemIndex.A_ARMOR), l, a -> a.armor), toughness = with(or0(plain, ItemIndex.A_TOUGH), l, a -> a.toughness);
                return blocks(armor, toughness, points) * 1e7 + Math.max(-400, Math.min(400, points + armor + toughness / 4));
            });
            return chosen;
        }
        if (plain.hasValue(ItemIndex.W_DMG)) {
            List<On> hits = new ArrayList<>(can.size());
            for (On o : can) if (o.option.hits) hits.add(o);
            choose(hits, chosen, l -> damage(plain, l, c));
        }
        if (plain.hasValue(ItemIndex.W_MINING)) {
            List<On> mines = new ArrayList<>(2);
            for (On o : can) if (o.option.mines && !chosen.contains(o)) mines.add(o);
            choose(mines, chosen, l -> with(0, l, a -> a.mining));
        }
        return chosen;
    }

    private static double points(List<On> on, Case c) {
        double points = 0;
        for (On o : on) points += o.option.protection(o.level, c);
        return points;
    }

    /** What a weapon with these enchantments does in a second. */
    private static double damage(Row plain, List<On> on, Case c) {
        float hit = (float) with(plain.value(ItemIndex.W_DMG), on, a -> a.damage);
        for (On o : on) hit = o.option.hit(o.level, hit, c);
        return hit * with(plain.hasValue(ItemIndex.W_SPEED) ? plain.value(ItemIndex.W_SPEED) : 1, on, a -> a.speed);
    }

    /** What the kinds of hits are compared by: the number a table is ranked by. */
    private double worth(Row plain, List<On> on, Case c) {
        if (!armor) return plain.hasValue(ItemIndex.W_DMG) ? damage(plain, on, c) : 0;
        return blocks(with(or0(plain, ItemIndex.A_ARMOR), on, a -> a.armor), with(or0(plain, ItemIndex.A_TOUGH), on, a -> a.toughness), points(on, c));
    }

    /** The piece with the enchantments on it; those it already has stay, and a higher level of its own counts. */
    private static ItemStack put(ItemStack stack, List<On> chosen) {
        if (chosen.isEmpty()) return stack;
        ItemStack piece = stack.copy();
        //#if MC >= 1.20.5
        for (On o : chosen) piece.enchant(o.option.enchantment, o.level);
        //#else
        //$$ // not ItemStack.enchant: it stores the level as a byte
        //$$ Map<Enchantment, Integer> on = new LinkedHashMap<>(EnchantmentHelper.getEnchantments(piece));
        //$$ for (On o : chosen) on.merge(o.option.enchantment, o.level, Math::max);
        //$$ EnchantmentHelper.setEnchantments(on, piece);
        //#endif
        return piece;
    }

    /** The enchantments on a piece that change its numbers for a kind of hit, with their levels. */
    private Map<Option, Integer> on(ItemStack piece, Case c) {
        Map<Option, Integer> out = new LinkedHashMap<>();
        //#if MC >= 1.20.5
        for (var e : piece.getEnchantments().entrySet()) {
            Option o = all.get(e.getKey().value());
            if (o != null && works(o, e.getIntValue(), c)) out.put(o, e.getIntValue());
        }
        //#else
        //$$ for (Map.Entry<Enchantment, Integer> e : EnchantmentHelper.getEnchantments(piece).entrySet()) {
        //$$     Option o = all.get(e.getKey());
        //$$     if (o != null && works(o, e.getValue(), c)) out.put(o, e.getValue());
        //$$ }
        //#endif
        return out;
    }

    /** False for an enchantment that does nothing in this table for this kind of hit: Smite on a plain one. */
    private boolean works(Option o, int level, Case c) {
        if (armor) return o.protects;
        return o.always(false) || o.hits && o.hit(level, 10, c) > 10.0001f;
    }

    // ------------------------------------------------------------------ the numbers

    /**
     * What a hit becomes with a piece that has these enchantments. Up to 1.20.6 the game itself is asked, with the whole
     * piece, because that is where mods change the answer (Rogues & Warriors makes Sharpness a part of the weapon's own
     * damage).
     */
    private static float hit(ItemStack piece, Map<Option, Integer> on, float damage, Case c) {
        //#if MC >= 1.21
        for (Map.Entry<Option, Integer> e : on.entrySet()) damage = e.getKey().hit(e.getValue(), damage, c);
        return damage;
        //#else
        //$$ return damage + EnchantmentHelper.getDamageBonus(piece, c.target());
        //#endif
    }

    /** The protection points of a piece with these enchantments, asked for the same way. */
    private static double protection(ItemStack piece, Map<Option, Integer> on, Case c) {
        //#if MC >= 1.21
        double points = 0;
        for (Map.Entry<Option, Integer> e : on.entrySet()) points += e.getKey().protection(e.getValue(), c);
        return points;
        //#else
        //$$ return EnchantmentHelper.getDamageProtection(List.of(piece), c.source());
        //#endif
    }

    /** A hit of this size is what a piece of armor is measured with. */
    private static final float HIT = 10;
    /** The game's own rules could not be asked: they are worked out here. */
    private static boolean rulesFailed;

    /**
     * The part of a hit that one piece of armor takes off, in percent: armor and toughness, then the protection of its
     * enchantments. The game is asked, because some mods change its rules (Apothic Attributes).
     */
    static double blocks(double armor, double toughness, double protection) {
        if (Double.isInfinite(armor)) return armor > 0 ? 100 : 0;
        if (!rulesFailed) {
            try {
                float left = afterArmor((float) armor, (float) toughness);
                if (protection > 0) left = CombatRules.getDamageAfterMagicAbsorb(left, (float) protection);
                if (!Float.isNaN(left) && !Float.isInfinite(left)) return Math.rint((1 - left / HIT) * 1e6) / 1e4;
            } catch (Throwable t) {
                rulesFailed = true;
                BestInPack.LOGGER.warn("The rules for armor of this game cannot be asked – the usual ones are used", t);
            }
        }
        double points = Math.max(armor * 0.2, Math.min(20, armor - HIT / (2 + toughness / 4)));
        double left = (1 - Math.min(20, points) / 25) * (1 - Math.max(0, Math.min(20, protection)) / 25);
        return (1 - left) * 100;
    }

    /** What is left of the hit after armor and toughness. */
    private static float afterArmor(float armor, float toughness) {
        //#if MC >= 1.21
        Minecraft client = Minecraft.getInstance();
        return CombatRules.getDamageAfterAbsorb(client.player, HIT, plainHit(client), armor, toughness);
        //#elif MC >= 1.20.5
        //$$ return CombatRules.getDamageAfterAbsorb(HIT, plainHit(Minecraft.getInstance()), armor, toughness);
        //#else
        //$$ return CombatRules.getDamageAfterAbsorb(HIT, armor, toughness);
        //#endif
    }

    //#if MC >= 1.20.5
    /** Damage nobody deals: what the player holds must not count (a mace with Breach makes armor weaker). */
    private static DamageSource plainHit(Minecraft client) {
        return client.level.damageSources().generic();
    }
    //#endif

    private static EquipmentSlot slotOf(Row armor) {
        return switch ((int) armor.value(ItemIndex.A_SLOT)) {
            case 4 -> EquipmentSlot.HEAD;
            case 3 -> EquipmentSlot.CHEST;
            case 2 -> EquipmentSlot.LEGS;
            default -> EquipmentSlot.FEET;
        };
    }

    /**
     * The row of a piece in the table with enchantments. {@code extra} is the position of the column the plain table
     * does not have (what the piece blocks), or -1.
     */
    Row row(Table table, Row plain, int extra) {
        ItemStack stack = plain.stack;
        EquipmentSlot slot = armor ? slotOf(plain) : EquipmentSlot.MAINHAND;
        Case in = cases.get(0);
        ItemStack piece = stack;
        Map<Option, Integer> on = Map.of();
        try {
            List<On> can = new ArrayList<>(4), chosen = List.of();
            for (Option o : all.fitting(plain, armor, slot)) {
                On x = counted.get(o);
                if (x != null) can.add(x);
            }
            double most = Double.NaN;
            if (!can.isEmpty()) for (Case c : cases) {
                if (c.owner != null && !has(can, c.owner)) continue;
                List<On> best = choose(plain, can, c);
                if (c.owner != null && !has(best, c.owner)) continue;   // a plain hit with something better
                double w = worth(plain, best, c);
                if (!Double.isNaN(most) && !(w > most + 1e-4)) continue;
                most = w;
                chosen = best;
                in = c;
            }
            piece = put(stack, chosen);
            on = on(piece, in);
        } catch (Throwable t) {
            BestInPack.LOGGER.debug("{} cannot be enchanted here", plain.id, t);
            piece = stack;
            in = cases.get(0);
        }
        Row row = new Row(plain, piece, table.columns.size());
        row.how = this;
        for (int i = 0; i < plain.values.length; i++) {
            int to = extra >= 0 && i >= extra ? i + 1 : i;
            row.values[to] = plain.values[i];
            row.texts[to] = plain.texts[i];
        }
        row.before = row.values.clone();
        if (armor) row.before[extra] = blocks(or0(plain, ItemIndex.A_ARMOR), or0(plain, ItemIndex.A_TOUGH), 0);

        try {
            numbers(row, plain, piece, slot, extra, on, in);
        } catch (Throwable t) {
            BestInPack.LOGGER.debug("The numbers of an enchanted {} cannot be read", plain.id, t);
            on = Map.of();
            in = cases.get(0);
            System.arraycopy(row.before, 0, row.values, 0, row.values.length);
        }

        StringBuilder names = new StringBuilder();
        for (Map.Entry<Option, Integer> e : on.entrySet()) names.append(names.isEmpty() ? "" : ", ").append(e.getKey().name(e.getValue()));
        row.with = names.toString();
        if (in.owner != null) row.only = in.owner.name();
        if (plain.game != null) {
            // Which numbers the modpack set (overrides.json) is what it was; what enchantments add is not the modpack's.
            row.game = row.values.clone();
            for (int i = 0; i < plain.values.length; i++) if (plain.changed(i)) row.game[shifted(i, extra)] = plain.game[i];
        }
        return row;
    }

    private static boolean has(List<On> list, Option option) {
        for (On o : list) if (o.option == option) return true;
        return false;
    }

    /** What the enchantments on a piece make of its numbers. */
    private static void numbers(Row row, Row plain, ItemStack piece, EquipmentSlot slot, int extra, Map<Option, Integer> on, Case c) {
        boolean armor = extra >= 0;
        if (!on.isEmpty()) {
            // What the enchantments do to the attributes: the piece with them against the piece without.
            var with = new ItemIndex.AttributeAccumulator();
            var without = new ItemIndex.AttributeAccumulator();
            with.addFrom(piece, slot);
            without.addFrom(plain.stack, slot);
            if (armor) {
                int a = shifted(ItemIndex.A_ARMOR, extra), t = shifted(ItemIndex.A_TOUGH, extra), k = shifted(ItemIndex.A_KB, extra);
                row.values[a] += with.get(ItemIndex.ARMOR, 0) - without.get(ItemIndex.ARMOR, 0);
                row.values[t] += with.get(ItemIndex.TOUGHNESS, 0) - without.get(ItemIndex.TOUGHNESS, 0);
                row.values[k] += with.get(ItemIndex.KNOCKBACK, 0) - without.get(ItemIndex.KNOCKBACK, 0);
            } else {
                if (row.hasValue(ItemIndex.W_DMG)) {
                    double damage = row.values[ItemIndex.W_DMG] + with.get(ItemIndex.ATTACK_DAMAGE, 1) - without.get(ItemIndex.ATTACK_DAMAGE, 1);
                    damage += hit(piece, on, (float) damage, c) - (float) damage;
                    double k = plain.value(ItemIndex.W_DMG) > 0 ? damage / plain.value(ItemIndex.W_DMG) : 1;
                    row.values[ItemIndex.W_DMG] = damage;
                    if (row.hasValue(ItemIndex.W_SPEED)) {
                        double speed = row.values[ItemIndex.W_SPEED] + with.get(ItemIndex.ATTACK_SPEED, 4) - without.get(ItemIndex.ATTACK_SPEED, 4);
                        if (plain.value(ItemIndex.W_SPEED) > 0) k *= speed / plain.value(ItemIndex.W_SPEED);
                        row.values[ItemIndex.W_SPEED] = speed;
                    }
                    if (row.hasValue(ItemIndex.W_DPS)) row.values[ItemIndex.W_DPS] *= k;
                }
                double mining = plain.hasValue(ItemIndex.W_MINING) ? plain.value(ItemIndex.W_MINING) : 0;
                if (mining > 0) {
                    //#if MC >= 1.21
                    double faster = with.get(ItemIndex.MINING_EFFICIENCY, 0) - without.get(ItemIndex.MINING_EFFICIENCY, 0);
                    //#else
                    //$$ double faster = 0;
                    //$$ for (Map.Entry<Option, Integer> e : on.entrySet()) if (e.getKey().efficiency) faster += e.getValue() * e.getValue() + 1;
                    //#endif
                    row.values[ItemIndex.W_MINING] = mining + faster;
                    // the tool score goes with the square root of the mining speed
                    if (row.hasValue(ItemIndex.W_SCORE)) row.values[ItemIndex.W_SCORE] *= Math.sqrt((mining + faster) / mining);
                }
            }
        }
        if (armor) {
            row.values[extra] = blocks(row.value(shifted(ItemIndex.A_ARMOR, extra)), row.value(shifted(ItemIndex.A_TOUGH, extra)),
                    on.isEmpty() ? 0 : protection(piece, on, c));
        }
    }

    private static int shifted(int column, int extra) {
        return extra >= 0 && column >= extra ? column + 1 : column;
    }

    private static double or0(Row r, int column) {
        return r.hasValue(column) ? r.value(column) : 0;
    }
}
