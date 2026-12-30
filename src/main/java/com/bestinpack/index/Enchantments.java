package com.bestinpack.index;

import com.bestinpack.BestInPack;
//#if MC >= 1.21
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.Holder;
//#endif
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The enchantments of a world that change a number of the armor and weapon tables: what a sword hits for (Sharpness), how
 * much a chestplate blocks (Protection), how fast a pickaxe mines (Efficiency) – and whatever other mods add that does the
 * same. Most always work, for weapons also some that only do sometimes: Smite against undead makes a fast sword overtake a
 * strong axe. Protections that only work sometimes are left out: Fire Protection adds the same to every piece and says
 * nothing about which is better, and with Feather Falling any boots would beat a chestplate. Read once for an index, one
 * enchantment in each step. Which of them count, and at which level, is the part of {@link Enchanted}.
 */
final class Enchantments {

    //#if MC >= 1.21
    /** One thing an enchantment does to a hit, and what has to be met for it (as the game's data has it; null = nothing). */
    record Effect(net.minecraft.world.item.enchantment.effects.EnchantmentValueEffect does, JsonElement requirement) {}
    //#endif

    /** What an enchantment adds to the attributes at a level, each as {added, multiplies the base, multiplies the total}. */
    static final class Adds {
        final double[] damage = {0, 0, 1}, speed = {0, 0, 1}, mining = {0, 0, 1}, armor = {0, 0, 1}, toughness = {0, 0, 1};
    }

    /** An enchantment that changes a number of the tables. */
    static final class Option {
        //#if MC >= 1.21
        final Holder<Enchantment> enchantment;
        /** What it does to a hit of its owner, and what it takes off a hit its wearer gets. */
        List<Effect> hit = List.of(), protection = List.of();
        //#else
        //$$ final Enchantment enchantment;
        //$$ boolean efficiency;
        //#endif
        final String id;
        /** The highest level it has in this pack. */
        final int top;
        /** What it changes: damage or attack speed, mining speed, what armor blocks (that one always). */
        boolean hits, mines, protects;
        /** The kind of hit it needs to do more damage; null when any plain one will do. */
        Case dealt;
        /** Some piece of the armor table, of the weapon table can have it. */
        boolean inArmor, inWeapons;

        //#if MC >= 1.21
        Option(Holder<Enchantment> enchantment, String id, int top) {
        //#else
        //$$ Option(Enchantment enchantment, String id, int top) {
        //#endif
            this.enchantment = enchantment;
            this.id = id;
            this.top = top;
        }

