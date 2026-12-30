package com.bestinpack.index;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** One item in a category table. values/texts are indexed by column position. */
public final class Row {
    public final ItemStack stack;
    public final Item item;
    public final String id;
    public final String modId;
    public final String modName;
    public final String name;
    public final String nameLower;
    /** Registry order – vanilla items first, "Coal" before "Charcoal", "Oak Boat" before "Acacia Boat". */
    public final int rawId;
    public final double[] values;
    public final String[] texts;
    /** True when the item class is not vanilla – its numbers may not tell the whole story. */
    public boolean custom;
    /**
     * True when this item is ranked piece by piece: its stats are in the stack, not in the item (gear built from
     * parts, such as Silent Gear's), and the rows are the pieces the creative inventory shows. {@link #stack} is
     * then one particular piece, and a rank belongs to stacks with the same stats only.
     */
    public boolean variant;
    /** A row that is not part of the table: a piece of gear with numbers no ranked row has (the player's own). */
    public boolean own;
    /** For an {@link #own} row: its notes were read (the screen wants them, a tooltip does not). */
    public boolean full;
    /** For an {@link #own} row: the places it would take, as tooltip lines. */
    public java.util.List<ItemIndex.RankEntry> entries;
    /**
     * The numbers of the game where the modpack's overrides.json changed them (the same positions as
     * {@link #values}); null when nothing was changed.
     */
    public double[] game;
    /** The place the modpack gave this item on top of a ranking, by view ("" = whole tab); null when it has none. */
    public Map<String, Integer> pins;
    /** Primary filter-chip bucket (armor slot, tool type, …); null when the table has no facets. */
    public String facet;
    /** Every chip this row appears under (an axe is under "Axes" and "Weapons"). */
    public final Set<String> facets = new LinkedHashSet<>();
    /**
     * Fixed rank of this item per view: key "" = the whole tab ordered by its default column,
     * a facet name = that chip ordered by its natural column. Items with identical stats share a rank
     * (1, 2, 2, 4). Filled by {@link ItemIndex} after indexing.
     */
    public final Map<String, Integer> ranks = new HashMap<>(4);
    /** The number cells as the table shows them ("1.5", "874.8k"), each worked out once: drawing a row only reads them. */
    private String[] cells;

    // ---- with enchantments (see Enchanted)
    /** The enchantments this piece can have; null until that was asked. */
    Enchantments.Option[] fitting;
    /** This piece with enchantments, a row of the table with enchantments that is in use; null until it is made. */
    Row enchanted;
    /** For a row with enchantments: which ones count and at which level. */
    Enchanted how;
    /** For a row with enchantments: the row it was made from. */
    public Row plain;
    /** For a row with enchantments: its numbers without them (the same positions as {@link #values}). */
    public double[] before;
    /** For a row with enchantments: the names of those that change a number ("Sharpness V"), "" when none does. */
    public String with = "";
    /** For a row whose numbers only hold when an enchantment works that does not always (Smite): its name, otherwise "". */
    public String only = "";

    public Row(ItemStack stack, String id, String modId, String modName, String name, int columns) {
        this.stack = stack;
        this.item = stack.getItem();
        this.id = id;
        this.modId = modId;
        this.modName = modName;
        this.name = name;
        this.nameLower = name.toLowerCase(java.util.Locale.ROOT);
        this.rawId = net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(this.item);
        this.values = new double[columns];
        Arrays.fill(this.values, Double.NaN);
        this.texts = new String[columns];
    }

    /** The same row as the game has it – without what overrides.json set, and without places – for other settings. */
    Row(Row r) {
        this.stack = r.stack;
        this.item = r.item;
        this.id = r.id;
        this.modId = r.modId;
        this.modName = r.modName;
        this.name = r.name;
        this.nameLower = r.nameLower;
        this.rawId = r.rawId;
        this.values = (r.game != null ? r.game : r.values).clone();
        this.texts = r.texts;
        this.custom = r.custom;
        this.variant = r.variant;
        this.facet = r.facet;
        this.facets.addAll(r.facets);
        this.fitting = r.fitting;
    }

