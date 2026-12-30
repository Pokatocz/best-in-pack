package com.bestinpack.config;

import com.bestinpack.BestInPack;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * User settings, stored as config/bestinpack.json. Read the way JEI reads its config: leniently
 * (comments, trailing commas and unquoted keys are fine), and one bad value only resets that value and
 * logs a warning. A file that cannot be read at all is left as it is and named on the screen; everything
 * is at its default until it is right.
 */
public final class Config {

    public enum TooltipRank { SHIFT, ALWAYS, OFF }

    /** Look of the rankings screen. */
    public enum Style { DARK, VANILLA, LIST, COMPACT, BOOK }

    /** When the "#3 of 54 chestplates" line appears in item tooltips. */
    public TooltipRank tooltipRank = TooltipRank.SHIFT;
    /** Open the screen with every column shown. */
    public boolean detailsByDefault = false;
    /** Collapse items with identical stats into one row. */
    public boolean collapseIdentical = true;
    /** Small "BiP" button above the survival inventory. */
    public boolean inventoryButton = true;
    /** Reopen on the tab that was open last time (otherwise Food). */
    public boolean rememberTab = true;
    /** Visual style of the screen: DARK (glass), VANILLA (inventory window), LIST (options list), COMPACT, BOOK. */
    public Style style = Style.DARK;

    /** Which rankings get a line in item tooltips. Fuel is off by default – every wooden tool would show it. */
    public boolean tooltipFood = true;
    public boolean tooltipArmor = true;
    public boolean tooltipWeapons = true;
    public boolean tooltipTools = true;
    public boolean tooltipFuel = false;

    /** Mods left out of every table and ranking – mod id or name, e.g. "creativeitems" or "Creative Items". */
    public List<String> hiddenMods = new ArrayList<>();
    /** Single items left out, by id, e.g. "minecraft:enchanted_golden_apple". */
    public List<String> hiddenItems = new ArrayList<>();

    /** Items hidden in JEI/REI/EMI (edit mode, blacklist, pack filters) are left out here too. */
    public boolean respectJeiHiding = true;

    /** Only items listed in the creative inventory are ranked (like JEI) – debug items without a recipe stay out. */
    public boolean onlyCreativeItems = true;

    /** Items the player has never had are shown as "???" rows (stats only, no name, icon or mod). */
    public boolean onlyDiscovered = false;

    /** The open key also works inside inventories and JEI/REI/EMI (jumps to the hovered item). */
    public boolean openKeyInMenus = true;

    /**
     * The default key that opens Best in Pack, for modpacks whose packs already use B. It is only the default (new
     * installs, "Reset" in Controls) – players change their key in Minecraft's Controls as usual.
     */
    public String openKey = "key.keyboard.b";

    /** The first time a world is joined, a chat line says how to open Best in Pack ("Press B to see the best…"). */
    public boolean welcomeMessage = true;

    /** After joining a world, says once in chat when another mod uses the same key (e.g. B in big modpacks). */
    public boolean keyConflictWarning = true;

    /**
     * What was set in the list of enchantments (in the menu under "Options"), by the id of the enchantment: "on" (at the highest level the pack has),
     * "off", or a level. Those that are not named count when they always work (Sharpness does, Smite does not).
     */
    public Map<String, Object> enchantments = new TreeMap<>();

    /** Moves the "BiP" button above the inventory, in GUI pixels (+ = right / down). */
    public int inventoryButtonX = 0;
    public int inventoryButtonY = 0;

    private static final String[] KEYS = {"tooltipRank", "style", "detailsByDefault", "collapseIdentical", "inventoryButton",
            "rememberTab", "tooltipFood", "tooltipArmor", "tooltipWeapons", "tooltipTools", "tooltipFuel",
            "hiddenMods", "hiddenItems", "respectJeiHiding", "onlyCreativeItems", "onlyDiscovered", "openKey", "openKeyInMenus", "welcomeMessage", "keyConflictWarning", "enchantments", "inventoryButtonX", "inventoryButtonY"};

