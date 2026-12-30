package com.bestinpack.index;

import com.bestinpack.BestInPack;
import net.minecraft.world.item.CreativeModeTab;
//#if MC >= 1.19.3
import net.minecraft.world.item.CreativeModeTabs;
//#endif
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The items a player can find in the creative inventory – the same list JEI starts from. Items outside it (debug and
 * technical items with no recipe, such as Iron's Spells' Gold Crown) cannot be obtained, so they are not ranked.
 */
public final class CreativeItems {
    private CreativeItems() {}

    /** Fewer items than this means the tabs did not build properly – then nothing is filtered. */
    private static final int MIN_PLAUSIBLE = 100;
    /** An item with more creative stacks than this is not gear (enchanted books, potions, filled tanks…). */
    private static final int MAX_VARIANTS = 64;
    /** Stacks looked at in one step. */
    private static final int STEP = 100;
    /** What the last reading of the tabs found, for the log and the self-test. */
    public static String summary = "";

    /**
     * What the creative inventory shows.
     *
     * @param items    every item in it
     * @param variants the stacks of an item that differ from the item's default stack – gear that only has stats once
     *                 it is built from parts (Silent Gear lists every tool in sixteen sample materials)
     * @param plain    the items whose default stack is (also) shown
     */
    public record Shown(Set<Item> items, Map<Item, List<ItemStack>> variants, Set<Item> plain) {}

    //#if MC < 1.19.3
    //$$ /** Up to 1.19.2 the tabs are the same in every world: read once. */
    //$$ private static Shown everywhere;
    //$$ private static Map<Enchantment, Integer> booksEverywhere;
    //#endif

    private static <T> Set<T> identitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    /**
     * Reads the creative tabs one by one, in small steps: a big pack has hundreds of them, and filling them all at once
     * makes the game stop for seconds. The tabs themselves are left as they were found. The game fills them when the
     * creative inventory opens (and its search with them), and it must not find ours in their place.
     */
    public static final class Reader {
        private final Level world;
        private final Set<Item> items = identitySet();
        private final Map<Item, List<ItemStack>> found = new IdentityHashMap<>();
        private final Map<Item, ItemStack> defaults = new IdentityHashMap<>();
        private final Set<Item> plain = identitySet(), tooMany = identitySet();
        /** The levels of every enchantment the game itself lists a book of. */
        private final Map<Enchantment, java.util.BitSet> books = new IdentityHashMap<>();
        /** The stacks that are looked at come from the tab where the game lists them. */
        private boolean inBookTab;
        private final List<CreativeModeTab> tabs = new ArrayList<>();
        /** The stacks of the last tab that was filled, still to be looked at. */
        private final List<ItemStack> stacks = new ArrayList<>();
        private int nextTab, nextStack;
        private boolean failed;

        /** Reads every tab – or, when only the enchanted books are wanted, the one the game puts them in. */
        public Reader(Level world, boolean everything) {
            this.world = world;
            //#if MC < 1.19.3
            //$$ if (everything ? everywhere != null : booksEverywhere != null) return;
            //#endif
            try {
                //#if MC >= 1.19.3
                if (!canRestore()) {
                    failed = true;
                    BestInPack.LOGGER.warn("The contents of the creative tabs cannot be put back – ranking every item instead");
                    return;
                }
                for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
                    if (tab.getType() == CreativeModeTab.Type.CATEGORY && (everything || isBookTab(tab))) tabs.add(tab);
                }
                //#else
                //$$ // The search tab lists what the items put into any tab; the other tabs add what mods place there themselves.
                //$$ for (CreativeModeTab tab : CreativeModeTab.TABS) {
                //$$     if (tab != null && tab != CreativeModeTab.TAB_HOTBAR && tab != CreativeModeTab.TAB_INVENTORY && (everything || isBookTab(tab))) tabs.add(tab);
                //$$ }
                //#endif
            } catch (Throwable t) {
                fail(t);
            }
        }

        /**
         * True for the tab where the game itself lists the enchanted books, every level of every enchantment. What mods
         * have in tabs of their own says nothing about the levels a player can reach (books of level 255 for operators).
         */
        private static boolean isBookTab(CreativeModeTab tab) {
            //#if MC >= 1.19.3
            return tab.getDisplayName().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents name
                    && name.getKey().equals("itemGroup.ingredients");
            //#else
            //$$ return tab == CreativeModeTab.TAB_SEARCH;
            //#endif
        }