    /** The row of the same item in the table with enchantments: {@code stack} is the enchanted piece, the numbers follow. */
    Row(Row plain, ItemStack stack, int columns) {
        this.stack = stack;
        this.item = plain.item;
        this.id = plain.id;
        this.modId = plain.modId;
        this.modName = plain.modName;
        this.name = plain.name;
        this.nameLower = plain.nameLower;
        this.rawId = plain.rawId;
        this.values = new double[columns];
        Arrays.fill(this.values, Double.NaN);
        this.texts = new String[columns];
        this.custom = plain.custom;
        this.variant = plain.variant;
        this.own = plain.own;
        this.pins = plain.pins;
        this.facet = plain.facet;
        this.facets.addAll(plain.facets);
        this.plain = plain;
    }

    public double value(int col) {
        return values[col];
    }

    public String text(int col) {
        return texts[col] == null ? "" : texts[col];
    }

    public boolean hasValue(int col) {
        return !Double.isNaN(values[col]);
    }

    /** A number as its cell shows it, "–" when there is none. */
    public String cell(int col, int decimals) {
        if (cells == null) cells = new String[values.length];
        String s = cells[col];
        if (s == null) cells[col] = s = hasValue(col) ? ItemIndex.fmtCompact(values[col], decimals) : "–";
        return s;
    }

    /** True when the enchantments of this row changed this number. */
    public boolean enchantedNumber(int col) {
        return before != null && hasValue(col) && (Double.isNaN(before[col]) || q(before[col]) != q(values[col]));
    }

    /** True when the modpack's overrides.json changed this number. */
    public boolean changed(int col) {
        if (game == null) return false;
        double a = game[col], b = values[col];
        if (Double.isNaN(a) || Double.isNaN(b)) return Double.isNaN(a) != Double.isNaN(b);
        return a != b && Math.abs(a - b) > 1e-9;
    }

    /** True when the modpack changed any number of this row. */
    public boolean changed() {
        if (game == null) return false;
        for (int i = 0; i < values.length; i++) if (changed(i)) return true;
        return false;
    }

    /** The position the modpack gave this item on top of a ranking (0 = first), or null. */
    public Integer pin(String view) {
        return pins == null ? null : pins.get(view == null ? "" : view);
    }

    public void setFacet(String primary, String... extra) {
        this.facet = primary;
        this.facets.clear();
        if (primary != null) this.facets.add(primary);
        for (String f : extra) if (f != null) this.facets.add(f);
    }

    /** Rank in the given view ("" = whole tab), or 0 when the row is not ranked there. */
    public int rank(String view) {
        Integer r = ranks.get(view == null ? "" : view);
        return r == null ? 0 : r;
    }

    /**
     * A number as rows are compared by it: to six decimals, so that what float arithmetic leaves behind (10 and
     * 10.0000005) is one value. Ranking, sorting, collapsing identical rows and matching a piece to its row all
     * compare through this – rows that are shown as one line always share a place.
     */
    public static double q(double v) {
        // A number too large to carry six decimals is compared as it is (rounding it would also overflow far out).
        if (!(Math.abs(v) < 1e9)) return v;
        return Math.rint(v * 1e6) / 1e6 + 0.0; // "+ 0.0": no negative zero, which would sort below zero
    }

    /** True when every stat column (numbers and texts) matches – used to collapse duplicate rows. */
    public boolean sameStats(Row o) {
        for (int i = 0; i < values.length; i++) {
            double a = values[i], b = o.values[i];
            if (Double.isNaN(a) != Double.isNaN(b)) return false;
            if (!Double.isNaN(a) && q(a) != q(b)) return false;
            if (!text(i).equals(o.text(i))) return false;
        }
        return true;
    }
}
