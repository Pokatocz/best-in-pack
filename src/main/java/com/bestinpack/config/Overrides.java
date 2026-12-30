package com.bestinpack.config;

import com.bestinpack.BestInPack;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What a modpack author decides instead of the game: numbers of single items ("values") and the items that lead a
 * ranking ("top"). Stored as config/bestinpack/overrides.json, next to bestinpack.json, and read as leniently. The
 * mod writes the file only when there is none – what an author wrote is never touched.
 */
public final class Overrides {

    /** A number an author set: the value itself ('='), or a change of the game's value ('+' adds, 'x' multiplies). */
    public record Change(char op, double amount) {
        public double apply(double game) {
            return switch (op) {
                case '+' -> game + amount;
                case 'x' -> game * amount;
                default -> amount;
            };
        }

        /** True when the change needs a value of the game to start from. */
        public boolean relative() {
            return op != '=';
        }
    }

    /** The rankings an item can lead, as the tooltip line names them. */
    public static final List<String> GROUPS = List.of("food", "helmets", "chestplates", "leggings", "boots",
            "weapons", "pickaxes", "axes", "shovels", "hoes", "fuels");

    /**
     * The number columns of the four tabs, by key. Kept here (and compared with the tables by the self-test) so that
     * reading the file never has to load the item index.
     */
    public static final Set<String> COLUMNS = Set.of("hunger", "saturation", "total", "eat_time", "hunger_per_sec",
            "armor", "toughness", "knockback", "durability", "enchantability",
            "score", "damage", "speed", "dps", "mining",
            "burn_time", "smelts", "smelts_stack");

    /** Columns that have no meaning below zero: a speed, a time, a durability. */
    public static final Set<String> NOT_NEGATIVE = Set.of("eat_time", "durability", "enchantability", "speed", "mining",
            "burn_time", "smelts", "smelts_stack");

    /** Other words an author may use for a ranking. */
    private static final Map<String, String> GROUP_ALIASES = Map.ofEntries(
            Map.entry("foods", "food"), Map.entry("fuel", "fuels"),
            Map.entry("helmet", "helmets"), Map.entry("head", "helmets"),
            Map.entry("chestplate", "chestplates"), Map.entry("chest", "chestplates"),
            Map.entry("legging", "leggings"), Map.entry("legs", "leggings"),
            Map.entry("boot", "boots"), Map.entry("feet", "boots"),
            Map.entry("weapon", "weapons"), Map.entry("swords", "weapons"), Map.entry("sword", "weapons"),
            Map.entry("pickaxe", "pickaxes"), Map.entry("axe", "axes"), Map.entry("shovel", "shovels"), Map.entry("hoe", "hoes"));

    private static final String TEMPLATE = """
            {
              "showMarks": true,
              "values": {},
              "top": {}
            }
            """;

    /** Numbers and places set here are shown as such: another colour, a line in the tooltip. */
    public boolean showMarks = true;
    /** item id → column key → the change. */
    private final Map<String, Map<String, Change>> values = new HashMap<>();
    /** ranking (group key) → item id → position in the author's list, 0 = first. */
    private final Map<String, Map<String, Integer>> top = new HashMap<>();
    /** What the file says that cannot be used (unknown column, bad number…), for the log and the screen. */
    public final List<String> problems = new ArrayList<>();
    /** Changes with the content of the file – a different one means the rankings have to be made again. */
    private String signature = "";
    /** The file is no JSON. */
    private boolean unreadable;

    private static Overrides instance;
    /** How the file looked when it was last read ({@link Config#look}). */
    static String known = "";

    public static Path path() {
        return Config.dir().resolve("overrides.json");
    }

    public static Overrides get() {
        if (instance == null) instance = load();
        return instance;
    }

    /** Reads the file again; called together with {@link Config#reload()}. */
    public static Overrides reload() {
        instance = load();
        return instance;
    }

    /** Makes sure the file is there to be edited. Deleting it means that nothing is set any more. */
    public static void ensureFile() {
        if (instance == null || !Files.exists(path())) reload();
    }

    /**
     * Reads the file after it was edited. One that cannot be read leaves the numbers and places as they were, and is
     * named; the rankings are not made without them in between.
     */
    static void takeOver() {
        Overrides before = get(), now = load();
        if (!now.unreadable) instance = now;
        else if (!known.isEmpty()) {   // otherwise it is asked for again
            before.problems.clear();
            before.problems.addAll(now.problems);
        }
    }