        private void fail(Throwable t) {
            // A broken creative tab of some mod must not hide everything: rank all items as before.
            failed = true;
            BestInPack.LOGGER.warn("Could not read the creative tabs – ranking every item instead", t);
        }

        @Override
        public String toString() {
            //#if MC >= 1.19.3
            return "creative tab " + (nextTab == 0 ? "" : tabs.get(nextTab - 1).getDisplayName().getString()) + " (" + stacks.size() + " stacks)";
            //#else
            //$$ return "creative tab " + (nextTab == 0 ? "" : tabs.get(nextTab - 1).getRecipeFolderName()) + " (" + stacks.size() + " stacks)";
            //#endif
        }

        /** How far the reading is, 0 to 1. */
        public double progress() {
            return tabs.isEmpty() ? 1 : (double) nextTab / tabs.size();
        }

        /** One step: fills one tab, or looks at some of its stacks. False when nothing is left to do. */
        public boolean step() {
            if (failed) return false;
            if (nextStack < stacks.size()) {
                for (int end = Math.min(stacks.size(), nextStack + STEP); nextStack < end; nextStack++) note(stacks.get(nextStack));
                return true;
            }
            if (nextTab >= tabs.size()) return false;
            CreativeModeTab tab = tabs.get(nextTab++);
            inBookTab = isBookTab(tab);
            stacks.clear();
            nextStack = 0;
            try {
                fill(tab);
            } catch (Throwable t) {
                fail(t);
            }
            return !failed;
        }

        /** Puts what a tab shows (and what only the search finds of it) into {@link #stacks}. */
        private void fill(CreativeModeTab tab) throws ReflectiveOperationException {
            //#if MC >= 1.19.3
            Object shown = tabItems.get(tab), searched = tabSearchItems.get(tab);
            try {
                // Without operator items: the operator tab only holds command blocks and other technical blocks.
                //#if MC >= 1.19.4
                tab.buildContents(new CreativeModeTab.ItemDisplayParameters(world.enabledFeatures(), false, world.registryAccess()));
                //#else
                //$$ tab.buildContents(world.enabledFeatures(), false);
                //#endif
                Set<ItemStack> seen = identitySet();   // most stacks are the same object in both
                for (ItemStack s : tab.getDisplayItems()) if (seen.add(s)) stacks.add(s);
                for (ItemStack s : tab.getSearchTabDisplayItems()) if (seen.add(s)) stacks.add(s);
            } finally {
                tabItems.set(tab, shown);
                tabSearchItems.set(tab, searched);
            }
            //#else
            //$$ net.minecraft.core.NonNullList<ItemStack> list = net.minecraft.core.NonNullList.create();
            //$$ try {
            //$$     tab.fillItemList(list);
            //$$     stacks.addAll(list);
            //$$ } catch (Throwable t) {   // a tab that throws is skipped
            //$$     BestInPack.LOGGER.debug("Could not read the creative tab {}", tab.getRecipeFolderName(), t);
            //$$ }
            //#endif
        }

        /** Files a stack under "the default stack" or under "a variant" of its item. */
        private void note(ItemStack s) {
            if (s == null || s.isEmpty()) return;
            Item item = s.getItem();
            items.add(item);
            if (inBookTab && item == Items.ENCHANTED_BOOK) noteBook(s);
            if (tooMany.contains(item)) return;
            try {
                ItemStack def = defaults.get(item);
                if (def == null) {
                    def = item.getDefaultInstance();
                    defaults.put(item, def == null ? ItemStack.EMPTY : def);
                }
                if (def == null || def.isEmpty() || sameStack(s, def)) {
                    plain.add(item);
                    return;
                }
                List<ItemStack> list = found.computeIfAbsent(item, k -> new ArrayList<>(4));
                for (ItemStack o : list) if (sameStack(o, s)) return;
                if (list.size() >= MAX_VARIANTS) {
                    tooMany.add(item);
                    return;
                }
                ItemStack one = s.copy();
                one.setCount(1);
                list.add(one);
            } catch (Throwable t) {
                // An item that cannot be compared is simply ranked as before.
                tooMany.add(item);
            }
        }

