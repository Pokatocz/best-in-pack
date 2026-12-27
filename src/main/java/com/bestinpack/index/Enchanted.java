package com.bestinpack.index;

import com.bestinpack.BestInPack;
//#if MC >= 1.21
import net.minecraft.core.Holder;
//#endif
import net.minecraft.core.registries.BuiltInRegistries;
//#if MC >= 1.21
import net.minecraft.core.registries.Registries;
//#endif
import net.minecraft.world.entity.EquipmentSlot;
//#if MC >= 1.21
import net.minecraft.world.entity.ai.attributes.Attribute;
//#endif
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
//#if MC < 1.21
//$$ import net.minecraft.world.item.enchantment.EnchantmentHelper;
//#endif
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Armor, weapons and tools with the best enchantments they can have: what a sword hits for with Sharpness, how much a
 * chestplate blocks with Protection, how fast a pickaxe mines with Efficiency – and whatever other mods add that does
 * the same. Only enchantments that always work count: Smite (undead only) and Fire Protection do not.
 */
final class Enchanted {
    /** More enchantments than this on one piece are not looked for. */
    private static final int MAX_ON_A_PIECE = 8;

    /** An enchantment that changes a number of the tables. */
    private static final class Option {
        //#if MC >= 1.21
        final Holder<Enchantment> enchantment;
        /** What it does to a hit and what it protects from, without the parts that only work sometimes. */
        List<net.minecraft.world.item.enchantment.effects.EnchantmentValueEffect> hit = List.of(), protection = List.of();
        //#else
        //$$ final Enchantment enchantment;
        //$$ boolean efficiency;
        //#endif
        /** Its highest level – the one a piece gets here. */
        final int level;
        /** What it adds to the attributes at that level, each as {added, multiplies the base, multiplies the total}. */
        final double[] damage = {0, 0, 1}, speed = {0, 0, 1}, mining = {0, 0, 1}, armor = {0, 0, 1}, toughness = {0, 0, 1};

        //#if MC >= 1.21
        Option(Holder<Enchantment> enchantment, int level) {
        //#else
        //$$ Option(Enchantment enchantment, int level) {
        //#endif
            this.enchantment = enchantment;
            this.level = level;
        }

        /** What a hit becomes with it. */
        float hit(int level, float damage) {
            //#if MC >= 1.21
            for (var e : hit) damage = e.process(level, RANDOM, damage);
            return damage;
            //#elif MC >= 1.20.5
            //$$ return damage + enchantment.getDamageBonus(level, (net.minecraft.world.entity.EntityType<?>) null);
            //#else
            //$$ return damage + enchantment.getDamageBonus(level, net.minecraft.world.entity.MobType.UNDEFINED);
            //#endif
        }

        /** Its protection points: each takes 4 % off a hit. */
        float protection(int level, Object source) {
            //#if MC >= 1.21
            float points = 0;
            for (var e : protection) points = e.process(level, RANDOM, points);
            return points;
            //#else
            //$$ return enchantment.getDamageProtection(level, (net.minecraft.world.damagesource.DamageSource) source);
            //#endif
        }

        boolean fits(ItemStack stack, EquipmentSlot slot) {
            try {
                //#if MC >= 1.21
                return enchantment.value().matchingSlot(slot) && enchantment.value().canEnchant(stack);
                //#else
                //$$ return enchantment.canEnchant(stack);
                //#endif
            } catch (Throwable t) {
                return false;
            }
        }

        boolean goesWith(Option o) {
            //#if MC >= 1.21
            return Enchantment.areCompatible(enchantment, o.enchantment);
            //#else
            //$$ return enchantment.isCompatibleWith(o.enchantment);
            //#endif
        }

        String name(int level) {
            //#if MC >= 1.21
            return Enchantment.getFullname(enchantment, level).getString();
            //#else
            //$$ return enchantment.getFullname(level).getString();
            //#endif
        }
    }

    //#if MC >= 1.21
    /** For effects that roll dice: always the same roll. */
    private static final net.minecraft.util.RandomSource RANDOM = net.minecraft.util.RandomSource.create(0);
    private Iterator<? extends Holder<Enchantment>> left;
    /** Only while the enchantments are read: an index must not keep a world in memory the player has left. */
    private Level world;
    //#else
    //$$ private Iterator<Enchantment> left;
    //#endif
    /** Every enchantment that counts, by itself. */
    private final Map<Enchantment, Option> options = new IdentityHashMap<>();
    private final List<Option> weapon = new ArrayList<>(), tool = new ArrayList<>(), worn = new ArrayList<>();