    public String signature() {
        return signature;
    }

    public boolean isEmpty() {
        return values.isEmpty() && top.isEmpty();
    }

    /** The numbers set for an item, by column key; null when there are none. */
    public Map<String, Change> valuesOf(String itemId) {
        return values.get(itemId);
    }

    /** The position of an item in the author's list for a ranking (0 = first), or null when it is not listed. */
    public Integer placeIn(String groupKey, String itemId) {
        Map<String, Integer> list = top.get(groupKey);
        return list == null ? null : list.get(itemId);
    }

    /** Every item id the file names, for the "not in this game" line of the log. */
    public Set<String> itemIds() {
        Set<String> ids = new java.util.TreeSet<>(values.keySet());
        for (Map<String, Integer> list : top.values()) ids.addAll(list.keySet());
        return ids;
    }

    private static Overrides load() {
        Overrides o = new Overrides();
        Path p = path();
        try {
            if (!Files.exists(p)) {
                Files.createDirectories(p.getParent());
                Files.writeString(p, TEMPLATE);
            }
        } catch (IOException e) {
            BestInPack.LOGGER.warn("Could not write {}", p, e);
            return o;
        }
        known = Config.look(p);
        JsonObject json;
        try {
            o.signature = Files.readString(p); // the text itself: a length and a hash can be the same for two files
            json = SettingsFile.parse(o.signature);
        } catch (Exception e) {
            // The author's file is left as it is – it is theirs to fix.
            if (Config.again(e)) known = "";
            o.unreadable = true;
            o.problem(Config.cannotBeRead(e));
            return o;
        }
        for (String key : json.keySet()) {
            switch (key) {
                case "showMarks" -> o.showMarks = readBool(o, json.get(key));
                case "values" -> o.readValues(json.get(key));
                case "top" -> o.readTop(json.get(key));
                default -> o.problem("unknown entry \"" + key + "\" (known: showMarks, values, top)");
            }
        }
        if (!o.isEmpty()) {
            int numbers = 0, placed = 0;
            for (Map<String, Change> m : o.values.values()) numbers += m.size();
            for (Map<String, Integer> m : o.top.values()) placed += m.size();
            BestInPack.LOGGER.info("overrides.json: {} numbers of {} items, {} items placed on top of {} rankings{}", numbers, o.values.size(),
                    placed, o.top.size(), o.problems.isEmpty() ? "" : ", " + o.problems.size() + " problems");
        }
        return o;
    }

    private void problem(String what) {
        problems.add(what);
        BestInPack.LOGGER.warn("overrides.json: {}", what);
    }

    private static boolean readBool(Overrides o, JsonElement e) {
        try {
            if (e.getAsJsonPrimitive().isBoolean()) return e.getAsBoolean();
            String s = e.getAsString().trim().toLowerCase(Locale.ROOT);
            if (s.equals("true") || s.equals("false")) return Boolean.parseBoolean(s);
        } catch (Exception ignored) {}
        o.problem("\"showMarks\" should be true or false");
        return true;
    }