        private void noteBook(ItemStack book) {
            try {
                //#if MC >= 1.20.5
                var on = book.get(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS);
                if (on != null) for (var e : on.entrySet()) books.computeIfAbsent(e.getKey().value(), k -> new java.util.BitSet()).set(e.getIntValue());
                //#else
                //$$ for (Map.Entry<Enchantment, Integer> e : net.minecraft.world.item.enchantment.EnchantmentHelper.getEnchantments(book).entrySet()) {
                //$$     books.computeIfAbsent(e.getKey(), k -> new java.util.BitSet()).set(e.getValue());
                //$$ }
                //#endif
            } catch (Throwable t) {
                BestInPack.LOGGER.debug("An enchanted book cannot be read", t);
            }
        }

        /**
         * The highest level of each enchantment, by the books the game lists: it goes from the lowest to the highest level
         * without a gap, so what stands apart (a mod's book of level 255 in the same tab) does not count.
         */
        public Map<Enchantment, Integer> books() {
            //#if MC < 1.19.3
            //$$ if (booksEverywhere != null) return booksEverywhere;
            //#endif
            Map<Enchantment, Integer> highest = new IdentityHashMap<>();
            books.forEach((enchantment, levels) -> highest.put(enchantment, levels.nextClearBit(levels.nextSetBit(0)) - 1));
            //#if MC < 1.19.3
            //$$ if (!highest.isEmpty()) booksEverywhere = highest;
            //#endif
            return highest;
        }

        /** What was found, once {@link #step} has nothing left to do; null when the tabs cannot be read (then nothing is filtered). */
        public Shown result() {
            //#if MC < 1.19.3
            //$$ if (everywhere != null) return everywhere;
            //#endif
            if (failed) return null;
            if (items.size() < MIN_PLAUSIBLE) {
                BestInPack.LOGGER.warn("Only {} items found in the creative tabs – ranking every item instead", items.size());
                return null;
            }
            for (Item item : tooMany) found.remove(item);
            summarize(found, tooMany);
            Shown shown = new Shown(items, found, plain);
            //#if MC < 1.19.3
            //$$ everywhere = shown;
            //#endif
            return shown;
        }
    }

    private static void summarize(Map<Item, List<ItemStack>> found, Set<Item> tooMany) {
        StringBuilder sb = new StringBuilder().append(found.size()).append(" items with variants");
        if (!tooMany.isEmpty()) {
            sb.append("; ").append(tooMany.size()).append(" with more than ").append(MAX_VARIANTS).append(" (not ranked piece by piece):");
            int n = 0;
            for (Item item : tooMany) {
                if (n++ == 6) { sb.append(" ..."); break; }
                sb.append(' ').append(item);
            }
        }
        summary = sb.toString();
        BestInPack.LOGGER.debug("Creative inventory: {}", summary);
    }

    /** True when two stacks are one item with the same data. */
    private static boolean sameStack(ItemStack a, ItemStack b) {
        //#if MC >= 1.20.5
        return ItemStack.isSameItemSameComponents(a, b);
        //#else
        //$$ return ItemStack.isSameItemSameTags(a, b);
        //#endif
    }

    //#if MC >= 1.19.3
    /**
     * Where a tab keeps what it shows and what the search finds of it. Private, and found by their types – a
     * Collection and a Set, the only ones a tab has – so the names they have on each loader do not matter.
     */
    private static java.lang.reflect.Field tabItems, tabSearchItems;
    private static boolean fieldsSearched;

    /** True when the contents of a tab can be put back after reading it. */
    public static boolean canRestore() {
        if (!fieldsSearched) {
            fieldsSearched = true;
            try {
                for (java.lang.reflect.Field f : CreativeModeTab.class.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                    if (f.getType() == java.util.Collection.class && tabItems == null) tabItems = f;
                    else if (f.getType() == Set.class && tabSearchItems == null) tabSearchItems = f;
                }
                if (tabItems != null) tabItems.setAccessible(true);
                if (tabSearchItems != null) tabSearchItems.setAccessible(true);
            } catch (Throwable t) {
                BestInPack.LOGGER.warn("Could not reach the contents of the creative tabs", t);
                tabItems = null;
            }
        }
        return tabItems != null && tabSearchItems != null;
    }
    //#endif
}