    /** Tooltip switch for one ranking group key ("food", "helmets", "weapons", "pickaxes", "fuels", …). */
    public boolean tooltipShows(String groupKey) {
        return switch (groupKey) {
            case "food" -> tooltipFood;
            case "helmets", "chestplates", "leggings", "boots" -> tooltipArmor;
            case "weapons" -> tooltipWeapons;
            case "pickaxes", "axes", "shovels", "hoes" -> tooltipTools;
            case "fuels" -> tooltipFuel;
            default -> true;
        };
    }

    /** True when an item is hidden by {@link #hiddenItems} or {@link #hiddenMods}. Case does not matter. */
    public boolean isHidden(String itemId, String modId, String modName) {
        return hides(hiddenItems, hiddenMods, itemId, modId, modName);
    }

    public static boolean hides(List<String> items, List<String> mods, String itemId, String modId, String modName) {
        for (String h : items) if (h.trim().equalsIgnoreCase(itemId)) return true;
        for (String h : mods) {
            String m = h.trim();
            if (m.equalsIgnoreCase(modId) || m.equalsIgnoreCase(modName)) return true;
        }
        return false;
    }

    /** Changes when the hidden lists change, so the item index knows it has to be rebuilt. */
    public String hiddenSignature() {
        return String.join("|", hiddenMods).toLowerCase(Locale.ROOT) + "#" + String.join("|", hiddenItems).toLowerCase(Locale.ROOT) + "#" + respectJeiHiding + "#" + onlyCreativeItems;
    }

    /** What is set for an enchantment: 0 = it does not count, -1 = at its highest level, or a level; null = nothing. */
    public Integer enchantment(String id) {
        Object v = enchantments.get(id);
        return v == null ? null : v.equals("off") ? 0 : v instanceof Integer level ? level : -1;
    }

    /** Sets what {@link #enchantment} says; null = back to what it is without a setting. */
    public void enchantment(String id, Integer level) {
        if (level == null) enchantments.remove(id);
        else enchantments.put(id, level == 0 ? "off" : level < 0 ? (Object) "on" : level);
        unsaved.add(id);
    }

    /** The enchantments that were set in the game and are not in the file yet ({@link #saveEnchantments}). */
    private final transient Set<String> unsaved = new TreeSet<>();
    /** They could not be written: the look of the file at that time, and when to try again with one that looks the same. */
    private transient String failedWith;
    private transient long tryAgain;

    /** What was wrong with the file at the last load (unknown names, bad values) – shown on the screen. */
    public transient List<String> problems = new ArrayList<>();
    private static final List<String> LOAD_PROBLEMS = new ArrayList<>();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Config instance;

    /** Our own folder inside config/, like JEI's – the gear button opens it, so it should hold only our files. */
    public static Path dir() {
        return com.bestinpack.platform.Platform.get().configDir().resolve("bestinpack");
    }

    public static Path path() {
        return dir().resolve("bestinpack.json");
    }

    /** Versions before 0.4.4 kept the file directly in config/ – move it into the folder once. */
    private static void migrateOldLocation() {
        Path configDir = com.bestinpack.platform.Platform.get().configDir();
        Path oldFile = configDir.resolve("bestinpack.json");
        Path oldReadme = configDir.resolve("bestinpack-README.txt");
        try {
            if (Files.exists(oldFile) && !Files.exists(path())) {
                Files.createDirectories(dir());
                Files.move(oldFile, path());
                BestInPack.LOGGER.info("Moved {} to {}", oldFile, path());
            }
            Files.deleteIfExists(oldReadme);
        } catch (IOException e) {
            BestInPack.LOGGER.warn("Could not move the old config file into {}", dir(), e);
        }
    }

    public static Config get() {
        if (instance == null) instance = load();
        return instance;
    }

    /**
     * Reads both files as at the start of the game: wrong and missing values are written back with their defaults. While
     * somebody may have them open in an editor, {@link #current} and {@link #follow} are what to use.
     */
    public static Config reload() {
        instance = load();
        Overrides.reload(); // the modpack author's numbers and places, in the file next to this one
        return instance;
    }