        /** True when it does something for a table all the time, false when it does only sometimes (or nothing). */
        boolean always(boolean armor) {
            return armor ? protects : hits && dealt == null || mines;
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

        String name() {
            //#if MC >= 1.21
            return plain(enchantment.value().description().getString());
            //#else
            //$$ return plain(Component.translatable(enchantment.getDescriptionId()).getString());
            //#endif
        }

        /**
         * What it does, in the words of the mod it is from (or of one that describes them all): the key of its name with
         * ".desc" is what mods have agreed on for that. "" when nobody says anything, or only with numbers to be put in.
         */
        String description() {
            //#if MC >= 1.21
            String key = enchantment.value().description().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t ? t.getKey()
                    : "enchantment." + id.replace(':', '.').replace('/', '.');
            //#else
            //$$ String key = enchantment.getDescriptionId();
            //#endif
            for (String end : new String[]{".desc", ".description"}) {
                if (!Language.getInstance().has(key + end)) continue;
                String text = Language.getInstance().getOrDefault(key + end);
                if (!text.contains("%")) return plain(text).trim();
            }
            return "";
        }

        /** The name with the level, the way the game writes it: no level for one that only has the first. */
        String name(int level) {
            return level == 1 && top == 1 ? name() : name() + " " + levelText(level);
        }

        /** What a hit becomes with it. */
        float hit(int level, float damage, Case c) {
            //#if MC >= 1.21
            for (Effect e : hit) if (c.meets(this, e)) damage = e.does().process(level, RANDOM, damage);
            return damage;
            //#elif MC >= 1.20.5
            //$$ return damage + enchantment.getDamageBonus(level, c.target);
            //#else
            //$$ return damage + enchantment.getDamageBonus(level, c.target);
            //#endif
        }

        /** Its protection points against a hit (in the game itself, each takes off 4 %). */
        float protection(int level, Case c) {
            //#if MC >= 1.21
            float points = 0;
            for (Effect e : protection) if (c.meets(this, e)) points = e.does().process(level, RANDOM, points);
            return points;
            //#else
            //$$ return enchantment.getDamageProtection(level, c.source());
            //#endif
        }

        /** What it adds to the attributes at a level. */
        Adds adds(int level) {
            Adds out = new Adds();
            //#if MC >= 1.21
            for (var a : enchantment.value().getEffects(net.minecraft.world.item.enchantment.EnchantmentEffectComponents.ATTRIBUTES)) {
                var attribute = a.attribute().value();
                double[] v = attribute == ItemIndex.ATTACK_DAMAGE.value() ? out.damage : attribute == ItemIndex.ATTACK_SPEED.value() ? out.speed
                        : attribute == ItemIndex.MINING_EFFICIENCY.value() ? out.mining : attribute == ItemIndex.ARMOR.value() ? out.armor
                        : attribute == ItemIndex.TOUGHNESS.value() ? out.toughness : null;
                if (v == null) continue;
                double amount = a.amount().calculate(level);
                switch (a.operation()) {
                    case ADD_VALUE -> v[0] += amount;
                    case ADD_MULTIPLIED_BASE -> v[1] += amount;
                    case ADD_MULTIPLIED_TOTAL -> v[2] *= 1 + amount;
                }
            }
            //#else
            //$$ if (efficiency) out.mining[0] = level * level + 1;
            //#endif
            return out;
        }
    }

    /**
     * The kind of hit the numbers are for: any plain one, or the one an enchantment needs – against undead for Smite.
     * Enchantments that need another kind do not count in it.
     */
    static final class Case {
        /** The enchantment that needs it; null for a plain hit. What it needs besides (luck, rain…) is taken as given. */
        final Option owner;
        /** True for a hit the player takes, false for one the player deals. */
        private final boolean taken;
        private final Supplier<DamageSource> source;
        /** Who is hit; null (or no kind of mob in particular) = anybody. */
        //#if MC >= 1.20.5
        private final EntityType<?> target;
        //#else
        //$$ private final net.minecraft.world.entity.MobType target;
        //#endif
        //#if MC >= 1.21
        private final Map<Effect, Boolean> met = new IdentityHashMap<>();
        //#endif

        //#if MC >= 1.20.5
        Case(Option owner, boolean taken, Supplier<DamageSource> source, EntityType<?> target) {
        //#else
        //$$ Case(Option owner, boolean taken, Supplier<DamageSource> source, net.minecraft.world.entity.MobType target) {
        //#endif
            this.owner = owner;
            this.taken = taken;
            this.source = source;
            this.target = target;
        }

        DamageSource source() {
            return source.get();
        }

        //#if MC < 1.21
        //$$ /** Who is hit, for the game's own functions. */
        //#if MC >= 1.20.5
        //$$ EntityType<?> target() {
        //#else
        //$$ net.minecraft.world.entity.MobType target() {
        //#endif
        //$$     return target;
        //$$ }
        //#else
        /** True when something an enchantment does counts for this kind of hit. */
        boolean meets(Option o, Effect e) {
            if (e.requirement() == null) return true;
            Boolean is = met.get(e);
            if (is == null) {
                is = Enchantments.met(e.requirement(), this);
                if (is == null) is = o == owner;
                met.put(e, is);
            }
            return is;
        }
        //#endif
    }