    Enchanted(Level world) {
        //#if MC >= 1.21
        this.world = world;
        this.left = world.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements().iterator();
        //#else
        //$$ this.left = BuiltInRegistries.ENCHANTMENT.iterator();
        //#endif
    }

    /** The attack a piece of armor is measured with – a plain hit of a mob – for the game versions that ask for it. */
    private static Object attack() {
        //#if MC >= 1.21
        return null;
        //#else
        //$$ net.minecraft.client.Minecraft client = net.minecraft.client.Minecraft.getInstance();
        //$$ Player player = client.player;
        //#if MC >= 1.19.4
        //$$ return player != null ? client.level.damageSources().mobAttack(player) : client.level.damageSources().generic();
        //#else
        //$$ return player != null ? net.minecraft.world.damagesource.DamageSource.mobAttack(player) : net.minecraft.world.damagesource.DamageSource.GENERIC;
        //#endif
        //#endif
    }

    /** Looks at the next enchantment of the game; false when all were looked at. */
    boolean step() {
        if (!left.hasNext()) {
            //#if MC >= 1.21
            world = null;
            //#endif
            return false;
        }
        var next = left.next();
        try {
            look(next);
        } catch (Throwable t) {
            BestInPack.LOGGER.debug("An enchantment could not be read: {}", next, t);
        }
        return true;
    }

    //#if MC >= 1.21
    private void look(Holder<Enchantment> holder) {
        Enchantment e = holder.value();
        if (holder.is(net.minecraft.tags.EnchantmentTags.CURSE)) return;
        Option o = new Option(holder, e.getMaxLevel());
        o.hit = always(e, net.minecraft.world.item.enchantment.EnchantmentEffectComponents.DAMAGE, net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK);
        o.protection = always(e, net.minecraft.world.item.enchantment.EnchantmentEffectComponents.DAMAGE_PROTECTION, net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK);
        for (var a : e.getEffects(net.minecraft.world.item.enchantment.EnchantmentEffectComponents.ATTRIBUTES)) {
            Attribute attribute = a.attribute().value();
            double[] v = attribute == ItemIndex.ATTACK_DAMAGE.value() ? o.damage : attribute == ItemIndex.ATTACK_SPEED.value() ? o.speed
                    : attribute == ItemIndex.MINING_EFFICIENCY.value() ? o.mining : attribute == ItemIndex.ARMOR.value() ? o.armor
                    : attribute == ItemIndex.TOUGHNESS.value() ? o.toughness : null;
            if (v == null) continue;
            double amount = a.amount().calculate(o.level);
            switch (a.operation()) {
                case ADD_VALUE -> v[0] += amount;
                case ADD_MULTIPLIED_BASE -> v[1] += amount;
                case ADD_MULTIPLIED_TOTAL -> v[2] *= 1 + amount;
            }
        }
        add(o, e);
    }