    private static Config load() {
        migrateOldLocation();
        Path p = path();
        known = look(p);
        JsonObject json = null;
        try {
            String text = Files.exists(p) ? Files.readString(p) : "";
            if (!text.isBlank()) json = SettingsFile.parse(text);
        } catch (Exception e) {
            // Whoever edited it is the one to put it right. Nothing is written over it, not even a missing setting.
            BestInPack.LOGGER.warn("Could not read {} ({}) – it is left as it is, everything is at its default until it is right", p, reason(e));
            if (again(e)) known = "";
            Config c = new Config();
            c.problems = new ArrayList<>(List.of(cannotBeRead(e)));
            writeReadme();
            return c;
        }
        if (json == null) {
            Config c = new Config();
            c.save(); // the file is the settings UI, so make sure it exists
            return c;
        }
        Config c = read(json);
        boolean missing = false;
        for (String key : KEYS) if (!json.has(key)) missing = true; // a missing option is added back with its default
        c.putRight = warned;
        if (missing || warned) c.save();
        else writeReadme(); // keep the help file current after a mod update even when the settings did not change
        return c;
    }

    /** The settings a file holds. What is wrong with it goes into {@link #problems}. */
    private static Config read(JsonObject json) {
        Config c = new Config();
        LOAD_PROBLEMS.clear();
        warned = false;
        for (String key : json.keySet()) {
            if (!java.util.Arrays.asList(KEYS).contains(key)) {
                BestInPack.LOGGER.warn("bestinpack.json: unknown setting '{}' – check the spelling (see README.txt)", key);
                LOAD_PROBLEMS.add("unknown setting \"" + key + "\"");
            }
        }
        c.tooltipRank = readEnum(json, "tooltipRank", c.tooltipRank, TooltipRank.class);
        c.style = readEnum(json, "style", c.style, Style.class);
        c.detailsByDefault = readBool(json, "detailsByDefault", c.detailsByDefault);
        c.collapseIdentical = readBool(json, "collapseIdentical", c.collapseIdentical);
        c.inventoryButton = readBool(json, "inventoryButton", c.inventoryButton);
        c.rememberTab = readBool(json, "rememberTab", c.rememberTab);
        c.tooltipFood = readBool(json, "tooltipFood", c.tooltipFood);
        c.tooltipArmor = readBool(json, "tooltipArmor", c.tooltipArmor);
        c.tooltipWeapons = readBool(json, "tooltipWeapons", c.tooltipWeapons);
        c.tooltipTools = readBool(json, "tooltipTools", c.tooltipTools);
        c.tooltipFuel = readBool(json, "tooltipFuel", c.tooltipFuel);
        c.hiddenMods = readList(json, "hiddenMods");
        c.hiddenItems = readList(json, "hiddenItems");
        c.respectJeiHiding = readBool(json, "respectJeiHiding", c.respectJeiHiding);
        c.onlyCreativeItems = readBool(json, "onlyCreativeItems", c.onlyCreativeItems);
        c.onlyDiscovered = readBool(json, "onlyDiscovered", c.onlyDiscovered);
        c.openKeyInMenus = readBool(json, "openKeyInMenus", c.openKeyInMenus);
        c.openKey = readKey(json, "openKey", c.openKey);
        c.welcomeMessage = readBool(json, "welcomeMessage", c.welcomeMessage);
        c.keyConflictWarning = readBool(json, "keyConflictWarning", c.keyConflictWarning);
        c.enchantments = readEnchantments(json, "enchantments");
        c.inventoryButtonX = readInt(json, "inventoryButtonX", c.inventoryButtonX);
        c.inventoryButtonY = readInt(json, "inventoryButtonY", c.inventoryButtonY);
        c.problems = new ArrayList<>(LOAD_PROBLEMS);
        return c;
    }

    // ------------------------------------------------------------------ edited while the game runs

    /** How the file looked when it was last read or written here ({@link #look}), so that an edit of it is noticed. */
    private static String known = "";
    /** The new look of an edited file, at the last look: it is read once it stays the same. */
    private static String looked = "";
    /** Counts the edits that were taken over. */
    private static int edits;