    //#if MC >= 1.21
    /** For effects that roll dice: always the same roll. */
    private static final net.minecraft.util.RandomSource RANDOM = net.minecraft.util.RandomSource.create(0);
    private Iterator<? extends Holder<Enchantment>> left;
    //#else
    //$$ private Iterator<Enchantment> left;
    //#endif
    /** Only while the enchantments are read: an index must not keep a world in memory the player has left. */
    private Level world;
    /** The highest levels of the enchanted books in the creative inventory. */
    private Map<Enchantment, Integer> books;

    /** Those that count, by the enchantment and in the order of the game. */
    private final Map<Enchantment, Option> byEnchantment = new IdentityHashMap<>();
    final List<Option> options = new ArrayList<>();
    /** A plain hit the player deals, and one the player takes. */
    final Case plainDealt, plainTaken;
    //#if MC >= 1.21
    /** The player's own type of entity. */
    private static EntityType<?> player;
    //#endif

    Enchantments(Level world, Map<Enchantment, Integer> books) {
        this.world = world;
        this.books = books;
        //#if MC >= 1.21
        // asked from the player, because the constant for it moved to another class in 26.2
        Player self = net.minecraft.client.Minecraft.getInstance().player;
        if (self != null) player = self.getType();
        this.left = world.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements().iterator();
        var types = world.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE);
        DamageSource dealt = new DamageSource(types.getOrThrow(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK));
        DamageSource taken = new DamageSource(types.getOrThrow(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK));
        plainDealt = new Case(null, false, () -> dealt, null);
        plainTaken = new Case(null, true, () -> taken, null);
        //#else
        //$$ this.left = BuiltInRegistries.ENCHANTMENT.iterator();
        //#if MC >= 1.20.5
        //$$ plainDealt = new Case(null, false, Enchantments::attack, null);
        //$$ plainTaken = new Case(null, true, Enchantments::attack, null);
        //#else
        //$$ plainDealt = new Case(null, false, Enchantments::attack, net.minecraft.world.entity.MobType.UNDEFINED);
        //$$ plainTaken = new Case(null, true, Enchantments::attack, net.minecraft.world.entity.MobType.UNDEFINED);
        //#endif
        //#endif
    }

    //#if MC < 1.21
    //$$ /** A plain hit of a mob. Made when it is asked for, because it holds the player of right now. */
    //$$ private static DamageSource attack() {
    //$$     net.minecraft.client.Minecraft client = net.minecraft.client.Minecraft.getInstance();
    //$$     Player player = client.player;
    //#if MC >= 1.19.4
    //$$     return player != null ? client.level.damageSources().mobAttack(player) : client.level.damageSources().generic();
    //#else
    //$$     return player != null ? DamageSource.mobAttack(player) : DamageSource.GENERIC;
    //#endif
    //$$ }
    //#endif