    /** The effects of one kind that work on every plain hit of this kind of damage. */
    private List<net.minecraft.world.item.enchantment.effects.EnchantmentValueEffect> always(Enchantment e,
            net.minecraft.core.component.DataComponentType<List<net.minecraft.world.item.enchantment.ConditionalEffect<net.minecraft.world.item.enchantment.effects.EnchantmentValueEffect>>> kind,
            net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> damage) {
        var effects = e.getEffects(kind);
        if (effects.isEmpty()) return List.of();
        List<net.minecraft.world.item.enchantment.effects.EnchantmentValueEffect> out = new ArrayList<>(1);
        com.google.gson.JsonArray json = null;
        for (int i = 0; i < effects.size(); i++) {
            if (effects.get(i).requirements().isPresent()) {
                // What an effect requires is read from its JSON: the same words in every game version, where the classes
                // behind them change.
                if (json == null) {
                    json = Enchantment.DIRECT_CODEC.encodeStart(world.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), e)
                            .result().orElseThrow().getAsJsonObject().getAsJsonObject("effects").getAsJsonArray(BuiltInRegistries.ENCHANTMENT_EFFECT_COMPONENT_TYPE.getKey(kind).toString());
                }
                if (!Boolean.TRUE.equals(met(json.get(i).getAsJsonObject().get("requirements"), damage))) continue;
            }
            out.add(effects.get(i).effect());
        }
        return out;
    }

    /** Whether a plain hit of this damage meets a requirement; null when that depends on something else (the target, luck…). */
    private Boolean met(com.google.gson.JsonElement requirement, net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> damage) {
        if (requirement == null || requirement.isJsonNull()) return true;
        if (requirement.isJsonArray()) return all(requirement.getAsJsonArray(), damage);
        if (!requirement.isJsonObject()) return null;
        com.google.gson.JsonObject r = requirement.getAsJsonObject();
        com.google.gson.JsonElement type = r.has("condition") ? r.get("condition") : r.get("type");
        if (type == null) return null;
        String kind = type.getAsString();
        kind = kind.substring(kind.indexOf(':') + 1);
        switch (kind) {
            case "all_of" -> { return r.get("terms").isJsonArray() ? all(r.getAsJsonArray("terms"), damage) : null; }
            case "any_of" -> {
                if (!r.get("terms").isJsonArray()) return null;
                Boolean any = false;
                for (com.google.gson.JsonElement t : r.getAsJsonArray("terms")) {
                    Boolean m = met(t, damage);
                    if (Boolean.TRUE.equals(m)) return true;
                    if (m == null) any = null;
                }
                return any;
            }
            case "inverted" -> {
                Boolean m = met(r.get("term"), damage);
                return m == null ? null : !m;
            }
            case "damage_source_properties" -> { return isSource(r.getAsJsonObject("predicate"), damage); }
            default -> { return null; }
        }
    }

    private Boolean all(com.google.gson.JsonArray terms, net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> damage) {
        Boolean all = true;
        for (com.google.gson.JsonElement t : terms) {
            Boolean m = met(t, damage);
            if (Boolean.FALSE.equals(m)) return false;
            if (m == null) all = null;
        }
        return all;
    }

    /** Whether a plain hit is a damage source like this one: its tags, and that it is direct (no arrow, no explosion). */
    private Boolean isSource(com.google.gson.JsonObject predicate, net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> damage) {
        if (predicate == null) return true;
        Holder<net.minecraft.world.damagesource.DamageType> source = world.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(damage);
        Boolean is = true;
        for (String key : predicate.keySet()) {
            switch (key) {
                case "tags" -> {
                    for (com.google.gson.JsonElement t : predicate.getAsJsonArray("tags")) {
                        com.google.gson.JsonObject tag = t.getAsJsonObject();
                        String id = tag.get("id").getAsString();
                        boolean one = id.startsWith("#");   // 26.3: "#minecraft:is_fire" is a tag; before, every id is one
                        var parsed = com.bestinpack.util.Ids.tryParse(one ? id.substring(1) : id);
                        boolean in = parsed != null && source.is(net.minecraft.tags.TagKey.create(Registries.DAMAGE_TYPE, parsed));
                        //#if MC >= 26.3
                        //$$ if (!one) in = parsed != null && source.is(parsed);
                        //#endif
                        if (in != (!tag.has("expected") || tag.get("expected").getAsBoolean())) return false;
                    }
                }
                case "is_direct" -> { if (!predicate.get(key).getAsBoolean()) return false; }
                default -> is = null;   // who is hitting whom
            }
        }
        return is;
    }
    //#else
    //$$ private void look(Enchantment e) {
    //$$     if (e.isCurse()) return;
    //$$     Option o = new Option(e, e.getMaxLevel());
    //#if MC >= 1.20.5
    //$$     o.efficiency = e == net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY;
    //#else
    //$$     o.efficiency = e == net.minecraft.world.item.enchantment.Enchantments.BLOCK_EFFICIENCY;
    //#endif
    //$$     if (o.efficiency) o.mining[0] = o.level * o.level + 1;
    //$$     add(o, e);
    //$$ }
    //#endif

    private static boolean does(double[] attribute) {
        return attribute[0] != 0 || attribute[1] != 0 || attribute[2] != 1;
    }

    private void add(Option o, Enchantment e) {
        boolean hits = o.hit(o.level, 10) > 10.0001f || does(o.damage) || does(o.speed);
        boolean mines = does(o.mining);
        boolean protects = o.protection(o.level, attack()) > 0 || does(o.armor) || does(o.toughness);
        if (hits) weapon.add(o);
        if (mines) tool.add(o);
        if (protects) worn.add(o);
        if (hits || mines || protects) options.put(e, o);
    }

    /** How many enchantments count, for the log. */
    int size() {
        return options.size();
    }

    // ------------------------------------------------------------------ which ones

    private static double with(double value, List<Option> chosen, java.util.function.Function<Option, double[]> attribute) {
        double add = 0, base = 0, total = 1;
        for (Option o : chosen) {
            double[] v = attribute.apply(o);
            add += v[0];
            base += v[1];
            total *= v[2];
        }
        return (value + add) * (1 + base) * total;
    }

    /** Adds the enchantments that make the most of a piece, one after another, as long as they go together. */
    private static void choose(List<Option> from, ItemStack stack, EquipmentSlot slot, List<Option> chosen, java.util.function.ToDoubleFunction<List<Option>> worth) {
        List<Option> fitting = null;
        for (Option o : from) {
            if (chosen.contains(o) || !o.fits(stack, slot)) continue;
            if (fitting == null) fitting = new ArrayList<>(4);
            fitting.add(o);
        }
        if (fitting == null) return;
        double now = worth.applyAsDouble(chosen);
        while (chosen.size() < MAX_ON_A_PIECE) {
            Option best = null;
            double most = now + 1e-6;
            for (Option o : fitting) {
                if (chosen.contains(o)) continue;
                boolean together = true;
                for (Option c : chosen) if (!o.goesWith(c)) { together = false; break; }
                if (!together) continue;
                chosen.add(o);
                double w = worth.applyAsDouble(chosen);
                chosen.remove(chosen.size() - 1);
                if (w > most) {
                    best = o;
                    most = w;
                }
            }
            if (best == null) return;
            chosen.add(best);
            now = most;
        }
    }

    /** The piece with the enchantments on it; those it already has stay, and a higher level of its own counts. */
    private static ItemStack put(ItemStack stack, List<Option> chosen) {
        if (chosen.isEmpty()) return stack;
        ItemStack piece = stack.copy();
        for (Option o : chosen) piece.enchant(o.enchantment, o.level);
        return piece;
    }

    /** The enchantments on a piece that count, with their levels. */
    private Map<Option, Integer> on(ItemStack piece) {
        Map<Option, Integer> out = new java.util.LinkedHashMap<>();
        //#if MC >= 1.20.5
        for (var e : piece.getEnchantments().entrySet()) {
            Option o = options.get(e.getKey().value());
            if (o != null) out.put(o, e.getIntValue());
        }
        //#else
        //$$ for (Map.Entry<Enchantment, Integer> e : EnchantmentHelper.getEnchantments(piece).entrySet()) {
        //$$     Option o = options.get(e.getKey());
        //$$     if (o != null) out.put(o, e.getValue());
        //$$ }
        //#endif
        return out;
    }

    // ------------------------------------------------------------------ the numbers

    /**
     * What a hit becomes with a piece that has these enchantments. Up to 1.20.6 the game itself is asked, with the whole
     * piece, because that is where mods change the answer (Rogues & Warriors makes Sharpness a part of the weapon's own
     * damage).
     */
    private static float hit(ItemStack piece, Map<Option, Integer> on, float damage) {
        //#if MC >= 1.21
        for (Map.Entry<Option, Integer> e : on.entrySet()) damage = e.getKey().hit(e.getValue(), damage);
        return damage;
        //#elif MC >= 1.20.5
        //$$ return damage + EnchantmentHelper.getDamageBonus(piece, (net.minecraft.world.entity.EntityType<?>) null);
        //#else
        //$$ return damage + EnchantmentHelper.getDamageBonus(piece, net.minecraft.world.entity.MobType.UNDEFINED);
        //#endif
    }

    /** The protection points of a piece with these enchantments, asked for the same way. */
    private static double protection(ItemStack piece, Map<Option, Integer> on, Object source) {
        //#if MC >= 1.21
        double points = 0;
        for (Map.Entry<Option, Integer> e : on.entrySet()) points += e.getKey().protection(e.getValue(), source);
        return points;
        //#else
        //$$ return EnchantmentHelper.getDamageProtection(List.of(piece), (net.minecraft.world.damagesource.DamageSource) source);
        //#endif
    }

    /** A hit of this size is what a piece of armor is measured with. */
    private static final double HIT = 10;

    /**
     * The part of a hit that one piece of armor takes off, in percent: armor and toughness, then the protection of its
     * enchantments, as the game works it out.
     */
    static double blocks(double armor, double toughness, double protection) {
        if (Double.isInfinite(armor)) return armor > 0 ? 100 : 0;
        double points = Math.max(armor * 0.2, Math.min(20, armor - HIT / (2 + toughness / 4)));
        double left = (1 - Math.min(20, points) / 25) * (1 - Math.max(0, Math.min(20, protection)) / 25);
        return (1 - left) * 100;
    }

    private static EquipmentSlot slotOf(Row armor) {
        return switch ((int) armor.value(ItemIndex.A_SLOT)) {
            case 4 -> EquipmentSlot.HEAD;
            case 3 -> EquipmentSlot.CHEST;
            case 2 -> EquipmentSlot.LEGS;
            default -> EquipmentSlot.FEET;
        };
    }

    /** The enchantments that make the most of a piece. */
    private void pick(Row plain, boolean armor, EquipmentSlot slot, Object source, List<Option> chosen) {
        ItemStack stack = plain.stack;
        if (armor) {
            choose(worn, stack, slot, chosen, c -> {
                double points = 0;
                for (Option o : c) points += o.protection(o.level, source);
                // one protection point takes off as much as one point of armor that works in full
                return points + with(or0(plain, ItemIndex.A_ARMOR), c, o -> o.armor) + with(or0(plain, ItemIndex.A_TOUGH), c, o -> o.toughness) / 4;
            });
        } else {
            if (plain.hasValue(ItemIndex.W_DMG)) choose(weapon, stack, slot, chosen, c -> {
                float hit = (float) with(plain.value(ItemIndex.W_DMG), c, o -> o.damage);
                for (Option o : c) hit = o.hit(o.level, hit);
                return hit * with(plain.hasValue(ItemIndex.W_SPEED) ? plain.value(ItemIndex.W_SPEED) : 1, c, o -> o.speed);
            });
            if (plain.hasValue(ItemIndex.W_MINING)) choose(tool, stack, slot, chosen, c -> with(0, c, o -> o.mining));
        }
    }

    /**
     * The row of a piece in the table with enchantments. {@code extra} is the position of the column the plain table
     * does not have (what the piece blocks), or -1.
     */
    Row row(Table table, Row plain, int extra) {
        boolean armor = table.category == Category.ARMOR;
        ItemStack stack = plain.stack;
        EquipmentSlot slot = armor ? slotOf(plain) : EquipmentSlot.MAINHAND;
        Object source = attack();
        List<Option> chosen = new ArrayList<>(2);
        ItemStack piece = stack;
        Map<Option, Integer> on = Map.of();
        try {
            pick(plain, armor, slot, source, chosen);
            piece = put(stack, chosen);
            on = on(piece);
        } catch (Throwable t) {
            BestInPack.LOGGER.debug("{} cannot be enchanted here", plain.id, t);
            piece = stack;
        }
        Row row = new Row(plain, piece, table.columns.size());
        for (int i = 0; i < plain.values.length; i++) {
            int to = extra >= 0 && i >= extra ? i + 1 : i;
            row.values[to] = plain.values[i];
            row.texts[to] = plain.texts[i];
        }
        row.before = row.values.clone();
        if (armor) row.before[extra] = blocks(or0(plain, ItemIndex.A_ARMOR), or0(plain, ItemIndex.A_TOUGH), 0);

        try {
            numbers(row, plain, piece, slot, extra, on, source);
        } catch (Throwable t) {
            BestInPack.LOGGER.debug("The numbers of an enchanted {} cannot be read", plain.id, t);
            on = Map.of();
            System.arraycopy(row.before, 0, row.values, 0, row.values.length);
        }

        StringBuilder names = new StringBuilder();
        for (Map.Entry<Option, Integer> e : on.entrySet()) names.append(names.isEmpty() ? "" : ", ").append(e.getKey().name(e.getValue()));
        row.with = names.toString();
        if (plain.game != null) {
            // Which numbers the modpack set (overrides.json) is what it was; what enchantments add is not the modpack's.
            row.game = row.values.clone();
            for (int i = 0; i < plain.values.length; i++) if (plain.changed(i)) row.game[shifted(i, extra)] = plain.game[i];
        }
        plain.enchanted = row;
        return row;
    }

    /** What the enchantments on a piece make of its numbers. */
    private static void numbers(Row row, Row plain, ItemStack piece, EquipmentSlot slot, int extra, Map<Option, Integer> on, Object source) {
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
                    damage += hit(piece, on, (float) damage) - (float) damage;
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
                    on.isEmpty() ? 0 : protection(piece, on, source));
        }
    }

    private static int shifted(int column, int extra) {
        return extra >= 0 && column >= extra ? column + 1 : column;
    }

    private static double or0(Row r, int column) {
        return r.hasValue(column) ? r.value(column) : 0;
    }
}
