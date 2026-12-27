package com.bestinpack.client.gui;

import com.bestinpack.compat.RecipeViewers;
import com.bestinpack.config.Config;
import com.bestinpack.index.Category;
import com.bestinpack.index.Column;
import com.bestinpack.index.ItemIndex;
import com.bestinpack.index.Row;
import com.bestinpack.index.Table;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.Tooltip;
//#if MC >= 1.20.2
import net.minecraft.client.gui.components.WidgetSprites;
//#endif
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import com.bestinpack.util.Ids;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The rankings screen. Kept deliberately small: tabs, a search box, "Have" and "Details" toggles,
 * filter chips where they help (armor slot, tool type), and a table with only the essential columns
 * unless Details is on. Rows with identical stats are collapsed into one line.
 *
 * The "#" column is the row's place in the list as shown right now (after search, chip and sort); a group of
 * identical items is one row. The Shift-tooltip reports the fixed rank within the whole tab/chip instead.
 */
public class BestInPackScreen extends Screen {

    private static final int HEADER_H = 14;
    private static final int HEADER_PAD = 6; // left + right padding of a header label
    private static final int TAB_Y = 22;
    private static final int TOOLS_Y = 48;
    private static final int CHIPS_Y = 72;
    private static final int CHIP_H = 16;
    private static final int BOTTOM_PAD = 46;
    private static final int SCROLLBAR_W = 6;
    private static final int HSCROLL_H = 6;
    private static final int ENCHANTED_GAP = 8;
    private static final int ITEM_MIN_W = 140;
    private static final int ITEM_MAX_W = 260;


    private static final String ELLIPSIS = "…";
    private static final String ARROW_DOWN = "▼", ARROW_UP = "▲";

    /** Rows with identical stats collapsed into one line. */
    private static final class Group {
        final Row head;
        final List<Row> others;
        /** The texts of the line, worked out when it first comes into view. */
        Line line;

        Group(Row head, List<Row> others) {
            this.head = head;
            this.others = others;
        }

        int size() { return 1 + others.size(); }
    }

    /**
     * What a line shows, cut to the width of its columns, and where in them it starts. The list is made anew whenever it
     * changes (search, sort, chips, columns), so a line never has to be worked out twice.
     */
    private static final class Line {
        final boolean known;
        String place, count, name;
        int placeW, countW;
        /** By scrolling column: the text, its distance from the left edge of the column, and its colour. */
        final String[] cells;
        final int[] offsets, colors;

        Line(boolean known, int columns) {
            this.known = known;
            this.cells = new String[columns];
            this.offsets = new int[columns];
            this.colors = new int[columns];
        }
    }

    //#if MC >= 1.21.11
    //$$ private static final net.minecraft.resources.Identifier LIST_BACKGROUND = Ids.vanilla("textures/gui/inworld_menu_list_background.png");
    //#else
    private static final net.minecraft.resources.ResourceLocation LIST_BACKGROUND = Ids.vanilla("textures/gui/inworld_menu_list_background.png");
    //#endif

    //#if MC >= 1.20.2
    private static final WidgetSprites GEAR = new WidgetSprites(Ids.of("bestinpack", "gear"), Ids.of("bestinpack", "gear_hover"));
    //#else
    //$$ // 1.20.1 has no sprite atlas for buttons: one texture with the normal gear on top and the hover gear below.
    //$$ private static final net.minecraft.resources.ResourceLocation GEAR_TEXTURE = Ids.of("bestinpack", "textures/gui/gear_button.png");
    //#endif

    /** A column (by its key: the tables with and without enchantments have different ones) and the direction. */
    private record Sort(String key, boolean descending) {}

    /** Remembered between openings. */
    private static Category lastCategory = Category.FOOD;
    private static Boolean lastDetails = null; // null = not touched this session, use the config default
    private static boolean lastEnchanted = false;
    private static final Map<Category, Sort> lastSort = new EnumMap<>(Category.class);
    private static final Map<Category, String> lastFacet = new EnumMap<>(Category.class);

    private final Screen parent;
    private final Config config = Config.reload();
    private final Theme theme = Theme.of(config.style == null ? Config.Style.DARK : config.style);
    /** What the modpack set in overrides.json is shown as such (its "showMarks"). */
    private final boolean marks = com.bestinpack.config.Overrides.get().showMarks;
    private boolean overrideProblemsShown;
    private final int rowH = theme.rowH();
    private Category category = config.rememberTab ? lastCategory : Category.FOOD;
    private Table table;
    private final List<Group> visible = new ArrayList<>();
    private int sortCol = -1;
    private boolean sortDesc = true;
    private boolean haveOnly = false;
    private boolean details = lastDetails != null ? lastDetails : config.detailsByDefault;
    /** The "Enchanted" switch: armor and weapons with the best enchantments they can have. */
    private boolean enchanted = lastEnchanted;
    /** The rankings that are shown ({@link ItemIndex#version}); when there are newer ones, the list is made again. */
    private int version = -1;
    /** Items in the list, all rows of every line. */
    private int listedItems;
    private String facet = null; // null = all
    private Set<Item> haveItems = Set.of();
    /**
     * In the armor and weapon tabs: the rows of the pieces the player carries – the ranked row with the numbers of
     * the piece, or a row of its own ({@link Row#own}) for a piece no ranked row matches.
     */
    private Set<Row> haveRows = Set.of();
    private String search = "";
    private double scroll = 0;
    private double hScroll = 0;
    private Component statusOverride;
    private long statusOverrideUntil;
    /** Items in the current view the player knows (onlyDiscovered), for the status line. */
    private int knownCount;
    /** Discovery version the list was built with – rebuilt when the player picks up something new. */
    private int discoveryVersion = -1;

    /** Item to scroll to and outline right after opening (open key over an item), and how long the outline stays. */
    private Item jumpItem;
    private Item highlightItem;
    private long highlightUntil;
    /** The stack that was under the pointer – tells the pieces of gear that is ranked piece by piece apart. */
    private ItemStack jumpPiece;
    private ItemStack highlightPiece;
    private Row highlightRow;
    /** The stack to jump to once there are rankings: the open key was pressed over it before the first were finished. */
    private ItemStack aim;
    /**
     * A player's own piece of gear the open key was pressed over – built from other parts than the ranked samples,
     * so it has no row of its own. It is listed as a guest while this screen is open, where it would rank.
     */
    private ItemStack guestPiece;
    /** The screen was opened over an item the player has not discovered yet (onlyDiscovered): no jump, a status line. */
    private boolean undiscoveredJump;
    private int haveTicks;
    /** The stacks the player carried at the last look, to see at a glance that nothing has changed. */
    private List<ItemStack> carried = List.of();
    private Category carriedFor;

    /**
     * Icons are drawn for the first time a few at a time: with models that are loaded when they are first needed
     * (ModernFix's dynamic resources, common in big packs) a page of new icons can take a tenth of a second, which is
     * felt as a hitch in every new part of the list. What does not fit into a frame follows in the next ones.
     */
    private static final long NEW_ICONS_PER_FRAME = 3_000_000L; // nanoseconds
    /** The lines whose icon was drawn in the last frame and in this one. */
    private Set<Group> iconsBefore = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private Set<Group> iconsNow = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private long newIconTime;
    private int iconsWaiting;
    /** Icons that will be needed soon, loaded while the list rests (see {@link #prepareIcons}). */
    private static final long NEXT_ICONS_PER_FRAME = 3_000_000L; // nanoseconds, on average
    /** What the last ones took longer than that: a heavy one is followed by frames without any. */
    private long nextIconsOwed;
    private java.util.Iterator<Row> nextIcons;
    private final Set<Object> prepared = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private int restingAt = -1, restingFrames;

    // Scrollbar dragging
    private boolean draggingV, draggingH;
    private double dragGrab;

    private EditBox searchField;
    private Button haveButton;
    private Button detailsButton;
    private Button helpButton;
    /** Only in the tabs of things that can be enchanted. */
    private Button enchantButton;
    private final Map<Category, Button> tabButtons = new EnumMap<>(Category.class);
    private final List<Button> chipButtons = new ArrayList<>();
    private final Map<String, Button> chipByFacet = new HashMap<>();

    // Layout computed in layoutColumns()
    private int headerY;
    private List<Column> frozenCols = List.of();
    private List<Column> scrollCols = List.of();
    private int[] frozenX = new int[0], frozenW = new int[0];
    private int[] scrollX = new int[0], scrollW = new int[0]; // scrollX relative to viewport start
    private int[] scrollCol = new int[0]; // the position of each scrolling column in the table
    private final Map<String, String> labels = new HashMap<>(); // of the columns, by key
    private int tableX, tableW, frozenTotalW, scrollTotalW, viewportW, listTop, listBottom;

    public BestInPackScreen(Screen parent) {
        super(Component.translatable("bestinpack.screen.title"));
        this.parent = parent;
        lastSort.remove(category);   // a screen opens the way its tab is ranked
    }

    /**
     * A screen that opens on the given item: its tab, its chip, natural sort, no search – scrolled to the row and
     * with the row outlined. Falls back to the normal screen when the item is not ranked anywhere. While the first
     * rankings are still being made, the screen jumps to the item as soon as they are there.
     */
    public static BestInPackScreen openAt(Screen parent, ItemStack hovered) {
        BestInPackScreen s = new BestInPackScreen(parent);
        if (ItemIndex.ready()) s.aimAt(hovered);
        else s.aim = hovered.copy();
        return s;
    }

    private void aimAt(ItemStack hovered) {
        Item item = hovered.getItem();
        // onlyDiscovered: an item the player never had is a "???" row. The open key over it (in a recipe viewer, a
        // chest) must not point at that row - the screen opens as usual and says why.
        if (com.bestinpack.client.Discovery.active() && !com.bestinpack.client.Discovery.isKnown(item)) {
            undiscoveredJump = true;
            return;
        }
        // Food, armor and tools before fuel – a wooden sword is more interesting as a sword than as firewood.
        for (Category cat : Category.values()) {
            Table t = ItemIndex.table(cat);
            if (t == null || (cat == Category.FUEL && !ItemIndex.hasFuelData())) continue;
            // Armor, weapons and tools: the row of this very piece. A piece with numbers no ranked row has (the
            // player's own) joins the list as a guest, where it would rank. Food and fuel go by item.
            Row target = ItemIndex.pieceRow(cat, hovered);
            if (target != null && target.own) guestPiece = hovered.copy();
            if (target == null) for (Row r : t.rows) if (r.item == item) { target = r; break; }
            if (target == null) continue;
            category = cat;
            lastCategory = cat;
            lastFacet.put(cat, target.facet != null && t.facets().contains(target.facet) ? target.facet : null);
            lastSort.remove(cat);
            sortCol = -1;
            jumpItem = item;
            jumpPiece = hovered.copy();
            return;
        }
    }

    // ------------------------------------------------------------------ setup