    /** When a file was last written, and its size; "" when it is not there – some editors take it away for a moment. */
    static String look(Path p) {
        try {
            var a = Files.readAttributes(p, java.nio.file.attribute.BasicFileAttributes.class);
            return a.lastModifiedTime() + "/" + a.size();
        } catch (IOException e) {
            return "";
        }
    }

    private static boolean edited(String look, String known) {
        return !look.isEmpty() && !look.equals(known);
    }

    /**
     * Called a few times in a second while a world is open: takes over what was edited in the files, as soon as they are
     * saved. True when something was read.
     */
    public static boolean follow() {
        if (instance == null) return false;
        String mine = look(path()), theirs = look(Overrides.path());
        if (!edited(mine, known) && !edited(theirs, Overrides.known)) {
            looked = "";
            return false;
        }
        // Not while it is still being written: at the next look it has to be the same.
        if (!looked.equals(mine + theirs)) {
            looked = mine + theirs;
            return false;
        }
        looked = "";
        takeOver();
        return true;
    }

    /** The settings as they are in the files at this moment, for a screen that opens or a world that is joined. */
    public static Config current() {
        if (instance == null) return get();
        if (!Files.exists(path())) return reload(); // deleted: everything is back to its default
        if (edited(look(path()), known) || edited(look(Overrides.path()), Overrides.known)) takeOver();
        Overrides.ensureFile();
        return instance;
    }

    /**
     * Reads what was edited. Nothing is written back, because somebody has the files open in an editor. A file that cannot
     * be read (a line that is half finished) leaves everything as it was; it is named on the screen until it is right.
     */
    private static void takeOver() {
        edits++;
        Path p = path();
        String look = look(p);
        if (edited(look, known)) {
            known = look;
            try {
                Config c = read(SettingsFile.parse(Files.readString(p)));
                for (String id : instance.unsaved) c.enchantment(id, instance.enchantment(id));   // set in the game and not written yet
                instance = c;
                BestInPack.LOGGER.info("bestinpack.json was edited and read again{}", c.problems.isEmpty() ? "" : ": " + c.problems);
            } catch (Exception e) {
                if (again(e)) known = "";   // nothing is said yet
                else {
                    instance.problems = new ArrayList<>(List.of(cannotBeRead(e)));
                    instance.putRight = false;
                    BestInPack.LOGGER.warn("bestinpack.json was edited and cannot be read ({}) – the settings stay as they were", reason(e));
                }
            }
        }
        if (edited(look(Overrides.path()), Overrides.known)) Overrides.takeOver();
    }

    private static int refused;

    /** The file is there, but another program has it at this moment: true when it is worth asking again, which is done a few times. */
    static boolean again(Exception e) {
        return e instanceof IOException && !(e instanceof java.nio.charset.CharacterCodingException) && ++refused % 6 != 0;
    }

    static String cannotBeRead(Throwable e) {
        return "the file cannot be read (" + reason(e) + ")";
    }

    /** What Gson says about a file it cannot read, without the names of its classes and the link it adds. */
    private static String reason(Throwable e) {
        if (e instanceof java.nio.charset.CharacterCodingException) return "it is not saved as UTF-8";
        if (e instanceof java.nio.file.AccessDeniedException) return "access denied";
        String s = e instanceof java.nio.file.FileSystemException f && f.getReason() != null ? f.getReason() : e.getMessage();
        if (s == null) return e.getClass().getSimpleName();
        int line = s.indexOf('\n');
        if (line >= 0) s = s.substring(0, line);
        return s.replaceFirst("^([a-z]+\\.)+[A-Za-z.]*Exception: ", "");
    }

    /** Changes when an edited file was read, so that an open screen goes on with the new settings. */
    public static int edits() {
        return edits;
    }

    /** The wrong values were put right in the file, at the start of the game: that is said once. */
    private transient boolean putRight;

    public static void troubleSaid() {
        if (instance != null && instance.putRight) instance.problems = new ArrayList<>();
    }