    /** "minecraft:Stone_Sword" → "minecraft:stone_sword", "apple" → "minecraft:apple"; null when it is no item id. */
    static String itemId(String raw) {
        if (raw == null) return null;
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty() || s.indexOf(' ') >= 0) return null;
        return s.indexOf(':') < 0 ? "minecraft:" + s : s;
    }

    private void readValues(JsonElement e) {
        if (e == null || !e.isJsonObject()) {
            problem("\"values\" should look like { \"mod:item\": { \"dps\": 20 } }");
            return;
        }
        for (Map.Entry<String, JsonElement> item : e.getAsJsonObject().entrySet()) {
            String id = itemId(item.getKey());
            if (id == null) {
                problem("\"" + item.getKey() + "\" in \"values\" is not an item id like \"minecraft:apple\"");
                continue;
            }
            if (!item.getValue().isJsonObject()) {
                problem("the numbers of " + id + " should look like { \"dps\": 20 }");
                continue;
            }
            for (Map.Entry<String, JsonElement> col : item.getValue().getAsJsonObject().entrySet()) {
                String key = col.getKey().trim().toLowerCase(Locale.ROOT).replace(' ', '_');
                if (!COLUMNS.contains(key)) {
                    problem("unknown column \"" + col.getKey() + "\" for " + id + " (columns: " + String.join(", ", new java.util.TreeSet<>(COLUMNS)) + ")");
                    continue;
                }
                Change change = change(col.getValue());
                if (change == null) {
                    problem("\"" + key + "\" of " + id + " should be a number like 20, or a change like \"+5\", \"x1.5\" or \"+20%\", found " + col.getValue());
                    continue;
                }
                // A set or multiplied value below zero; what "-5" leaves of a small number stops at 0 when it is applied.
                if (change.op() != '+' && change.amount() < 0 && NOT_NEGATIVE.contains(key)) {
                    problem("\"" + key + "\" of " + id + " cannot be below 0, found " + col.getValue());
                    continue;
                }
                values.computeIfAbsent(id, k -> new LinkedHashMap<>()).put(key, change);
            }
        }
    }

    /** 20 → set to 20; "+5" / "-5" → add; "x1.5" / "*1.5" → multiply; "150%" → ×1.5; "+20%" / "-20%" → ×1.2 / ×0.8. */
    static Change change(JsonElement e) {
        try {
            if (e == null || !e.isJsonPrimitive()) return null;
            if (e.getAsJsonPrimitive().isNumber()) return finite('=', e.getAsDouble());
            String s = e.getAsString().trim().toLowerCase(Locale.ROOT).replace(" ", "").replace(',', '.');
            if (s.isEmpty()) return null;
            boolean percent = s.endsWith("%");
            if (percent) s = s.substring(0, s.length() - 1);
            char first = s.charAt(0);
            if (first == 'x' || first == '*' || first == '×') {
                if (percent) return null;
                return finite('x', Double.parseDouble(s.substring(1)));
            }
            if (first == '+' || first == '-') {
                double v = Double.parseDouble(s);
                return percent ? finite('x', 1 + v / 100.0) : finite('+', v);
            }
            double v = Double.parseDouble(s);
            return percent ? finite('x', v / 100.0) : finite('=', v);
        } catch (Exception ex) {
            return null;
        }
    }

    private static Change finite(char op, double v) {
        return Double.isNaN(v) || Double.isInfinite(v) ? null : new Change(op, v);
    }

    private void readTop(JsonElement e) {
        if (e == null || !e.isJsonObject()) {
            problem("\"top\" should look like { \"weapons\": [\"mod:best_item\", \"mod:second_item\"] }");
            return;
        }
        for (Map.Entry<String, JsonElement> list : e.getAsJsonObject().entrySet()) {
            String group = list.getKey().trim().toLowerCase(Locale.ROOT);
            group = GROUP_ALIASES.getOrDefault(group, group);
            if (!GROUPS.contains(group)) {
                problem("unknown ranking \"" + list.getKey() + "\" in \"top\" (rankings: " + String.join(", ", GROUPS) + ")");
                continue;
            }
            List<String> ids = new ArrayList<>();
            JsonElement value = list.getValue();
            if (value != null && value.isJsonArray()) {
                // Entry by entry: one that is no text (a null, a list) is named and the ids around it still count.
                int bad = 0;
                for (JsonElement x : value.getAsJsonArray()) {
                    if (x != null && x.isJsonPrimitive()) ids.add(x.getAsString());
                    else bad++;
                }
                if (bad > 0) problem("\"" + group + "\" in \"top\" has " + bad + (bad == 1 ? " entry that is" : " entries that are") + " no item id");
            } else if (value != null && value.isJsonPrimitive()) {
                ids.add(value.getAsString());
            } else {
                problem("\"" + group + "\" in \"top\" should be a list of item ids like [\"mod:best_item\", \"mod:second_item\"]");
                continue;
            }
            Map<String, Integer> places = top.computeIfAbsent(group, k -> new LinkedHashMap<>());
            for (String raw : ids) {
                String id = itemId(raw);
                if (id == null) {
                    problem("\"" + raw + "\" in the top of " + group + " is not an item id like \"minecraft:apple\"");
                    continue;
                }
                places.putIfAbsent(id, places.size());
            }
        }
    }
}