    @Override
    protected void init() {
        ItemIndex.look();
        tabButtons.clear();
        int tabW = Math.min(92, (this.width - 40) / Category.values().length), gap = 4;
        int totalTabs = Category.values().length * tabW + (Category.values().length - 1) * gap;
        int tx = (this.width - totalTabs) / 2;
        for (Category cat : Category.values()) {
            Button b = Button.builder(cat.label(), btn -> switchCategory(cat))
                    .bounds(tx, TAB_Y, tabW, 20).build();
            tabButtons.put(cat, b);
            this.addRenderableWidget(b);
            tx += tabW + gap;
        }

        int toolsW = Math.min(this.width - 20, 560);
        int toolsX = (this.width - toolsW) / 2;
        int haveW = 50, detailsW = 56, smallW = 20;
        int searchW = toolsW - haveW - detailsW - smallW - 12;
        searchField = new EditBox(this.font, toolsX, TOOLS_Y, searchW, 20, Component.translatable("bestinpack.search.hint"));
        searchField.setMaxLength(100);
        searchField.setHint(Component.translatable("bestinpack.search.hint"));
        searchField.setValue(search);
        searchField.setResponder(s -> {
            search = s;
            applyFilter();
        });
        this.addRenderableWidget(searchField);

        int bx = toolsX + searchW + 4;
        haveButton = Button.builder(haveLabel(), btn -> {
            haveOnly = !haveOnly;
            btn.setMessage(haveLabel());
            applyFilter();
        }).bounds(bx, TOOLS_Y, haveW, 20).build();
        haveButton.setTooltip(Tooltip.create(Component.translatable("bestinpack.button.have.tooltip")));
        this.addRenderableWidget(haveButton);
        bx += haveW + 4;

        detailsButton = Button.builder(detailsLabel(), btn -> {
            details = !details;
            lastDetails = details;
            btn.setMessage(detailsLabel());
            hScroll = 0;
            layoutColumns();
            applyFilter();
        }).bounds(bx, TOOLS_Y, detailsW, 20).build();
        detailsButton.setTooltip(Tooltip.create(Component.translatable("bestinpack.button.details.tooltip")));
        this.addRenderableWidget(detailsButton);
        bx += detailsW + 4;

        helpButton = Button.builder(Component.literal("?"), btn -> {}).bounds(bx, TOOLS_Y, smallW, 20).build();
        helpButton.setTooltip(Tooltip.create(helpText()));
        this.addRenderableWidget(helpButton);

        this.addRenderableWidget(Button.builder(Component.translatable("bestinpack.button.done"), btn -> this.onClose())
                .bounds(this.width / 2 - 50, this.height - 26, 100, 20).build());

        // Settings live in config/bestinpack/ – the gear opens that folder, like JEI's wrench.
        //#if MC >= 1.20.2
        ImageButton gear = new ImageButton(this.width - 30, this.height - 26, 20, 20, GEAR,
                btn -> {
                    prepareConfigFolder();
                    Gfx.openFolder(Config.dir());
                }, Component.translatable("bestinpack.button.config"));
        //#else
        //$$ ImageButton gear = new ImageButton(this.width - 30, this.height - 26, 20, 20, 0, 0, 20, GEAR_TEXTURE, 20, 40,
        //$$         btn -> {
        //$$             prepareConfigFolder();
        //$$             Gfx.openFolder(Config.dir());
        //$$         }, Component.translatable("bestinpack.button.config"));
        //#endif
        gear.setTooltip(Tooltip.create(Component.translatable("bestinpack.button.config.tooltip")));
        this.addRenderableWidget(gear);

        loadTable();
        int problems = com.bestinpack.config.Overrides.get().problems.size();
        if (problems > 0 && !overrideProblemsShown) {
            overrideProblemsShown = true;
            setStatus(Component.translatable("bestinpack.status.overrides", problems).withStyle(ChatFormatting.RED), 10000);
        }
        jump();
    }

    /** Goes to the item the screen was opened over, if it was. */
    private void jump() {
        if (jumpItem != null) {
            // The row of the piece under the pointer; a piece that is not ranked itself shows its item's first row.
            if (!jumpTo(jumpItem, jumpPiece) && jumpPiece != null) jumpTo(jumpItem, null);
            jumpItem = null;
            jumpPiece = null;
        }
        if (undiscoveredJump) {
            undiscoveredJump = false;
            setStatus(Component.translatable("bestinpack.tooltip.undiscovered"), 6000);
        }
    }

    /** Scrolls to the row of the item (and piece, when one is given) and outlines it; false when it is not listed. */
    private boolean jumpTo(Item item, ItemStack piece) {
        if (table == null) return false;
        search = "";
        searchField.setValue("");
        haveOnly = false;
        haveButton.setMessage(haveLabel());
        sortCol = table.sortFor(facet);
        sortDesc = table.columns.get(sortCol).descDefault();
        applyFilter();
        Row target = piece == null ? null : pieceRow(piece);
        if (piece != null && target == null && (category == Category.ARMOR || category == Category.WEAPONS)) return false;
        for (int i = 0; i < visible.size(); i++) {
            Group g = visible.get(i);
            if (!holds(g, item, target)) continue;
            scroll = (i - visibleRows() / 2) * (double) rowH;
            clampScroll();
            highlightItem = item;
            highlightRow = target;
            highlightPiece = piece;
            highlightUntil = System.currentTimeMillis() + 8000;
            Row shown = target != null ? target : g.head;
            setStatus(Component.translatable("bestinpack.status.jumped", shown.stack.getHoverName()));
            return true;
        }
        return false;
    }