    /** What is wrong with the two files, in one line; null when nothing is. */
    public static String trouble() {
        List<String> mine = get().problems, theirs = Overrides.get().problems;
        if (mine.isEmpty() && theirs.isEmpty()) return null;
        List<String> all = mine.isEmpty() ? theirs : mine;
        return (mine.isEmpty() ? "overrides.json" : "bestinpack.json") + (all.size() > 1 ? " (" + all.size() + " problems): " : ": ") + all.get(0);
    }

    private static boolean warned;

    private static boolean readBool(JsonObject json, String key, boolean def) {
        JsonElement e = json.get(key);
        if (e == null || e.isJsonNull()) return def;
        try {
            if (e.getAsJsonPrimitive().isBoolean()) return e.getAsBoolean();
            String s = e.getAsString().trim().toLowerCase(Locale.ROOT);
            if (s.equals("true") || s.equals("false")) return Boolean.parseBoolean(s);
        } catch (Exception ignored) {}
        BestInPack.LOGGER.warn("bestinpack.json: '{}' should be true or false, found {} – using {}", key, e, def);
        LOAD_PROBLEMS.add("\"" + key + "\" should be true or false");
        warned = true;
        return def;
    }

    private static int readInt(JsonObject json, String key, int def) {
        JsonElement e = json.get(key);
        if (e == null || e.isJsonNull()) return def;
        try {
            return (int) Math.round(Double.parseDouble(e.getAsString().trim()));
        } catch (Exception ignored) {}
        BestInPack.LOGGER.warn("bestinpack.json: '{}' should be a number, found {} – using {}", key, e, def);
        LOAD_PROBLEMS.add("\"" + key + "\" should be a number");
        warned = true;
        return def;
    }

    /** The id somebody means who writes "Smite" or "fire aspect"; "" for nothing. */
    private static String enchantmentId(String written) {
        String id = written.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        return id.isEmpty() || id.indexOf(':') >= 0 ? id : "minecraft:" + id;
    }

    /** Enchantments by id, each "on", "off" or a level. "minecraft:" may be left out, and true / false are accepted too. */
    private static Map<String, Object> readEnchantments(JsonObject json, String key) {
        Map<String, Object> out = new TreeMap<>();
        JsonElement e = json.get(key);
        if (e == null || e.isJsonNull()) return out;
        if (!e.isJsonObject()) {
            BestInPack.LOGGER.warn("bestinpack.json: '{}' should look like {\"minecraft:smite\": \"on\"}, found {} – using {}", key, e, "{}");
            LOAD_PROBLEMS.add("\"" + key + "\" should look like {\"minecraft:smite\": \"on\"}");
            warned = true;
            return out;
        }
        for (Map.Entry<String, JsonElement> one : e.getAsJsonObject().entrySet()) {
            String id = enchantmentId(one.getKey());
            if (id.isEmpty()) continue;
            Object v = null;
            if (one.getValue().isJsonPrimitive()) {
                String s = one.getValue().getAsString().trim().toLowerCase(Locale.ROOT);
                switch (s) {
                    case "on", "true", "max" -> v = "on";
                    case "off", "false" -> v = "off";
                    default -> {
                        try {
                            double level = Double.parseDouble(s);
                            if (level >= 0) v = level < 1 ? "off" : (Object) (int) Math.min(level, 255);
                        } catch (NumberFormatException ignored) {}
                    }
                }
            }
            if (v != null) {
                out.put(id, v);
                continue;
            }
            BestInPack.LOGGER.warn("bestinpack.json: '{}': '{}' should be \"on\", \"off\" or a level, found {} – skipped", key, one.getKey(), one.getValue());
            LOAD_PROBLEMS.add("\"" + one.getKey() + "\" should be \"on\", \"off\" or a level");
            warned = true;
        }
        return out;
    }