    /** Looks at the next enchantment of the game; false when all were looked at. */
    boolean step() {
        if (!left.hasNext()) {
            world = null;
            books = null;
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

    int size() {
        return options.size();
    }

    /** The enchantments a piece can have, of those that change a number of its table. Asked once for every row. */
    Option[] fitting(Row plain, boolean armor, EquipmentSlot slot) {
        if (plain.fitting != null) return plain.fitting;
        List<Option> out = new ArrayList<>(4);
        for (Option o : options) {
            if (!(armor ? o.protects : o.hits || o.mines) || !o.fits(plain.stack, slot)) continue;
            out.add(o);
            if (armor) o.inArmor = true;
            else o.inWeapons = true;
        }
        return plain.fitting = out.toArray(new Option[0]);
    }

    Option get(Enchantment e) {
        return byEnchantment.get(e);
    }

    /**
     * The highest level of an enchantment in this pack. Mods that raise it (or lower it: Apothic Enchanting's config does
     * both) do not always tell the enchantment, but the game's own enchanted books in the creative inventory go up to it.
     */
    private int top(Enchantment e, String id, int says) {
        Integer book = books == null ? null : books.get(e);
        if (book == null || book == says) return says;
        //#if MC >= 1.21
        boolean listedByTheGame = true;
        //#else
        //$$ // The game only lists the books of its own kinds of enchantments; what a mod lists itself may stop earlier.
        //$$ boolean listedByTheGame = id.startsWith("minecraft:");
        //#endif
        return book > says || listedByTheGame ? book : says;
    }

    /** True when an enchantment raises an attribute. One that lowers it (more damage for less armor) is never the best. */
    private static boolean raises(double[] attribute) {
        return (10 + attribute[0]) * (1 + attribute[1]) * attribute[2] > 10.0001;
    }

    //#if MC >= 1.21
    private void look(Holder<Enchantment> holder) {
        Enchantment e = holder.value();
        if (holder.is(net.minecraft.tags.EnchantmentTags.CURSE)) return;
        String id = holder.getRegisteredName();
        Option o = new Option(holder, id, top(e, id, e.getMaxLevel()));
        o.hit = effects(e, net.minecraft.world.item.enchantment.EnchantmentEffectComponents.DAMAGE);
        o.protection = effects(e, net.minecraft.world.item.enchantment.EnchantmentEffectComponents.DAMAGE_PROTECTION);
        add(o, e);
    }

    /** What an enchantment does of one kind. */
    private List<Effect> effects(Enchantment e,
            net.minecraft.core.component.DataComponentType<List<net.minecraft.world.item.enchantment.ConditionalEffect<net.minecraft.world.item.enchantment.effects.EnchantmentValueEffect>>> kind) {
        var effects = e.getEffects(kind);
        if (effects.isEmpty()) return List.of();
        List<Effect> out = new ArrayList<>(1);
        JsonArray json = null;
        for (int i = 0; i < effects.size(); i++) {
            JsonElement requirement = null;
            if (effects.get(i).requirements().isPresent()) {
                // What an effect requires is read from its JSON: the same words in every game version, where the classes
                // behind them change.
                if (json == null) {
                    json = Enchantment.DIRECT_CODEC.encodeStart(world.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), e)
                            .result().orElseThrow().getAsJsonObject().getAsJsonObject("effects").getAsJsonArray(BuiltInRegistries.ENCHANTMENT_EFFECT_COMPONENT_TYPE.getKey(kind).toString());
                }
                requirement = json.get(i).getAsJsonObject().get("requirements");
            }
            out.add(new Effect(effects.get(i).effect(), requirement));
        }
        return out;
    }
    //#else
    //$$ private void look(Enchantment e) {
    //$$     if (e.isCurse()) return;
    //$$     String id = String.valueOf(BuiltInRegistries.ENCHANTMENT.getKey(e));
    //$$     Option o = new Option(e, id, top(e, id, e.getMaxLevel()));
    //#if MC >= 1.20.5
    //$$     o.efficiency = e == net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY;
    //#else
    //$$     o.efficiency = e == net.minecraft.world.item.enchantment.Enchantments.BLOCK_EFFICIENCY;
    //#endif
    //$$     add(o, e);
    //$$ }
    //#endif

    /** Finds out what an enchantment changes and when, and keeps it if it changes anything. */
    private void add(Option o, Enchantment e) {
        Adds adds = o.adds(o.top);
        o.mines = raises(adds.mining);
        o.hits = o.hit(o.top, 10, plainDealt) > 10.0001f || raises(adds.damage) || raises(adds.speed);
        o.protects = o.protection(o.top, plainTaken) > 0 || raises(adds.armor) || raises(adds.toughness);
        try {
            Case c = o.hits ? null : whenDealt(o);
            if (c != null && o.hit(o.top, 10, c) > 10.0001f) {
                o.hits = true;
                o.dealt = c;
            }
        } catch (Throwable t) {
            // A mod's enchantment may not expect the hits it is asked about: then only what always works is known of it.
            BestInPack.LOGGER.debug("When {} works could not be found out", o.id, t);
        }
        if (!o.hits && !o.mines && !o.protects) return;
        byEnchantment.put(e, o);
        options.add(o);
    }

    /** The hit an enchantment needs to do more damage, for one that does not always; null when there is none. */
    private Case whenDealt(Option o) {
        //#if MC >= 1.21
        if (o.hit.isEmpty()) return null;
        // A mob it works against, where that is what it takes: the first one, or when it does more to some than to others the
        // one it does the most to…
        java.util.Set<JsonElement> kinds = new java.util.HashSet<>();
        for (Effect e : o.hit) if (namesMobs(e.requirement())) kinds.add(e.requirement());
        Case best = null, maybe = null;
        float most = 0;
        if (!kinds.isEmpty()) for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            Case c = new Case(o, false, plainDealt.source, type);
            boolean sure = false;
            for (Effect e : o.hit) {
                Boolean is = met(e.requirement(), c);
                sure |= Boolean.TRUE.equals(is);
                if (is == null && maybe == null) maybe = c;
            }
            if (!sure) continue;
            if (kinds.size() == 1) return c;
            float hit = o.hit(o.top, 10, c);
            if (best != null && hit <= most) continue;
            best = c;
            most = hit;
        }
        // …otherwise whatever else it takes.
        return best != null ? best : maybe != null ? maybe : new Case(o, false, plainDealt.source, null);
        //#elif MC >= 1.20.5
        //$$ Case best = null;
        //$$ float most = 0;
        //$$ for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
        //$$     float bonus = o.enchantment.getDamageBonus(o.top, type);
        //$$     if (bonus <= most) continue;
        //$$     most = bonus;
        //$$     best = new Case(o, false, plainDealt.source, type);
        //$$ }
        //$$ return best;
        //#else
        //$$ Case best = null;
        //$$ float most = 0;
        //$$ for (net.minecraft.world.entity.MobType type : new net.minecraft.world.entity.MobType[]{net.minecraft.world.entity.MobType.UNDEAD, net.minecraft.world.entity.MobType.ARTHROPOD,
        //$$         net.minecraft.world.entity.MobType.ILLAGER, net.minecraft.world.entity.MobType.WATER}) {
        //$$     float bonus = o.enchantment.getDamageBonus(o.top, type);
        //$$     if (bonus <= most) continue;
        //$$     most = bonus;
        //$$     best = new Case(o, false, plainDealt.source, type);
        //$$ }
        //$$ return best;
        //#endif
    }