    /** Four short lines – a taller tooltip does not fit on small windows. */
    /** One short line per control – "what you do: what happens". */
    private Component helpText() {
        List<Component> lines = new ArrayList<>();
        // Title line: Minecraft leaves a small gap under the first tooltip line, so give it a heading.
        lines.add(Component.translatable("bestinpack.help.title").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("bestinpack.help.sort"));
        if (RecipeViewers.available() != null) {
            lines.add(Component.translatable("bestinpack.help.click", RecipeViewers.recipeKeyName()));
            lines.add(Component.translatable("bestinpack.help.uses", RecipeViewers.usesKeyName()));
        } else {
            lines.add(Component.translatable("bestinpack.help.click.noviewer"));
        }
        lines.add(Component.translatable("bestinpack.help.filter"));
        if (config.openKeyInMenus) {
            Component key = com.bestinpack.client.BestInPackClient.openKey != null
                    ? com.bestinpack.client.BestInPackClient.openKey.getTranslatedKeyMessage() : Component.literal("B");
            lines.add(Component.empty().append(key.copy().withStyle(ChatFormatting.YELLOW)).append(Component.translatable("bestinpack.help.jump")));
        }
        switch (config.tooltipRank) {
            case SHIFT -> lines.add(Component.translatable("bestinpack.help.shift"));
            case ALWAYS -> lines.add(Component.translatable("bestinpack.help.always"));
            default -> {}
        }
        lines.add(Component.translatable("bestinpack.help.green"));
        lines.add(Component.translatable("bestinpack.help.plus"));
        if (marks && !com.bestinpack.config.Overrides.get().isEmpty()) lines.add(Component.translatable("bestinpack.help.mark"));
        MutableComponent t = Component.empty();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) t.append("\n");
            t.append(lines.get(i));
        }
        return t;
    }

    private Component haveLabel() {
        Component base = Component.translatable("bestinpack.button.have");
        return haveOnly ? Component.literal("✔ ").append(base) : base;
    }

    private Component detailsLabel() {
        Component base = Component.translatable("bestinpack.button.details");
        return details ? Component.literal("✔ ").append(base) : base;
    }

    private void switchCategory(Category cat) {
        if (cat == category) return;
        rememberSort();
        category = cat;
        lastCategory = cat;
        scroll = 0;
        hScroll = 0;
        sortCol = -1;
        loadTable();
    }

    /** Remembers how the list is sorted – unless it is the way the tab is ranked, which is where every list starts. */
    private void rememberSort() {
        if (table == null || sortCol < 0) return;
        if (naturalOrder()) lastSort.remove(category);
        else lastSort.put(category, new Sort(table.columns.get(sortCol).key(), sortDesc));
    }

    /** True while the list shows armor or weapons with enchantments. */
    private boolean enchantedShown() {
        return enchanted && ItemIndex.enchantedTable(category) != null;
    }

    /** Shows the table of the tab: sorted as it was last (when no column is set), otherwise the way it is ranked. */
    private void loadTable() {
        for (Map.Entry<Category, Button> e : tabButtons.entrySet()) {
            e.getValue().active = e.getKey() != category;
        }
        version = ItemIndex.version();
        table = enchantedShown() ? ItemIndex.enchantedTable(category) : ItemIndex.table(category);
        if (category == Category.FUEL && !ItemIndex.hasFuelData()) table = null;

        facet = lastFacet.get(category);
        if (table != null && facet != null && !table.facets().contains(facet)) facet = null;

        if (table != null && (sortCol < 0 || sortCol >= table.columns.size())) {
            Sort last = lastSort.get(category);
            sortCol = last == null ? -1 : table.indexOf(last.key());
            sortDesc = last != null && last.descending();
            if (sortCol < 0) {
                sortCol = table.sortFor(facet);
                sortDesc = table.columns.get(sortCol).descDefault();
            }
        }
        carriedFor = null;
        buildChips();
        layoutColumns();
        applyFilter();
    }

    /** New rankings took the place of those on screen: the same view of the new ones, at the same place in the list. */
    private void refresh() {
        double down = scroll, sideways = hScroll;
        rememberSort();
        sortCol = -1;
        if (aim != null && ItemIndex.ready()) {
            aimAt(aim);
            aim = null;
        }
        loadTable();
        scroll = down;
        hScroll = sideways;
        clampScroll();
        if (highlightPiece != null) highlightRow = pieceRow(highlightPiece);
        jump();
    }

    private void toggleEnchanted() {
        rememberSort();
        sortCol = -1;
        enchanted = !enchanted;
        lastEnchanted = enchanted;
        scroll = 0;
        hScroll = 0;
        loadTable();
    }

    private Component enchantedLabel(boolean small) {
        Component base = Component.translatable(small ? "bestinpack.button.enchanted.short" : "bestinpack.button.enchanted");
        return enchanted ? Component.literal("✔ ").append(base) : base;
    }

    private void buildChips() {
        for (Button b : chipButtons) this.removeWidget(b);
        chipButtons.clear();
        chipByFacet.clear();
        enchantButton = null;
        if (table == null || table.facets().isEmpty()) return;

        List<String> labels = new ArrayList<>();
        labels.add(null);
        labels.addAll(table.facets());
        int total = 0;
        int[] widths = new int[labels.size()];
        for (int i = 0; i < labels.size(); i++) {
            widths[i] = this.font.width(chipText(labels.get(i))) + 12;
            total += widths[i] + 3;
        }
        // The switch for enchantments sits at the end of the row, a little apart from the chips. It is measured with its
        // check mark, so that nothing moves when it is clicked.
        boolean canEnchant = ItemIndex.enchantedTable(category) != null, small = false;
        int enchantW = 0;
        if (canEnchant) {
            int mark = this.font.width("✔ ") + 12;
            enchantW = this.font.width(Component.translatable("bestinpack.button.enchanted")) + mark;
            if (total + ENCHANTED_GAP + enchantW > this.width - 8) {
                small = true;
                enchantW = this.font.width(Component.translatable("bestinpack.button.enchanted.short")) + mark;
            }
            total += ENCHANTED_GAP + enchantW;
        }
        int x = Math.max(2, (this.width - total) / 2);
        for (int i = 0; i < labels.size(); i++) {
            String f = labels.get(i);
            Button b = Button.builder(chipText(f), btn -> selectFacet(f))
                    .bounds(x, CHIPS_Y, widths[i], CHIP_H).build();
            chipButtons.add(b);
            chipByFacet.put(f == null ? "" : f, b);
            this.addRenderableWidget(b);
            x += widths[i] + 3;
        }
        if (canEnchant) {
            enchantButton = Button.builder(enchantedLabel(small), btn -> toggleEnchanted())
                    .bounds(x + ENCHANTED_GAP, CHIPS_Y, enchantW, CHIP_H).build();
            enchantButton.setTooltip(Tooltip.create(Component.translatable("bestinpack.button.enchanted.tooltip")));
            chipButtons.add(enchantButton);
            this.addRenderableWidget(enchantButton);
        }
        updateChipStates();
    }

    private Component chipText(String f) {
        if (f == null) return Component.translatable("bestinpack.chip.all");
        String key = "bestinpack.chip." + f.toLowerCase(Locale.ROOT).replace(' ', '_');
        return net.minecraft.locale.Language.getInstance().has(key) ? Component.translatable(key) : Component.literal(f);
    }

    private void updateChipStates() {
        for (Map.Entry<String, Button> e : chipByFacet.entrySet()) {
            boolean selected = e.getKey().isEmpty() ? facet == null : e.getKey().equals(facet);
            e.getValue().active = !selected;
        }
    }

    private void selectFacet(String f) {
        if ((f == null && facet == null) || (f != null && f.equals(facet))) return;
        facet = f;
        lastFacet.put(category, f);
        // A chip usually has a more natural ranking than the tab default (Score for pickaxes, DPS for weapons).
        sortCol = table.sortFor(f);
        sortDesc = table.columns.get(sortCol).descDefault();
        scroll = 0;
        hScroll = 0;
        updateChipStates();
        layoutColumns();
        applyFilter();
    }

    /**
     * What the gear button does before it opens the folder: both files are there to be edited. Files that exist are
     * left as they are – they may have been edited since this screen read them.
     */
    public void prepareConfigFolder() {
        config.ensureFile();
        com.bestinpack.config.Overrides.get(); // writes overrides.json when there is none
    }

    /** The row of a piece of gear in the table that is shown (with or without enchantments), or null. */
    private Row pieceRow(ItemStack piece) {
        Row r = ItemIndex.pieceRow(category, piece);
        return r != null && enchantedShown() ? ItemIndex.enchanted(category, r) : r;
    }

    private void collectHave(Minecraft client) {
        List<ItemStack> stacks = new ArrayList<>();
        Player player = client.player;
        if (player != null) {
            Inventory inv = player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack s = inv.getItem(i);
                if (!s.isEmpty()) stacks.add(s);
            }
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                ItemStack s = player.getItemBySlot(slot);
                if (!s.isEmpty()) stacks.add(s);
            }
        }
        // Whatever the server changes in the inventory comes as a new stack: the very same stacks are nothing new, and
        // telling pieces of gear apart takes a moment.
        if (carriedFor == category && sameObjects(stacks, carried)) return;
        carried = stacks;
        carriedFor = category;
        Set<Item> set = new HashSet<>();
        for (ItemStack s : stacks) set.add(s.getItem());
        haveItems = set;
        Set<Row> rows = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        if (category == Category.ARMOR || category == Category.WEAPONS) {
            for (ItemStack s : stacks) {
                Row r = pieceRow(s);
                if (r != null) rows.add(r);
            }
        }
        haveRows = rows;
    }

    private static boolean sameObjects(List<ItemStack> a, List<ItemStack> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (a.get(i) != b.get(i)) return false;
        return true;
    }

    /** True when the player carries this row's item – armor, weapons and tools: a piece with the numbers of the row. */
    private boolean have(Row r) {
        if (category == Category.ARMOR || category == Category.WEAPONS) return haveRows.contains(r);
        return haveItems.contains(r.item);
    }

    /**
     * Rows of pieces that are not part of the table because no ranked row has their numbers (gear built from parts,
     * a sword with a bonus of its own): those the player carries while "Have" is on, and the piece the open key was
     * pressed over. The ranking itself stays what the index ranked.
     */
    private List<Row> ownRows() {
        if (table == null || (category != Category.ARMOR && category != Category.WEAPONS)) return List.of();
        if (guestPiece == null && !haveOnly) return List.of();
        List<Row> out = new ArrayList<>();
        if (guestPiece != null) {
            Row guest = pieceRow(guestPiece);
            if (guest != null && guest.own) out.add(guest);
        }
        if (haveOnly) {
            for (Row r : haveRows) {
                if (!r.own || out.contains(r)) continue;
                boolean twin = false;   // two pieces with the same numbers and name are one row
                for (Row o : out) if (o.item == r.item && o.name.equals(r.name) && o.sameStats(r)) { twin = true; break; }
                if (!twin) out.add(r);
            }
        }
        return out;
    }

    /** True while the list is ordered the way the tab or chip is ranked: its own column, best first. */
    private boolean naturalOrder() {
        if (table == null) return false;
        int col = sortCol >= 0 && sortCol < table.columns.size() ? sortCol : table.defaultSort;
        return col == table.sortFor(facet) && sortDesc == table.columns.get(col).descDefault();
    }

    /** True for a row the modpack placed on top of the ranking that is shown, while the list is in that order. */
    private boolean placedByPack(Row r) {
        return marks && r.pin(rankView()) != null && naturalOrder();
    }

    /** Key of the rank view the "#" column shows: the chip when one is selected, otherwise the whole tab. */
    private String rankView() {
        return facet == null ? "" : facet;
    }

    /** Which stat columns are on screen right now: all of them with Details, otherwise the tab's essentials. */
    private boolean isShown(Column c) {
        if (c.kind() == Column.Kind.RANK || c.kind() == Column.Kind.ITEM || c.kind() == Column.Kind.MOD) return true;
        if (table.hidesFacetColumn(facet) && c.key().equals(table.facetColumn())) return false;
        if (table.isHidden(facet, c.key())) return false;
        return details || table.essential(facet).contains(c.key());
    }

    private void layoutColumns() {
        boolean chips = table != null && !table.facets().isEmpty();
        headerY = chips ? CHIPS_Y + CHIP_H + 8 : TOOLS_Y + 26;
        listTop = headerY + HEADER_H + 2;
        listBottom = this.height - BOTTOM_PAD;
        if (table == null) {
            frozenCols = List.of();
            scrollCols = List.of();
            return;
        }
        int available = this.width - 16 - SCROLLBAR_W;
        List<Column> frozen = new ArrayList<>();
        List<Column> scrolling = new ArrayList<>();
        for (Column c : table.columns) {
            if (!isShown(c)) continue;
            if (c.kind() == Column.Kind.RANK || c.kind() == Column.Kind.ITEM) frozen.add(c);
            else scrolling.add(c);
        }
        // Sorting by a column that is now hidden would be invisible – fall back to the natural one.
        if (!isShown(table.columns.get(sortCol))) {
            sortCol = table.sortFor(facet);
            sortDesc = table.columns.get(sortCol).descDefault();
        }

        int rankW = 0;
        for (Column c : frozen) if (c.kind() == Column.Kind.RANK) rankW += c.width();

        // The mod column grows to fit the longest mod name in the table (capped), so names are not chopped.
        int modW = 52;
        for (String mod : table.modNames()) {
            modW = Math.max(modW, this.font.width(mod) + 6);
            if (modW >= 96) break;
        }
        modW = Math.min(modW, 96);

        // Every header must fit its label plus the sort arrow, so the arrow never gets clipped.
        int arrowW = this.font.width(ARROW_DOWN) + 1;
        labels.clear();
        for (Column c : table.columns) labels.put(c.key(), c.label().getString());
        // The widest digit of the font stands for all of them: a column's numbers are known by their shapes ("00.0").
        char digit = '0';
        for (char d = '1'; d <= '9'; d++) if (this.font.width(String.valueOf(d)) > this.font.width(String.valueOf(digit))) digit = d;
        int[] widths = new int[scrolling.size()];
        for (int i = 0; i < scrolling.size(); i++) {
            Column c = scrolling.get(i);
            int base = c.kind() == Column.Kind.MOD ? modW : c.width();
            int labelW = this.font.width(labels.get(c.key())) + HEADER_PAD + (c.sortable() ? arrowW : 0);
            widths[i] = Math.max(base, labelW);
            if (c.kind() == Column.Kind.NUMBER) {
                int valueW = 0;
                for (String shape : table.shapes(table.columns.indexOf(c))) valueW = Math.max(valueW, this.font.width(shape.replace('0', digit)));
                widths[i] = Math.max(widths[i], valueW + 8);
            }
        }
        scrollTotalW = 0;
        for (int w : widths) scrollTotalW += w;

        // The item name has priority: if it would get less than ITEM_MIN_W, shrink the text columns
        // (Effects, Notes, Bonuses) down to 70 px first; what still does not fit scrolls sideways.
        int deficit = ITEM_MIN_W - (available - rankW - scrollTotalW);
        for (int i = scrolling.size() - 1; i >= 0 && deficit > 0; i--) {
            if (scrolling.get(i).kind() != Column.Kind.TEXT) continue;
            int cut = Math.min(deficit, widths[i] - 70);
            if (cut > 0) {
                widths[i] -= cut;
                scrollTotalW -= cut;
                deficit -= cut;
            }
        }
        int itemW = Mth.clamp(available - rankW - scrollTotalW, ITEM_MIN_W, ITEM_MAX_W);
        frozenTotalW = rankW + itemW;
        viewportW = Math.max(40, Math.min(scrollTotalW, available - frozenTotalW));
        tableW = frozenTotalW + viewportW;
        tableX = (this.width - tableW - SCROLLBAR_W) / 2;

        frozenCols = frozen;
        frozenX = new int[frozen.size()];
        frozenW = new int[frozen.size()];
        int x = tableX;
        for (int i = 0; i < frozen.size(); i++) {
            Column c = frozen.get(i);
            int w = c.kind() == Column.Kind.ITEM ? itemW : c.width();
            frozenX[i] = x;
            frozenW[i] = w;
            x += w;
        }
        scrollCols = scrolling;
        scrollX = new int[scrolling.size()];
        scrollW = new int[scrolling.size()];
        scrollCol = new int[scrolling.size()];
        int sx = 0;
        for (int i = 0; i < scrolling.size(); i++) {
            scrollX[i] = sx;
            scrollW[i] = widths[i];
            scrollCol[i] = table.columns.indexOf(scrolling.get(i));
            sx += scrollW[i];
        }
        clampScroll();
    }

    private int viewportX() {
        return tableX + frozenTotalW;
    }

    private boolean needsHScroll() {
        return scrollTotalW > viewportW;
    }

    // ------------------------------------------------------------------ filtering & sorting

    private void applyFilter() {
        visible.clear();
        listedItems = 0;
        restingAt = -1;
        if (table == null) return;
        collectHave(Minecraft.getInstance()); // keeps "Have" and the green names current

        String raw = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        List<String> terms = new ArrayList<>();
        List<String> mods = new ArrayList<>();
        List<String> notTerms = new ArrayList<>();
        List<String> notMods = new ArrayList<>();
        for (String tok : raw.split("\\s+")) {
            if (tok.isEmpty()) continue;
            boolean not = tok.startsWith("-");
            if (not) tok = tok.substring(1);
            if (tok.startsWith("@")) {
                if (tok.length() > 1) (not ? notMods : mods).add(tok.substring(1));
            } else if (!tok.isEmpty()) {
                (not ? notTerms : terms).add(tok);
            }
        }

        List<Row> rows = new ArrayList<>();
        boolean masking = com.bestinpack.client.Discovery.active();
        boolean searching = !terms.isEmpty() || !mods.isEmpty() || !notTerms.isEmpty() || !notMods.isEmpty();
        knownCount = 0;
        // Shown the way it is ranked, the list is in order already – all that is left to do is to pick the rows.
        boolean natural = naturalOrder();
        String view = rankView();
        List<Row> ranked = natural ? table.order(view) : null;
        List<Row> listed = ranked != null ? ranked : table.rows;
        List<Row> own = ownRows();
        if (!own.isEmpty()) {
            List<Row> all = new ArrayList<>(listed.size() + own.size());
            all.addAll(listed);
            all.addAll(own);
            listed = all;
        }
        for (Row r : listed) {
            if (haveOnly && !have(r)) continue;
            if (facet != null && !r.facets.contains(facet)) continue;
            boolean known = !masking || com.bestinpack.client.Discovery.isKnown(r.item);
            if (!known && searching) continue; // a name search must not reveal undiscovered items
            boolean ok = true;
            for (String m : mods) {
                if (!(r.modId.contains(m) || r.modName.toLowerCase(Locale.ROOT).contains(m))) { ok = false; break; }
            }
            if (!ok) continue;
            for (String t : terms) {
                if (!(r.nameLower.contains(t) || r.id.contains(t))) { ok = false; break; }
            }
            if (!ok) continue;
            for (String m : notMods) {
                if (r.modId.contains(m) || r.modName.toLowerCase(Locale.ROOT).contains(m)) { ok = false; break; }
            }
            if (!ok) continue;
            for (String t : notTerms) {
                if (r.nameLower.contains(t) || r.id.contains(t)) { ok = false; break; }
            }
            if (ok) {
                rows.add(r);
                if (known) knownCount++;
            }
        }

        int col = sortCol >= 0 && sortCol < table.columns.size() ? sortCol : table.defaultSort;
        if (ranked == null || !own.isEmpty()) {
            java.util.Comparator<Row> order = table.tableComparator(col, sortDesc);
            // "Best first" is the ranking itself: what the modpack placed on top (overrides.json) leads it.
            if (natural) order = ItemIndex.pinsFirst(view).thenComparing(order);
            rows.sort(order);
        }

        // Identical stats sort next to each other (the comparator covers every column), so one pass collapses them.
        Group current = null;
        for (Row r : rows) {
            boolean same = current != null && current.head.sameStats(r)
                    && (!natural || java.util.Objects.equals(current.head.pin(view), r.pin(view)))
                    && (!marks || current.head.changed() == r.changed());
            if (config.collapseIdentical && same) {
                current.others.add(r);
            } else {
                current = new Group(r, new ArrayList<>());
                visible.add(current);
            }
        }
        if (masking) {
            List<Group> split = new ArrayList<>();
            for (Group g : visible) {
                List<Row> all = new ArrayList<>();
                all.add(g.head);
                all.addAll(g.others);
                List<Row> known = new ArrayList<>(), unknown = new ArrayList<>();
                for (Row r : all) (com.bestinpack.client.Discovery.isKnown(r.item) ? known : unknown).add(r);
                if (!known.isEmpty()) split.add(new Group(known.get(0), new ArrayList<>(known.subList(1, known.size()))));
                if (!unknown.isEmpty()) split.add(new Group(unknown.get(0), new ArrayList<>(unknown.subList(1, unknown.size()))));
            }
            Column.Kind k = table.columns.get(col).kind();
            if (k == Column.Kind.ITEM || k == Column.Kind.MOD) {
                // sorting by name would hint at what the "???" rows are – keep them at the end instead
                List<Group> known = new ArrayList<>(), unknown = new ArrayList<>();
                for (Group g : split) (isKnown(g) ? known : unknown).add(g);
                split = known;
                split.addAll(unknown);
            }
            visible.clear();
            visible.addAll(split);
        }
        // The row shows the most familiar member of a group, not the alphabetically first one: something you
        // carry wins, otherwise the one the game registers first (vanilla before mods, Coal before Charcoal).
        for (int i = 0; i < visible.size(); i++) {
            Group g = visible.get(i);
            if (g.others.isEmpty()) continue;
            Row best = g.head;
            for (Row o : g.others) if (preferAsHead(o, best)) best = o;
            if (best != g.head) {
                List<Row> others = new ArrayList<>(g.others);
                others.remove(best);
                others.add(g.head);
                others.sort((a, b) -> Integer.compare(a.rawId, b.rawId));
                visible.set(i, new Group(best, others));
            }
        }
        for (Group g : visible) listedItems += g.size();
        discoveryVersion = com.bestinpack.client.Discovery.version();
        clampScroll();
    }

    /** False for a "???" row: the onlyDiscovered setting is on and the player never had this item. */
    private static boolean isKnown(Group g) {
        return com.bestinpack.client.Discovery.isKnown(g.head.item);
    }

    private boolean preferAsHead(Row candidate, Row current) {
        boolean cHave = have(candidate), hHave = have(current);
        if (cHave != hHave) return cHave;
        return candidate.rawId < current.rawId;
    }

    private void toggleSort(int tableColIndex) {
        if (table == null) return;
        Column c = table.columns.get(tableColIndex);
        if (!c.sortable()) return;
        if (sortCol == tableColIndex) {
            sortDesc = !sortDesc;
        } else {
            sortCol = tableColIndex;
            sortDesc = c.descDefault();
        }
        applyFilter();
    }

    private int listEnd() {
        return needsHScroll() ? listBottom - HSCROLL_H - 2 : listBottom;
    }

    private int visibleRows() {
        return Math.max(1, (listEnd() - listTop) / rowH);
    }

    private double maxScroll() {
        return Math.max(0, (visible.size() - visibleRows()) * (double) rowH);
    }

    private void clampScroll() {
        scroll = Mth.clamp(scroll, 0, maxScroll());
        hScroll = Mth.clamp(hScroll, 0, Math.max(0, scrollTotalW - viewportW));
    }

    private void setStatus(Component text) {
        setStatus(text, 4000);
    }

    private void setStatus(Component text, long millis) {
        statusOverride = text;
        statusOverrideUntil = System.currentTimeMillis() + millis;
    }

    // ------------------------------------------------------------------ scrollbar geometry

    private boolean hasVScroll() {
        return visible.size() > visibleRows();
    }

    private int panelLeft() {
        return tableX - 4;
    }

    private int panelRight() {
        return tableX + tableW + 4;
    }

    /** [x, y, w, h] of the vertical thumb, or null when nothing scrolls. The track sits just outside the panel. */
    private int[] vThumb() {
        if (!hasVScroll()) return null;
        int trackX = panelRight();
        int trackH = listEnd() - listTop;
        int thumbH = Math.max(12, (int) ((double) visibleRows() / visible.size() * trackH));
        double max = maxScroll();
        int thumbY = listTop + (int) ((trackH - thumbH) * (max > 0 ? scroll / max : 0));
        return new int[]{trackX, thumbY, SCROLLBAR_W, thumbH};
    }

    /** [x, y, w, h] of the horizontal thumb, or null when nothing scrolls. */
    private int[] hThumb() {
        if (!needsHScroll()) return null;
        int vx = viewportX();
        int trackY = listBottom - HSCROLL_H;
        int thumbW = Math.max(16, (int) ((double) viewportW / scrollTotalW * viewportW));
        double max = scrollTotalW - viewportW;
        int thumbX = vx + (int) ((viewportW - thumbW) * (max > 0 ? hScroll / max : 0));
        return new int[]{thumbX, trackY, thumbW, HSCROLL_H};
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private void scrollToThumbY(double thumbTop) {
        int trackH = listEnd() - listTop;
        int thumbH = Math.max(12, (int) ((double) visibleRows() / visible.size() * trackH));
        double range = trackH - thumbH;
        double frac = range > 0 ? (thumbTop - listTop) / range : 0;
        scroll = Mth.clamp(frac, 0, 1) * maxScroll();
    }

    private void scrollToThumbX(double thumbLeft) {
        int vx = viewportX();
        int thumbW = Math.max(16, (int) ((double) viewportW / scrollTotalW * viewportW));
        double range = viewportW - thumbW;
        double frac = range > 0 ? (thumbLeft - vx) / range : 0;
        hScroll = Mth.clamp(frac, 0, 1) * (scrollTotalW - viewportW);
    }

    // ------------------------------------------------------------------ rendering

    /** Background of the table, per style: glass, bevelled vanilla window, textured list, flat panel or parchment. */
    private void drawPanel(GuiGraphics context, int left, int top, int right, int bottom, int headerBottom) {
        switch (theme.style()) {
            case VANILLA -> {
                // Inventory-style window: dark outline, light grey body, bright top-left and dark bottom-right bevel.
                context.fill(left - 3, top - 3, right + 3, bottom + 3, 0xFF000000);
                context.fill(left - 2, top - 2, right + 2, bottom + 2, theme.panel());
                context.fill(left - 2, top - 2, right + 1, top - 1, 0xFFFFFFFF);      // top highlight
                context.fill(left - 2, top - 2, left - 1, bottom + 1, 0xFFFFFFFF);    // left highlight
                context.fill(left - 1, bottom + 1, right + 2, bottom + 2, 0xFF555555); // bottom shadow
                context.fill(right + 1, top - 1, right + 2, bottom + 2, 0xFF555555);   // right shadow
                // header strip sunk like a slot row
                context.fill(left, top, right, headerBottom, theme.headerBg());
                context.fill(left, top, right, top + 1, 0xFF373737);
                context.fill(left, headerBottom - 1, right, headerBottom, 0xFFFFFFFF);
            }
            case LIST -> {
                // Options-screen list: tiled texture with the vanilla header/footer separators.
                //#if MC >= 1.20.5
                context.enableScissor(left, top, right, bottom);
                for (int ty = top; ty < bottom; ty += 32) {
                    for (int tx = left; tx < right; tx += 32) {
                        Gfx.blit(context, LIST_BACKGROUND, tx, ty, 0f, 0f, 32, 32, 32, 32);
                    }
                }
                context.disableScissor();
                //#if MC >= 26.4
                //$$ // the in-world separators became private in 26.4: the same textures by name
                //$$ Gfx.blit(context, Ids.vanilla("textures/gui/inworld_header_separator.png"), left, top - 2, 0f, 0f, right - left, 2, 32, 2);
                //$$ Gfx.blit(context, Ids.vanilla("textures/gui/inworld_footer_separator.png"), left, bottom, 0f, 0f, right - left, 2, 32, 2);
                //#else
                Gfx.blit(context, Screen.INWORLD_HEADER_SEPARATOR, left, top - 2, 0f, 0f, right - left, 2, 32, 2);
                Gfx.blit(context, Screen.INWORLD_FOOTER_SEPARATOR, left, bottom, 0f, 0f, right - left, 2, 32, 2);
                //#endif
                //#else
                //$$ // Before 1.20.5 lists were drawn over the dirt texture with black edges; a dark fill keeps it readable.
                //$$ context.fill(left, top, right, bottom, 0xC0101010);
                //$$ context.fill(left, top - 1, right, top, 0xFF000000);
                //$$ context.fill(left, bottom, right, bottom + 1, 0xFF000000);
                //#endif
                context.fill(left, headerBottom, right, headerBottom + 1, theme.separator());
            }
            case COMPACT, BOOK -> {
                context.fill(left - 1, top - 1, right + 1, bottom + 1, theme.panelBorder());
                context.fill(left, top, right, bottom, theme.panel());
                context.fill(left, top, right, headerBottom, theme.headerBg());
                context.fill(left, headerBottom, right, headerBottom + 1, theme.panelBorder());
                if (theme.style() == Config.Style.BOOK) {
                    Gfx.outline(context, left + 2, top + 2, right - left - 4, bottom - top - 4, 0x60B89B6A);
                }
            }
            default -> {
                context.fill(left, top, right, bottom, theme.panel());
                context.fill(left, top, right, headerBottom, theme.headerBg());
            }
        }
    }

    /** Draws a string with or without shadow, as the style wants. */
    private void text(GuiGraphics context, String s, int x, int y, int color) {
        context.drawString(this.font, s, x, y, color, theme.shadow());
    }

    private void text(GuiGraphics context, Component t, int x, int y, int color) {
        context.drawString(this.font, t, x, y, color, theme.shadow());
    }

    /** Trims text to the width and marks the cut with an ellipsis. */
    private String clip(String s, int width) {
        if (width <= 0) return "";
        if (this.font.width(s) <= width) return s;
        int w = Math.max(0, width - this.font.width(ELLIPSIS));
        return this.font.plainSubstrByWidth(s, w) + ELLIPSIS;
    }

    @Override
    public void tick() {
        super.tick();
        if (version != ItemIndex.version()) refresh();
        if (com.bestinpack.client.Discovery.active() && discoveryVersion != com.bestinpack.client.Discovery.version()) {
            applyFilter();
        }
        // The game goes on behind this screen: what is picked up meanwhile counts for "Have" and the green names.
        if (++haveTicks % 10 == 0 && table != null) {
            Set<Item> items = haveItems;
            Set<Row> rows = haveRows;
            collectHave(Minecraft.getInstance());
            if (haveOnly && !(haveItems.equals(items) && haveRows.equals(rows))) applyFilter();
        }
    }

    @Override
    //#if MC >= 26.4
    //$$ public void render(GuiGraphics context) {
    //$$     // 26.4: the mouse and the partial tick travel with the graphics
    //$$     int mouseX = context.mouseX(), mouseY = context.mouseY();
    //$$     float delta = context.partialTicks();
    //#elif MC >= 1.20
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
    //#else
    //$$ public void render(com.mojang.blaze3d.vertex.PoseStack pose, int mouseX, int mouseY, float delta) {
    //$$     // Before 1.20 screens draw through a PoseStack; the mod's own GuiGraphics wraps it.
    //$$     renderScreen(new GuiGraphics(pose, this), mouseX, mouseY, delta);
    //#if MC < 1.19.3
    //$$     Tooltip.flush(pose, this, mouseX, mouseY); // button tooltips go on top of the table
    //#endif
    //$$ }
    //$$
    //$$ private void renderScreen(GuiGraphics context, int mouseX, int mouseY, float delta) {
    //#endif
        //#if MC < 1.20.2
        //$$ this.renderBackground(context); // Screen.render only draws the background itself since 1.20.2
        //#endif
        //#if MC >= 26.4
        //$$ super.render(context);
        //#else
        super.render(context, mouseX, mouseY, delta);
        //#endif

        context.drawCenteredString(this.font, this.title, this.width / 2, 8, 0xFFFFFFFF);

        if (table == null) {
            Component why = Minecraft.getInstance().level == null ? Component.translatable("bestinpack.status.noworld")
                    : !ItemIndex.ready() ? Component.translatable("bestinpack.status.ranking", Math.max(0, ItemIndex.progress()))
                    : Component.translatable("bestinpack.status.nofuel");
            context.drawCenteredString(this.font, why, this.width / 2, this.height / 2, 0xFFAAAAAA);
            return;
        }

        int panelLeft = panelLeft(), panelRight = panelRight();
        int listEnd = listEnd();
        int vx = viewportX();

        drawPanel(context, panelLeft, headerY - 2, panelRight, listBottom + 2, headerY + HEADER_H);

        List<FormattedCharSequence> pendingTooltip = null;
        ItemStack pendingItemTooltip = null;

        for (int i = 0; i < frozenCols.size(); i++) {
            drawHeader(context, frozenCols.get(i), frozenX[i], frozenW[i], mouseX, mouseY, panelLeft, panelRight);
        }
        context.enableScissor(vx, headerY - 2, vx + viewportW, headerY + HEADER_H);
        for (int i = 0; i < scrollCols.size(); i++) {
            int x = vx + scrollX[i] - (int) hScroll;
            if (x + scrollW[i] < vx || x > vx + viewportW) continue;
            drawHeader(context, scrollCols.get(i), x, scrollW[i], mouseX, mouseY, vx, vx + viewportW);
        }
        context.disableScissor();
        if (mouseY >= headerY - 2 && mouseY < headerY + HEADER_H) {
            Column hc = headerAt(mouseX);
            if (hc != null) {
                String tipKey = "bestinpack.col." + hc.key() + ".tooltip";
                if (net.minecraft.locale.Language.getInstance().has(tipKey)) {
                    pendingTooltip = wrap(Component.literal(I18n.get(tipKey)));
                }
            }
        }

        // Rows
        int first = (int) (scroll / rowH);
        int yOff = (int) (scroll % rowH);
        int rowsOnScreen = (listEnd - listTop) / rowH + 2;
        int rowCount = Math.max(0, Math.min(rowsOnScreen, visible.size() - first));
        Group hoveredGroup = null;
        boolean mouseInList = !draggingV && !draggingH
                && mouseX >= panelLeft && mouseX < panelRight && mouseY >= listTop && mouseY < listEnd;

        Set<Group> last = iconsBefore;
        iconsBefore = iconsNow;
        iconsNow = last;
        iconsNow.clear();
        newIconTime = 0;
        iconsWaiting = 0;

        context.enableScissor(panelLeft, listTop, panelRight, listEnd);
        for (int n = 0; n < rowCount; n++) {
            int idx = first + n;
            Group g = visible.get(idx);
            int y = listTop + n * rowH - yOff;
            if (theme.zebra() && idx % 2 == 1) context.fill(panelLeft, y, panelRight, y + rowH, theme.rowAlt());
            if (theme.gridLines()) context.fill(panelLeft + 2, y + rowH - 1, panelRight - 2, y + rowH, theme.gridLine());
            if (mouseInList && mouseY >= y && mouseY < y + rowH) {
                if (theme.hoverOutline()) Gfx.outline(context, panelLeft + 1, y, panelRight - panelLeft - 2, rowH, theme.hover());
                else context.fill(panelLeft, y, panelRight, y + rowH, theme.hover());
                hoveredGroup = g;
            }
            if (highlightItem != null && System.currentTimeMillis() < highlightUntil && holds(g, highlightItem, highlightRow)) {
                context.fill(panelLeft, y, panelRight, y + rowH, (theme.sorted() & 0x00FFFFFF) | 0x30000000);
                Gfx.outline(context, panelLeft, y, panelRight - panelLeft, rowH, theme.sorted());
            }
        }
        for (int n = 0; n < rowCount; n++) renderIcons(context, visible.get(first + n), listTop + n * rowH - yOff);
        Gfx.batched(context, () -> {
            for (int n = 0; n < rowCount; n++) renderFrozenTexts(context, visible.get(first + n), first + n + 1, listTop + n * rowH - yOff);
        });
        context.disableScissor();

        context.enableScissor(vx, listTop, vx + viewportW, listEnd);
        Gfx.batched(context, () -> {
            for (int n = 0; n < rowCount; n++) renderScrollTexts(context, visible.get(first + n), first + n + 1, listTop + n * rowH - yOff);
        });
        context.disableScissor();
        if (iconsWaiting == 0 && newIconTime == 0) prepareIcons(first, rowCount);

        if (visible.isEmpty()) {
            Component empty = Component.translatable("bestinpack.status.empty");
            text(context, empty, (panelLeft + panelRight) / 2 - this.font.width(empty) / 2, (listTop + listEnd) / 2 - 4, theme.muted());
        }

        if (needsHScroll()) {
            context.fill(vx - 1, headerY - 2, vx, listEnd, theme.separator());
        }

        // Scrollbars (draggable)
        int[] vt = vThumb();
        if (vt != null) {
            context.fill(vt[0], listTop, vt[0] + SCROLLBAR_W, listEnd, theme.track());
            boolean hot = draggingV || inside(mouseX, mouseY, vt[0], vt[1], vt[2], vt[3]);
            context.fill(vt[0] + 1, vt[1], vt[0] + SCROLLBAR_W - 1, vt[1] + vt[3], hot ? theme.thumbActive() : theme.thumb());
        }
        int[] ht = hThumb();
        if (ht != null) {
            context.fill(vx, ht[1], vx + viewportW, ht[1] + HSCROLL_H, theme.track());
            boolean hot = draggingH || inside(mouseX, mouseY, ht[0], ht[1], ht[2], ht[3]);
            context.fill(ht[0], ht[1] + 1, ht[0] + ht[2], ht[1] + HSCROLL_H - 1, hot ? theme.thumbActive() : theme.thumb());
        }

        // Status line: just the number of items that match (grouped rows still count every item)
        int totalItems = listedItems;
        Component status;
        if (statusOverride != null && System.currentTimeMillis() < statusOverrideUntil) {
            status = statusOverride;
        } else if (ItemIndex.progress() >= 0) {
            status = Component.translatable("bestinpack.status.updating", ItemIndex.progress());
        } else if (config.onlyDiscovered && !com.bestinpack.client.Discovery.active()) {
            status = Component.translatable("bestinpack.status.creative", totalItems);
        } else if (com.bestinpack.client.Discovery.active()) {
            status = Component.translatable("bestinpack.status.count.discovered", totalItems, knownCount);
        } else if (totalItems == 1) {
            status = Component.translatable("bestinpack.status.count.one");
        } else {
            status = Component.translatable("bestinpack.status.count", totalItems);
        }
        context.drawString(this.font, status, panelLeft, listBottom + 5, 0xFFAAAAAA, true);

        // Row tooltips: item tooltip over the name, member list over a "+N", full text over a clipped cell.
        if (hoveredGroup != null && pendingTooltip == null) {
            Column cell = cellAt(mouseX);
            if (!isKnown(hoveredGroup)) {
                if (cell == null || cell.kind() != Column.Kind.NUMBER) {
                    pendingTooltip = ordered(List.of(Component.translatable(hoveredGroup.others.isEmpty()
                            ? "bestinpack.tooltip.undiscovered" : "bestinpack.tooltip.undiscovered.many", hoveredGroup.size())));
                }
            } else if (cell != null && cell.kind() == Column.Kind.RANK && placedByPack(hoveredGroup.head)) {
                pendingTooltip = ordered(List.of(Component.translatable("bestinpack.tooltip.placed").withStyle(ChatFormatting.LIGHT_PURPLE)));
            } else if (cell == null || cell.kind() == Column.Kind.ITEM || cell.kind() == Column.Kind.RANK) {
                if (hoveredGroup.others.isEmpty()) {
                    pendingItemTooltip = hoveredGroup.head.stack;
                } else {
                    pendingTooltip = ordered(groupTooltip(hoveredGroup));
                }
            } else if (cell.kind() == Column.Kind.NUMBER) {
                int tableCol = table.columns.indexOf(cell);
                Row head = hoveredGroup.head;
                boolean set = marks && head.changed(tableCol), withEnchantments = head.enchantedNumber(tableCol);
                if (head.hasValue(tableCol) || set) {
                    double v = head.value(tableCol);
                    boolean shortened = head.hasValue(tableCol) && !ItemIndex.fmtCompact(v, cell.decimals()).equals(ItemIndex.fmt(v, cell.decimals()));
                    if (shortened || set || withEnchantments) {
                        List<Component> lines = new ArrayList<>();
                        lines.add(cell.label().copy().withStyle(ChatFormatting.GRAY));
                        if (shortened) lines.add(Component.literal(ItemIndex.fmtGrouped(v, cell.decimals())));
                        if (withEnchantments) {
                            lines.add(Component.translatable("bestinpack.tooltip.with", head.with).withStyle(ChatFormatting.AQUA));
                            lines.add(Component.translatable("bestinpack.tooltip.without",
                                    Double.isNaN(head.before[tableCol]) ? "–" : ItemIndex.fmt(head.before[tableCol], cell.decimals())).withStyle(ChatFormatting.GRAY));
                        }
                        if (set) {
                            double game = head.game[tableCol];
                            lines.add(Component.translatable("bestinpack.tooltip.set").withStyle(ChatFormatting.LIGHT_PURPLE));
                            lines.add(Component.translatable("bestinpack.tooltip.game_value",
                                    Double.isNaN(game) ? "–" : ItemIndex.fmt(game, cell.decimals())).withStyle(ChatFormatting.GRAY));
                        }
                        pendingTooltip = ordered(lines);
                    }
                }
            } else if (cell.kind() == Column.Kind.TEXT || cell.kind() == Column.Kind.MOD) {
                int tableCol = table.columns.indexOf(cell);
                String full = cell.kind() == Column.Kind.MOD ? hoveredGroup.head.modName : hoveredGroup.head.text(tableCol);
                boolean truncated = this.font.width(full) > cellWidth(cell) - 4;
                if (full.contains("⚡")) {
                    List<Component> lines = new ArrayList<>();
                    lines.add(Component.translatable("bestinpack.tooltip.custom"));
                    if (truncated) for (String part : full.split(" · ")) if (!part.equals("⚡")) lines.add(Component.literal(part));
                    pendingTooltip = ordered(lines);
                } else if (!full.isEmpty() && truncated) {
                    List<Component> lines = new ArrayList<>();
                    lines.add(cell.label().copy().withStyle(ChatFormatting.GRAY));
                    for (String part : full.split(" · ")) lines.add(Component.literal(part));
                    pendingTooltip = ordered(lines);
                }
            }
        }
        if (pendingItemTooltip != null) {
            //#if MC >= 1.20
            Gfx.itemTooltip(context, this.font, pendingItemTooltip, mouseX, mouseY);
            //#else
            //$$ this.renderTooltip(context.pose(), pendingItemTooltip, mouseX, mouseY); // the screen's own: loaders hook it
            //#endif
        } else if (pendingTooltip != null) {
            Gfx.textTooltip(context, this.font, pendingTooltip, mouseX, mouseY);
        }
    }

    /** Wraps a (possibly multi-line) text to a width that fits the window. */
    private List<FormattedCharSequence> wrap(Component text) {
        int width = Mth.clamp(this.width * 2 / 3, 150, 320);
        return this.font.split(text, width);
    }

    private List<FormattedCharSequence> ordered(List<Component> lines) {
        List<FormattedCharSequence> out = new ArrayList<>(lines.size());
        for (Component t : lines) out.addAll(wrap(t));
        return out;
    }

    /** True when the group holds the row – or, with no row given, any row of the item. */
    private static boolean holds(Group g, Item item, Row row) {
        if (row != null) {
            if (g.head == row) return true;
            for (Row o : g.others) if (o == row) return true;
            return false;
        }
        if (g.head.item == item) return true;
        for (Row o : g.others) if (o.item == item) return true;
        return false;
    }

    private List<Component> groupTooltip(Group g) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("bestinpack.group.tooltip.title", g.size()).withStyle(ChatFormatting.GRAY));
        lines.add(g.head.stack.getHoverName());
        int shown = 0;
        for (Row r : g.others) {
            if (shown++ >= 14) {
                lines.add(Component.translatable("bestinpack.group.tooltip.more", g.others.size() - 14).withStyle(ChatFormatting.DARK_GRAY));
                break;
            }
            lines.add(r.stack.getHoverName());
        }
        return lines;
    }

    private Column headerAt(double mx) {
        for (int i = 0; i < frozenCols.size(); i++) {
            if (mx >= frozenX[i] && mx < frozenX[i] + frozenW[i]) return frozenCols.get(i);
        }
        int vx = viewportX();
        if (mx >= vx && mx < vx + viewportW) {
            double rel = mx - vx + hScroll;
            for (int i = 0; i < scrollCols.size(); i++) {
                if (rel >= scrollX[i] && rel < scrollX[i] + scrollW[i]) return scrollCols.get(i);
            }
        }
        return null;
    }

    private Column cellAt(double mx) {
        return headerAt(mx);
    }

    private int cellWidth(Column c) {
        for (int i = 0; i < frozenCols.size(); i++) if (frozenCols.get(i) == c) return frozenW[i];
        for (int i = 0; i < scrollCols.size(); i++) if (scrollCols.get(i) == c) return scrollW[i];
        return c.width();
    }

    private void drawHeader(GuiGraphics context, Column c, int x, int w, int mouseX, int mouseY, int clipLeft, int clipRight) {
        int tableCol = table.columns.indexOf(c);
        boolean sorted = tableCol == sortCol;
        int color = sorted ? theme.sorted() : theme.header();
        int bandTop = headerY - 2, bandBottom = headerY + HEADER_H;
        boolean hover = mouseX >= Math.max(x, clipLeft) && mouseX < Math.min(x + w, clipRight)
                && mouseY >= bandTop && mouseY < bandBottom;
        if (hover && c.sortable()) {
            // one pixel inside the column on each side, so neighbouring highlights never touch
            if (theme.hoverOutline()) Gfx.outline(context, x + 1, bandTop + 1, w - 2, bandBottom - bandTop - 2, theme.hover());
            else context.fill(x + 1, bandTop + 1, x + w - 1, bandBottom - 1, theme.hover());
        }

        // Number columns get a centred label (the arrow is part of it), text columns a label that starts where
        // their text starts – so headers line up with what is under them and the hover box frames the label.
        String arrow = sorted ? (sortDesc ? ARROW_DOWN : ARROW_UP) : "";
        int arrowW = sorted ? this.font.width(arrow) + 1 : 0;
        String label = clip(labels.getOrDefault(c.key(), ""), w - HEADER_PAD - arrowW);
        int labelW = this.font.width(label);
        boolean center = c.kind() == Column.Kind.NUMBER || c.kind() == Column.Kind.RANK;
        int tx = center ? x + (w - labelW - arrowW) / 2 : x + HEADER_PAD / 2 - 1;
        int ty = bandTop + (bandBottom - bandTop - this.font.lineHeight) / 2 + 1;
        text(context, label, tx, ty, color);
        if (sorted) text(context, arrow, tx + labelW + 1, ty, color);
    }

    /** Medals only make sense when the list is "best first": a stat column, descending. */
    private boolean medalsShown() {
        if (table == null || sortCol < 0 || !sortDesc) return false;
        Column.Kind k = table.columns.get(sortCol).kind();
        return k == Column.Kind.NUMBER || k == Column.Kind.TEXT;
    }

    /** The texts of a line, worked out once. {@code position} is its place in the list as it is shown now (1 = top row). */
    private Line line(Group g, int position) {
        boolean known = isKnown(g);
        if (g.line != null && g.line.known == known) return g.line;
        Row r = g.head;
        Line l = new Line(known, scrollCols.size());
        l.place = "#" + position;
        l.placeW = this.font.width(l.place);
        int nameW = 0;
        for (int i = 0; i < frozenCols.size(); i++) if (frozenCols.get(i).kind() == Column.Kind.ITEM) nameW = frozenW[i] - 24;
        if (!g.others.isEmpty()) {
            l.count = "+" + g.others.size();
            l.countW = this.font.width(l.count);
            nameW -= l.countW + 4;
        }
        l.name = known ? clip(r.name, nameW) : "???";
        for (int i = 0; i < scrollCols.size(); i++) {
            Column c = scrollCols.get(i);
            int col = scrollCol[i], w = scrollW[i];
            String text = "–";
            int color = theme.dim(), offset = 2;
            switch (c.kind()) {
                case MOD -> {
                    String mod = r.modName;
                    for (Row o : g.others) if (!o.modId.equals(r.modId)) { mod = I18n.get("bestinpack.group.various"); break; }
                    text = known ? clip(mod, w - 4) : "???";
                }
                case NUMBER -> {
                    text = r.cell(col, c.decimals());
                    if (r.hasValue(col)) color = marks && r.changed(col) ? theme.mark() : r.enchantedNumber(col) ? theme.enchanted() : theme.text();
                    offset = w - 3 - this.font.width(text);
                }
                case TEXT -> {
                    String full = r.text(col);
                    if (!known && c.key().equals("notes") && !full.isEmpty()) full = "???"; // mod text names the item
                    if (!full.isEmpty()) {
                        text = clip(full, w - 4);
                        color = theme.muted();
                    }
                }
                default -> text = "";
            }
            l.cells[i] = text;
            l.offsets[i] = offset;
            l.colors[i] = color;
        }
        g.line = l;
        return l;
    }

    /** The icon of a line and what else is no text: the box of an item not discovered yet, the mark of a placed one. */
    private void renderIcons(GuiGraphics context, Group g, int y) {
        for (int i = 0; i < frozenCols.size(); i++) {
            int x = frozenX[i];
            if (frozenCols.get(i).kind() == Column.Kind.RANK) {
                if (placedByPack(g.head)) context.fill(x, y + 2, x + 2, y + rowH - 2, theme.mark());
            } else if (isKnown(g)) {
                renderIcon(context, g, x + 2, y + 1);
            } else {
                context.fill(x + 3, y + 2, x + 17, y + 16, 0x60000000);
                Gfx.outline(context, x + 3, y + 2, 14, 14, theme.dim());
            }
        }
    }

    /** The icon of a line – or nothing yet, when enough new icons were drawn in this frame. */
    private void renderIcon(GuiGraphics context, Group g, int x, int y) {
        if (iconsBefore.contains(g)) {
            context.renderItem(g.head.stack, x, y);
        } else if (newIconTime < NEW_ICONS_PER_FRAME) {
            long start = System.nanoTime();
            context.renderItem(g.head.stack, x, y);
            newIconTime += System.nanoTime() - start;
        } else {
            iconsWaiting++;
            return;
        }
        iconsNow.add(g);
    }

    /**
     * While the list rests, the models of the icons that come next are loaded, a few in each frame: the rows below and
     * above, then the tops of the other tabs and of the chips. When the player goes there, the icons are ready.
     */
    private void prepareIcons(int first, int rows) {
        if (!Gfx.CAN_LOAD_ICONS) return;
        if (first != restingAt) {
            restingAt = first;
            restingFrames = 0;
            nextIcons = null;
            return;
        }
        if (++restingFrames < 5) return;
        if (nextIconsOwed > 0) {
            nextIconsOwed -= NEXT_ICONS_PER_FRAME;
            return;
        }
        if (nextIcons == null) nextIcons = likelyNext(first, Math.max(1, rows)).iterator();
        if (!nextIcons.hasNext()) return;
        long start = System.nanoTime(), took = 0;
        while (nextIcons.hasNext() && took < NEXT_ICONS_PER_FRAME) {
            Row r = nextIcons.next();
            // pieces of one item can look different, everything else has one icon per item
            if (prepared.add(r.variant ? r : r.item)) Gfx.loadIcon(r.stack);
            took = System.nanoTime() - start;
        }
        nextIconsOwed = took - NEXT_ICONS_PER_FRAME;
    }

    private List<Row> likelyNext(int first, int rows) {
        List<Row> out = new ArrayList<>();
        for (int i = first + rows; i < Math.min(visible.size(), first + 5 * rows); i++) if (isKnown(visible.get(i))) out.add(visible.get(i).head);
        for (int i = first - 1; i >= Math.max(0, first - 2 * rows); i--) if (isKnown(visible.get(i))) out.add(visible.get(i).head);
        for (Category c : Category.values()) {
            if (c == category) continue;
            Table t = enchanted && ItemIndex.enchantedTable(c) != null ? ItemIndex.enchantedTable(c) : ItemIndex.table(c);
            if (t != null) top(t, lastFacet.get(c), rows, out);
        }
        for (String f : table.facets()) if (!f.equals(facet)) top(table, f, rows, out);
        return out;
    }

    /** The first lines of a view: rows with the same stats are one line. */
    private static void top(Table t, String view, int lines, List<Row> out) {
        List<Row> order = t.order(view == null ? "" : view);
        if (order == null) return;
        Row last = null;
        for (Row r : order) {
            if (last != null && last.sameStats(r)) continue;
            if (lines-- == 0) return;
            last = r;
            if (com.bestinpack.client.Discovery.isKnown(r.item)) out.add(r);
        }
    }

    private void renderFrozenTexts(GuiGraphics context, Group g, int position, int y) {
        Row r = g.head;
        Line line = line(g, position);
        int textY = y + (rowH - this.font.lineHeight) / 2 + 1;
        boolean have = have(r);
        if (!have) for (Row o : g.others) if (have(o)) { have = true; break; }
        boolean medals = medalsShown();
        for (int i = 0; i < frozenCols.size(); i++) {
            int x = frozenX[i], w = frozenW[i];
            if (frozenCols.get(i).kind() == Column.Kind.RANK) {
                int color = !medals ? theme.muted()
                        : position == 1 ? theme.gold() : position == 2 ? theme.silver() : position == 3 ? theme.bronze() : theme.muted();
                text(context, line.place, x + w - 3 - line.placeW, textY, color);
                continue;
            }
            if (line.count != null) text(context, line.count, x + w - 2 - line.countW, textY, line.known ? theme.count() : theme.dim());
            if (!line.known) text(context, "?", x + 10 - this.font.width("?") / 2, textY, theme.dim()); // no icon, no name
            text(context, line.name, x + 22, textY, !line.known ? theme.dim() : have ? theme.have() : theme.text());
        }
    }

    private void renderScrollTexts(GuiGraphics context, Group g, int position, int y) {
        Line line = line(g, position);
        int textY = y + (rowH - this.font.lineHeight) / 2 + 1;
        int vx = viewportX();
        for (int i = 0; i < scrollCols.size(); i++) {
            int x = vx + scrollX[i] - (int) hScroll;
            if (x + scrollW[i] < vx || x > vx + viewportW) continue;
            text(context, line.cells[i], x + line.offsets[i], textY, line.colors[i]);
        }
    }

    // ------------------------------------------------------------------ input

    //#if MC >= 1.21.9
    //$$ @Override
    //$$ public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
    //$$     if (super.mouseClicked(event, doubleClick)) {
    //$$         if (!(getFocused() instanceof EditBox)) setFocused(null);
    //$$         return true;
    //$$     }
    //$$     return handleClick(event.x(), event.y(), event.button());
    //$$ }
    //$$
    //$$ @Override
    //$$ public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double deltaX, double deltaY) {
    //$$     return handleDrag(event.x(), event.y()) || super.mouseDragged(event, deltaX, deltaY);
    //$$ }
    //$$
    //$$ @Override
    //$$ public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
    //$$     return handleRelease() || super.mouseReleased(event);
    //$$ }
    //$$
    //$$ @Override
    //$$ public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
    //#if MC >= 26.3
    //$$     return handleKey(event.key(), event.keycode()) || super.keyPressed(event);
    //#else
    //$$     return handleKey(event.key(), event.scancode()) || super.keyPressed(event);
    //#endif
    //$$ }
    //$$
    //$$ /** Self-test: a click like the mouse would do it. */
    //$$ public boolean clickForTest(double x, double y, int button) {
    //$$     // a real click makes the mouse the last input; widgets ignore the mouse after keyboard input
    //$$     if (this.minecraft != null) this.minecraft.setLastInputType(net.minecraft.client.InputType.MOUSE);
    //$$     net.minecraft.client.input.MouseButtonEvent e = new net.minecraft.client.input.MouseButtonEvent(x, y, new net.minecraft.client.input.MouseButtonInfo(button, 0));
    //$$     boolean r = mouseClicked(e, false);
    //$$     mouseReleased(e);
    //$$     return r;
    //$$ }
    //$$
    //$$ public boolean keyForTest(int keyCode) {
    //#if MC >= 26.4
    //$$     return keyPressed(new net.minecraft.client.input.KeyEvent(keyCode, 0, 0, false));
    //#else
    //$$     return keyPressed(new net.minecraft.client.input.KeyEvent(keyCode, 0, 0));
    //#endif
    //$$ }
    //#else
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            // A clicked button keeps keyboard focus and stays drawn highlighted ("Details" looked switched on).
            // Only the search box should keep focus after a mouse click.
            if (!(getFocused() instanceof EditBox)) setFocused(null);
            //#if MC < 1.19.4
            //$$ // Before 1.19.4 the box keeps a focus flag of its own, and only hears about clicks that reach it.
            //$$ if (getFocused() == null) searchField.setFocus(false);
            //#endif
            return true;
        }
        return handleClick(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        return handleDrag(mouseX, mouseY) || super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return handleRelease() || super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return handleKey(keyCode, scanCode) || super.keyPressed(keyCode, scanCode, modifiers);
    }

    /** Self-test: a click like the mouse would do it. */
    public boolean clickForTest(double x, double y, int button) {
        boolean r = mouseClicked(x, y, button);
        mouseReleased(x, y, button);
        return r;
    }

    public boolean keyForTest(int keyCode) {
        return keyPressed(keyCode, 0, 0);
    }
    //#endif

    private boolean handleClick(double mouseX, double mouseY, int button) {
        if (table == null) return false;
        double mx = mouseX, my = mouseY;
        int panelLeft = panelLeft(), panelRight = panelRight();
        boolean left = button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
        boolean rightBtn = button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT;

        if (left) {
            // Vertical scrollbar: grab the thumb, or jump when clicking the track.
            int[] vt = vThumb();
            if (vt != null && inside(mx, my, vt[0], listTop, SCROLLBAR_W, listEnd() - listTop)) {
                searchField.setFocused(false);
                if (my >= vt[1] && my < vt[1] + vt[3]) {
                    dragGrab = my - vt[1];
                } else {
                    dragGrab = vt[3] / 2.0;
                    scrollToThumbY(my - dragGrab);
                }
                draggingV = true;
                return true;
            }
            int[] ht = hThumb();
            if (ht != null && inside(mx, my, viewportX(), ht[1], viewportW, HSCROLL_H)) {
                searchField.setFocused(false);
                if (mx >= ht[0] && mx < ht[0] + ht[2]) {
                    dragGrab = mx - ht[0];
                } else {
                    dragGrab = ht[2] / 2.0;
                    scrollToThumbX(mx - dragGrab);
                }
                draggingH = true;
                return true;
            }
            if (my >= headerY - 2 && my < headerY + HEADER_H) {
                Column c = headerAt(mx);
                if (c != null) toggleSort(table.columns.indexOf(c));
                return true;
            }
        }

        if ((left || rightBtn) && mx >= panelLeft && mx < panelRight && my >= listTop && my < listEnd()) {
            searchField.setFocused(false);
            highlightItem = null;
            highlightRow = null;
            int idx = (int) ((my - listTop + scroll) / rowH);
            if (idx >= 0 && idx < visible.size()) {
                if (isKnown(visible.get(idx))) onRowClicked(visible.get(idx).head, rightBtn);
                else setStatus(Component.translatable("bestinpack.tooltip.undiscovered"));
            }
            return true;
        }
        return false;
    }

    private boolean handleDrag(double mouseX, double mouseY) {
        if (draggingV) {
            scrollToThumbY(mouseY - dragGrab);
            return true;
        }
        if (draggingH) {
            scrollToThumbX(mouseX - dragGrab);
            return true;
        }
        return false;
    }

    private boolean handleRelease() {
        if (draggingV || draggingH) {
            draggingV = false;
            draggingH = false;
            return true;
        }
        return false;
    }

    private void onRowClicked(Row row, boolean usages) {
        // The recipe of the item as it is made: an enchanted piece has none.
        if (!RecipeViewers.show(row.plain != null ? row.plain.stack : row.stack, usages)) {
            setStatus(Component.translatable(RecipeViewers.available() != null ? "bestinpack.status.viewerbusy" : "bestinpack.status.noviewer"));
        }
    }

    //#if MC >= 1.20.2
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        return scrollBy(mouseX, mouseY, horizontalAmount, verticalAmount)
                || super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }
    //#else
    //$$ @Override
    //$$ public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
    //$$     return scrollBy(mouseX, mouseY, 0, amount) || super.mouseScrolled(mouseX, mouseY, amount);
    //$$ }
    //#endif

    private boolean scrollBy(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (table != null && mouseX >= tableX - 8 && mouseX < tableX + tableW + 8 + SCROLLBAR_W && mouseY >= headerY && mouseY < listBottom) {
            Minecraft client = Minecraft.getInstance();
            boolean shift = com.bestinpack.client.Keys.shiftDown();
            if (horizontalAmount != 0) {
                hScroll += horizontalAmount * 30;
            } else if (shift && needsHScroll()) {
                hScroll -= verticalAmount * 30;
            } else {
                scroll -= verticalAmount * rowH * 3;
            }
            clampScroll();
            return true;
        }
        return false;
    }

    private boolean handleKey(int keyCode, int scanCode) {
        // Scrolling keys first – otherwise Screen turns the arrows into focus changes on the buttons.
        if (!searchField.isFocused() && table != null && handleScrollKey(keyCode)) return true;
        // JEI/REI habit: R over a row shows its recipe, U its uses (the viewer's own keys, R/U without one).
        if (!searchField.isFocused() && table != null) {
            boolean recipe = RecipeViewers.isRecipeKey(keyCode, scanCode), uses = !recipe && RecipeViewers.isUsesKey(keyCode, scanCode);
            if (recipe || uses) {
                Group g = groupUnderMouse();
                if (g != null) {
                    if (isKnown(g)) onRowClicked(g.head, uses);
                    else setStatus(Component.translatable("bestinpack.tooltip.undiscovered"));
                    return true;
                }
            }
        }
        // The open key toggles: pressing it again (outside the search box) closes the screen.
        if (!searchField.isFocused() && com.bestinpack.client.BestInPackClient.openKey != null
                && com.bestinpack.client.Keys.matches(com.bestinpack.client.BestInPackClient.openKey, keyCode, scanCode)) {
            this.onClose();
            return true;
        }
        return false;
    }

    /** The row under the mouse right now, or null. */
    private Group groupUnderMouse() {
        if (this.minecraft == null) return null;
        //#if MC >= 26.4
        //$$ double mx = this.minecraft.mouseHandler.getScaledXPos(this.minecraft.getWindow()), my = this.minecraft.mouseHandler.getScaledYPos(this.minecraft.getWindow());
        //#else
        double scale = this.minecraft.getWindow().getGuiScale();
        double mx = this.minecraft.mouseHandler.xpos() / scale, my = this.minecraft.mouseHandler.ypos() / scale;
        //#endif
        if (mx < panelLeft() || mx >= panelRight() || my < listTop || my >= listEnd()) return null;
        int idx = (int) ((my - listTop + scroll) / rowH);
        return idx >= 0 && idx < visible.size() ? visible.get(idx) : null;
    }

    private boolean handleScrollKey(int key) {
        switch (key) {
            case com.mojang.blaze3d.platform.InputConstants.KEY_PAGEDOWN -> scroll += visibleRows() * rowH;
            case com.mojang.blaze3d.platform.InputConstants.KEY_PAGEUP -> scroll -= visibleRows() * rowH;
            case com.mojang.blaze3d.platform.InputConstants.KEY_HOME -> scroll = 0;
            case com.mojang.blaze3d.platform.InputConstants.KEY_END -> scroll = Double.MAX_VALUE;
            case com.mojang.blaze3d.platform.InputConstants.KEY_DOWN -> scroll += rowH;
            case com.mojang.blaze3d.platform.InputConstants.KEY_UP -> scroll -= rowH;
            case com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT -> hScroll += 40;
            case com.mojang.blaze3d.platform.InputConstants.KEY_LEFT -> hScroll -= 40;
            default -> { return false; }
        }
        clampScroll();
        return true;
    }

    // ------------------------------------------------------------------ hooks for the headless self-test

    public void selectCategoryForTest(Category cat) {
        switchCategory(cat);
    }

    public void selectFacetForTest(String f) {
        selectFacet(f);
    }

    public void setDetailsForTest(boolean on) {
        details = on;
        detailsButton.setMessage(detailsLabel());
        layoutColumns();
        applyFilter();
    }

    public void setSearchForTest(String text) {
        searchField.setValue(text);
        search = text;
        applyFilter();
    }

    /** Back to the natural ordering of the current tab/chip. */
    public void resetSortForTest() {
        if (table == null) return;
        sortCol = table.sortFor(facet);
        sortDesc = table.columns.get(sortCol).descDefault();
        applyFilter();
    }

    public void toggleSortForTest(String columnKey) {
        if (table == null) return;
        int idx = table.indexOf(columnKey);
        if (idx >= 0) toggleSort(idx);
    }

    public void scrollSidewaysForTest(double amount) {
        hScroll += amount;
        clampScroll();
    }

    /** Simulates grabbing the vertical thumb and dragging it to the given fraction of the track. */
    public void dragScrollbarForTest(double fraction) {
        int[] vt = vThumb();
        if (vt == null) return;
        int trackH = listEnd() - listTop;
        draggingV = true;
        dragGrab = 0;
        scrollToThumbY(listTop + fraction * (trackH - vt[3]));
        draggingV = false;
    }

    public double scrollForTest() {
        return scroll;
    }

    public boolean openRecipesForTest() {
        if (visible.isEmpty()) return false;
        Row r = visible.get(0).head;
        return RecipeViewers.show(r.plain != null ? r.plain.stack : r.stack, false);
    }

    public int visibleRowCountForTest() {
        return visible.size();
    }

    /** "name+others #rank [effects]" for the first rows – used by the self-test log. */
    public List<String> firstNamesForTest(int n) {
        List<String> out = new ArrayList<>();
        int effects = table.indexOf("effects");
        for (int i = 0; i < Math.min(n, visible.size()); i++) {
            Group g = visible.get(i);
            out.add(g.head.name + (g.others.isEmpty() ? "" : "+" + g.others.size()) + " #" + (i + 1) + "/r" + g.head.rank(rankView())
                    + (effects >= 0 ? " [" + g.head.text(effects) + "]" : ""));
        }
        return out;
    }

    /** Self-test: where in the visible list the row of this very piece is, or -1. */
    public int pieceRowForTest(ItemStack piece) {
        Row row = pieceRow(piece);
        if (row == null) return -1;
        for (int i = 0; i < visible.size(); i++) if (holds(visible.get(i), piece.getItem(), row)) return i;
        return -1;
    }

    /** Self-test: the "Have" filter, as its button sets it. */
    /** Self-test: true when the screen is about to jump to a row (it was opened over an item). */
    public boolean jumpsForTest() {
        return jumpItem != null;
    }

    public void setHaveForTest(boolean on) {
        haveOnly = on;
        haveButton.setMessage(haveLabel());
        applyFilter();
    }

    public int shownColumnCountForTest() {
        return frozenCols.size() + scrollCols.size();
    }

    /** GUI-space centre of a cell: row index in the visible list, column key ("name", "effects", …). */
    public double[] rowCenterForTest(int rowIdx, String columnKey) {
        if (table == null || rowIdx >= visible.size()) return null;
        double y = listTop + rowIdx * rowH - scroll + rowH / 2.0;
        for (int i = 0; i < frozenCols.size(); i++) {
            if (frozenCols.get(i).key().equals(columnKey)) return new double[]{frozenX[i] + 30, y};
        }
        for (int i = 0; i < scrollCols.size(); i++) {
            if (scrollCols.get(i).key().equals(columnKey)) return new double[]{viewportX() + scrollX[i] - hScroll + scrollW[i] / 2.0, y};
        }
        return null;
    }

    public double[] headerCenterForTest(String columnKey) {
        double[] p = rowCenterForTest(0, columnKey);
        return p == null ? null : new double[]{p[0], headerY + HEADER_H / 2.0};
    }

    /** Clicks the Details button like a mouse would; returns whether some widget still has focus afterwards. */
    public boolean clickDetailsForTest() {
        double[] c = widgetCenterForTest("details");
        clickForTest(c[0], c[1], com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
        return getFocused() != null;
    }

    /** Presses a key with the mouse over the given visible row. */
    public boolean pressKeyOverRowForTest(int rowIdx, int keyCode) {
        double[] c = rowCenterForTest(rowIdx, "name");
        if (c == null || this.minecraft == null) return false;
        double scale = this.minecraft.getWindow().getGuiScale();
        com.bestinpack.client.Keys.setCursor(c[0] * scale, c[1] * scale);
        try {
            java.lang.reflect.Field fx = net.minecraft.client.MouseHandler.class.getDeclaredField("xpos");
            java.lang.reflect.Field fy = net.minecraft.client.MouseHandler.class.getDeclaredField("ypos");
            fx.setAccessible(true); fy.setAccessible(true);
            fx.setDouble(this.minecraft.mouseHandler, c[0] * scale); fy.setDouble(this.minecraft.mouseHandler, c[1] * scale);
        } catch (ReflectiveOperationException ignored) {}
        return keyForTest(keyCode);
    }

    public boolean detailsForTest() {
        return details;
    }

    /** Self-test: the switch for enchantments, clicked like the mouse would do it; false when the tab has none. */
    public boolean clickEnchantedForTest() {
        if (enchantButton == null) return false;
        double[] c = widgetCenterForTest("enchanted");
        clickForTest(c[0], c[1], com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
        return true;
    }

    public boolean enchantedForTest() {
        return enchantedShown();
    }

    /** Self-test: the icons of the lines on screen that were not drawn in the last frame. */
    public int iconsWaitingForTest() {
        return iconsWaiting;
    }

    /** Self-test: true once a list is shown (and not that the rankings are still being made). */
    public boolean listForTest() {
        return table != null;
    }

    public String sortedByForTest() {
        return table == null ? null : table.columns.get(sortCol).key();
    }

    /** Self-test: a cell of a line as it is drawn. */
    public String cellForTest(int rowIdx, String columnKey) {
        if (table == null || rowIdx >= visible.size()) return null;
        Line l = line(visible.get(rowIdx), rowIdx + 1);
        for (int i = 0; i < scrollCols.size(); i++) if (scrollCols.get(i).key().equals(columnKey)) return l.cells[i];
        return null;
    }

    public double[] widgetCenterForTest(String which) {
        Button b = switch (which) {
            case "have" -> haveButton;
            case "details" -> detailsButton;
            case "enchanted" -> enchantButton;
            default -> helpButton;
        };
        return new double[]{b.getX() + b.getWidth() / 2.0, b.getY() + b.getHeight() / 2.0};
    }

    @Override
    public void onClose() {
        rememberSort();
        if (this.minecraft != null) com.bestinpack.client.Screens.set(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