    /** A list of strings; a single string or comma-separated text is accepted too. */
    private static List<String> readList(JsonObject json, String key) {
        List<String> out = new ArrayList<>();
        JsonElement e = json.get(key);
        if (e == null || e.isJsonNull()) return out;
        if (e.isJsonArray()) {
            // Entry by entry: one bad entry (a null, a list inside the list) must not cost the good ones after it.
            int bad = 0;
            for (JsonElement x : e.getAsJsonArray()) {
                if (x == null || !x.isJsonPrimitive()) {
                    bad++;
                    continue;
                }
                String v = x.getAsString().trim();
                if (!v.isEmpty()) out.add(v);
            }
            if (bad > 0) {
                BestInPack.LOGGER.warn("bestinpack.json: '{}' should be a list like [\"a\", \"b\"] – {} entries that are no text were skipped", key, bad);
                LOAD_PROBLEMS.add("\"" + key + "\" has " + bad + (bad == 1 ? " entry that is" : " entries that are") + " no text");
                warned = true;
            }
            return out;
        }
        if (e.isJsonPrimitive()) {
            for (String v : e.getAsString().split(",")) if (!v.isBlank()) out.add(v.trim());
            return out;
        }
        BestInPack.LOGGER.warn("bestinpack.json: '{}' should be a list like [\"a\", \"b\"], found {} – using []", key, e);
        LOAD_PROBLEMS.add("\"" + key + "\" should be a list like [\"a\", \"b\"]");
        warned = true;
        return out;
    }

    /** A key name: "key.keyboard.n", or short forms like "N", "F6", "left alt"; "none" = no default key. */
    private static String readKey(JsonObject json, String key, String def) {
        JsonElement e = json.get(key);
        if (e == null || e.isJsonNull()) return def;
        // Only text can name a key: a list or an object here is a mistake, not "no key" (which is "none").
        String name = e.isJsonPrimitive() ? normalizeKey(e.getAsString()) : null;
        if (name != null) return name;
        BestInPack.LOGGER.warn("bestinpack.json: '{}' is not a key name like \"key.keyboard.n\" or \"N\", found {} – using {}", key, e, def);
        LOAD_PROBLEMS.add("\"" + key + "\" should be a key like \"key.keyboard.n\" or \"N\"");
        warned = true;
        return def;
    }