    // ------------------------------------------------------------------ what an enchantment requires

    //#if MC >= 1.21
    /** True when a requirement says what kind of mob is hit. */
    private static boolean namesMobs(JsonElement requirement) {
        if (requirement == null) return false;
        if (requirement.isJsonArray()) {
            for (JsonElement e : requirement.getAsJsonArray()) if (namesMobs(e)) return true;
            return false;
        }
        if (!requirement.isJsonObject()) return false;
        JsonObject r = requirement.getAsJsonObject();
        if (r.has("predicate") && r.get("predicate").isJsonObject() && entityType(r.getAsJsonObject("predicate")) != null) return true;
        return namesMobs(r.get("terms")) || namesMobs(r.get("term"));
    }

    /** The kind of entity a predicate asks for ("#minecraft:sensitive_to_smite"), or null. */
    private static JsonElement entityType(JsonObject predicate) {
        JsonElement type = predicate.get("type");
        return type != null ? type : predicate.get("minecraft:entity_type");   // from 26.2 on
    }

    /** Whether a kind of hit meets a requirement; null when that depends on something else (luck, the weather…). */
    private static Boolean met(JsonElement requirement, Case c) {
        if (requirement == null || requirement.isJsonNull()) return true;
        if (requirement.isJsonArray()) return all(requirement.getAsJsonArray(), c);
        if (!requirement.isJsonObject()) return null;
        JsonObject r = requirement.getAsJsonObject();
        JsonElement type = r.has("condition") ? r.get("condition") : r.get("type");
        if (type == null || !type.isJsonPrimitive()) return null;
        String kind = type.getAsString();
        kind = kind.substring(kind.indexOf(':') + 1);
        switch (kind) {
            case "all_of" -> { return r.has("terms") && r.get("terms").isJsonArray() ? all(r.getAsJsonArray("terms"), c) : null; }
            case "any_of" -> {
                if (!r.has("terms") || !r.get("terms").isJsonArray()) return null;
                Boolean any = false;
                for (JsonElement t : r.getAsJsonArray("terms")) {
                    Boolean m = met(t, c);
                    if (Boolean.TRUE.equals(m)) return true;
                    if (m == null) any = null;
                }
                return any;
            }
            case "inverted" -> {
                Boolean m = met(r.get("term"), c);
                return m == null ? null : !m;
            }
            case "damage_source_properties" -> { return !r.has("predicate") || isSource(r.getAsJsonObject("predicate"), c); }
            case "entity_properties" -> {
                if (!r.has("predicate")) return true;
                // One of the two is the player: who is hit ("this") by a hit that is taken, who hits by one that is dealt.
                boolean victim = !r.has("entity") || r.get("entity").getAsString().equals("this");
                return isEntity(r.getAsJsonObject("predicate"), victim == c.taken ? player : victim ? c.target : null);
            }
            default -> { return null; }
        }
    }