    /** The vanilla name of a key ("N" -> "key.keyboard.n"), or null when Minecraft does not know that key. */
    public static String normalizeKey(String raw) {
        if (raw == null) return null;
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty() || s.equals("none") || s.equals("unbound")) return "key.keyboard.unknown";
        String name = s.startsWith("key.") ? s : "key.keyboard." + s.replace(' ', '.');
        try {
            com.mojang.blaze3d.platform.InputConstants.Key k = com.mojang.blaze3d.platform.InputConstants.getKey(name);
            if (k == null || (k == com.mojang.blaze3d.platform.InputConstants.UNKNOWN && !name.equals("key.keyboard.unknown"))) return null;
            return k.getName();
        } catch (Throwable t) {
            return null;
        }
    }

    private static <E extends Enum<E>> E readEnum(JsonObject json, String key, E def, Class<E> type) {
        JsonElement e = json.get(key);
        if (e == null || e.isJsonNull()) return def;
        try {
            return Enum.valueOf(type, e.getAsString().trim().toUpperCase(Locale.ROOT));
        } catch (Exception ignored) {}
        BestInPack.LOGGER.warn("bestinpack.json: '{}' should be one of {}, found {} – using {}", key,
                java.util.Arrays.toString(type.getEnumConstants()), e, def);
        LOAD_PROBLEMS.add("\"" + key + "\" should be one of " + java.util.Arrays.toString(type.getEnumConstants()));
        warned = true;
        return def;
    }

    /** Written next to the JSON so the options are explained where people edit them. */
    private static final String README = """
            BEST IN PACK
            ============

            Shows which food, armor, weapon, tool and fuel is the best in your modpack.


            CONTROLS
            --------

                B                    open / close the screen
                B over an item       jump to that item (inventory, chest, JEI, REI, EMI)
                R / U over a row     recipe / uses (the JEI, REI or EMI keys)
                Shift over an item   tooltip shows "Best in Pack: #3 of 54 chestplates"
                Click a column       sort, click again to reverse
                Click a row          show its recipe (needs JEI, REI or EMI)
                Right-click a row    show what it is used for
                Search box           type a name, @mod to show one mod, -word to hide
                Pictures beside it   one type only: helmets, boots, pickaxes...
                Options              a small menu with
                  Only items I have    what is in your inventory
                  All columns          every stat
                  Best enchantments    the stats with the best enchantments (armor, weapons);
                                       the line under it: which ones count, and at which level
                  Controls             this list in short
                Gear button          open the settings folder
                Mouse wheel          scroll, Shift + wheel scrolls sideways

            B does nothing? Another mod uses the same key (big modpacks often do).
            Change "Open Best in Pack" in Options > Controls > Key Binds.


            SETTINGS
            --------

            Open the settings folder with the gear button and edit bestinpack.json.
            Changes apply as soon as you save the file, also while the screen is open.

                SCREEN
                style               DARK, VANILLA, LIST, COMPACT or BOOK             default DARK
                detailsByDefault    true = start with all columns                    default false
                collapseIdentical   true = same items share one row (Oak Boat +19)   default true
                rememberTab         true = open the last used tab                    default true

                TOOLTIPS
                tooltipRank         SHIFT, ALWAYS or OFF                             default SHIFT
                tooltipFood         true / false                                     default true
                tooltipArmor        true / false                                     default true
                tooltipWeapons      true / false                                     default true
                tooltipTools        true / false                                     default true
                tooltipFuel         true / false                                     default false

                HIDING
                hiddenMods          mods to hide, e.g. ["modid"]                     default []
                hiddenItems         items to hide, e.g. ["minecraft:apple"]          default []
                                    (press F3+H in game to see item ids)
                respectJeiHiding    true = items hidden in JEI/REI/EMI are hidden here too  default true
                onlyCreativeItems   true = only items in the creative inventory      default true
                                    (false also ranks debug items without a recipe)
                onlyDiscovered      true = items you never had show as ???           default false

                ENCHANTMENTS
                enchantments        what is set under "Options" in the game          default {}
                                    e.g. {"minecraft:smite": "on", "minecraft:sharpness": 3}
                                    "on" = at the highest level of the pack, "off", or a level.
                                    Those that are not named count when they always work
                                    (Sharpness does, Smite only works on undead).
                                    Armor only has those that always work.

                KEY AND BUTTON
                openKey             default key that opens Best in Pack              default "key.keyboard.b"
                                    e.g. "key.keyboard.n" or just "N", "none" = no key
                                    (for modpacks: only new installs and "Reset" in Controls
                                    use it – players change their key in Controls;
                                    a new default key needs a restart of the game)
                openKeyInMenus      true = B also works in inventories and JEI/REI/EMI   default true
                inventoryButton     true = BiP button above the inventory            default true
                inventoryButtonX    move the button left/right, + = right            default 0
                inventoryButtonY    move the button up/down, + = down                default 0

                CHAT MESSAGES (set both to false for none)
                welcomeMessage      true = "Press B to see the best…" once per world  default true
                keyConflictWarning  true = say in chat when another mod uses B too   default true

            A wrong value counts as its default, and the screen says what is wrong. A file that
            cannot be read (a comma that is missing, a bracket too early) is left as it is until
            you put it right.
            Delete bestinpack.json to reset everything.


            FOR MODPACK AUTHORS: overrides.json
            -----------------------------------

            The rankings come from the numbers on the items. Where those do not tell the whole
            story (special abilities, combos, late-game gear), set them yourself in overrides.json
            and ship the file with your pack. Changes apply as soon as you save the file: keep the
            screen open beside your editor and watch the ranking.

                {
                  "showMarks": true,
                  "values": {
                    "somemod:moon_blade":       { "dps": 60 },
                    "somemod:storm_axe":        { "damage": "+4", "speed": "x1.5" },
                    "minecraft:golden_carrot":  { "saturation": "+20%" }
                  },
                  "top": {
                    "weapons":     ["somemod:final_sword", "somemod:moon_blade"],
                    "chestplates": ["somemod:dragon_chestplate"]
                  }
                }

                values      numbers of single items. 60 sets the number, "+4" adds, "x1.5" multiplies,
                            "+20%" / "-20%" changes it by a percentage. The item is then ranked by it.
                            DPS follows a changed damage or speed, Total a changed hunger or saturation.
                            Columns:  hunger  saturation  total  eat_time  hunger_per_sec
                                      armor  toughness  knockback  durability  enchantability
                                      damage  speed  dps  mining  score
                                      burn_time  smelts  smelts_stack
                top         items that lead a ranking, best first: #1, #2, #3… whatever their numbers.
                            Everything else follows by its stats.
                            Rankings: food  helmets  chestplates  leggings  boots
                                      weapons  pickaxes  axes  shovels  hoes  fuels
                showMarks   true = players see what you set: another colour, a line in the tooltip
                            false = it looks like every other number                  default true

            Item ids are the ones F3+H shows ("minecraft:apple"). Items of mods that are not
            installed are skipped. Mistakes are named on the screen, all of them in the log (search
            for "overrides.json").
            """;

    private static void writeReadme() {
        Path readme = dir().resolve("README.txt");
        try {
            if (Files.exists(readme) && Files.readString(readme).equals(README)) return;
            Files.createDirectories(dir());
            Files.writeString(readme, README);
        } catch (IOException e) {
            BestInPack.LOGGER.warn("Could not write {}", readme, e);
        }
    }

    /**
     * Makes sure the settings file is there to be edited, without writing over one that is: what was changed in it
     * since it was read (while the screen is open) is the newest there is.
     */
    public void ensureFile() {
        if (Files.exists(path())) writeReadme();
        else save();
    }

    /**
     * Writes what was set in the list of enchantments, and only that: whatever else is in the file, also other enchantments
     * somebody changed there meanwhile, stays as it is. When it cannot be done – another program has the file open, or it is
     * half edited – nothing is lost: it is tried again with the next version of the file, or a few seconds later.
     *
     * @param now the list was closed a moment ago: no waiting
     */
    public void saveEnchantments(boolean now) {
        if (unsaved.isEmpty()) return;
        Path p = path();
        String look = look(p);
        if (!now && look.equals(failedWith) && System.nanoTime() - tryAgain < 0) return;
        try {
            for (int tries = 0; ; tries++) {
                if (!Files.exists(p)) {
                    writeAll();
                    break;
                }
                JsonObject json = SettingsFile.parse(Files.readString(p));
                JsonElement there = json.get("enchantments");
                Map<String, JsonElement> all = new TreeMap<>();
                if (there != null && there.isJsonObject()) {
                    for (Map.Entry<String, JsonElement> e : there.getAsJsonObject().entrySet()) {
                        if (!unsaved.contains(enchantmentId(e.getKey()))) all.put(e.getKey(), e.getValue());
                    }
                }
                for (String id : unsaved) if (enchantments.containsKey(id)) all.put(id, GSON.toJsonTree(enchantments.get(id)));
                JsonObject merged = new JsonObject();
                all.forEach(merged::add);
                if (!merged.equals(there)) {
                    json.add("enchantments", merged);
                    String seen = look(p);
                    if (!seen.equals(look) && tries < 5) {   // saved in an editor at this very moment: once more with that
                        look = seen;
                        continue;
                    }
                    boolean edited = edited(look, known);
                    SettingsFile.write(p, GSON.toJson(json));
                    if (!edited) known = look(p);   // otherwise the edit is still to be read
                }
                unsaved.clear();
                break;
            }
            failedWith = null;
        } catch (IOException | RuntimeException e) {
            if (failedWith == null) BestInPack.LOGGER.warn("The enchantments that were set cannot be saved in {} now ({}) – they are kept, and it is tried again", p, reason(e));
            failedWith = look;
            tryAgain = System.nanoTime() + 5_000_000_000L;
        }
    }

    private void writeAll() throws IOException {
        Path p = path();
        SettingsFile.write(p, GSON.toJson(this));
        known = look(p);
        unsaved.clear();
    }

    public void save() {
        try {
            writeAll();
            writeReadme();
        } catch (IOException e) {
            BestInPack.LOGGER.warn("Could not write {}", path(), e);
        }
    }
}