    private static Boolean all(JsonArray terms, Case c) {
        Boolean all = true;
        for (JsonElement t : terms) {
            Boolean m = met(t, c);
            if (Boolean.FALSE.equals(m)) return false;
            if (m == null) all = null;
        }
        return all;
    }

    private static Boolean isEntity(JsonObject predicate, EntityType<?> type) {
        JsonElement asked = entityType(predicate);
        if (asked == null) return predicate.keySet().isEmpty() ? true : null;
        Boolean is = type == null ? null : isType(asked, type);
        // What else is asked (what it wears, where it stands…) is not known.
        return Boolean.TRUE.equals(is) && predicate.keySet().size() > 1 ? null : is;
    }

    private static Boolean isType(JsonElement asked, EntityType<?> type) {
        if (asked.isJsonArray()) {
            Boolean any = false;
            for (JsonElement one : asked.getAsJsonArray()) {
                Boolean is = isType(one, type);
                if (Boolean.TRUE.equals(is)) return true;
                if (is == null) any = null;
            }
            return any;
        }
        if (!asked.isJsonPrimitive()) return null;
        String name = asked.getAsString();
        boolean tag = name.startsWith("#");
        var id = com.bestinpack.util.Ids.tryParse(tag ? name.substring(1) : name);
        if (id == null) return null;
        if (tag) return BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(type).is(net.minecraft.tags.TagKey.create(Registries.ENTITY_TYPE, id));
        return id.equals(BuiltInRegistries.ENTITY_TYPE.getKey(type));
    }

    /** Whether the damage of a hit is like this: its tags, and that it is direct (no arrow, no explosion). */
    private static Boolean isSource(JsonObject predicate, Case c) {
        Holder<net.minecraft.world.damagesource.DamageType> source = c.source().typeHolder();
        Boolean is = true;
        for (String key : predicate.keySet()) {
            switch (key) {
                case "tags" -> {
                    for (JsonElement t : predicate.getAsJsonArray("tags")) {
                        JsonObject tag = t.getAsJsonObject();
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
                case "is_direct" -> {
                    if (!predicate.get(key).getAsBoolean()) return false;
                }
                default -> is = null;   // who is hitting whom
            }
        }
        return is;
    }
    //#endif

    // ------------------------------------------------------------------ levels

    /** Without the colours a mod may have put into it: here, colours say something else. */
    private static String plain(String text) {
        return net.minecraft.ChatFormatting.stripFormatting(text);
    }

    private static final String[] ROMAN = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X",
            "XI", "XII", "XIII", "XIV", "XV", "XVI", "XVII", "XVIII", "XIX", "XX"};

    /** A level the way the game writes it. The game itself only has words for the first ten; some mods add more, in colour. */
    static String levelText(int level) {
        String key = "enchantment.level." + level;
        if (Language.getInstance().has(key)) return plain(Language.getInstance().getOrDefault(key));
        return level >= 1 && level <= ROMAN.length ? ROMAN[level - 1] : String.valueOf(level);
    }
}
