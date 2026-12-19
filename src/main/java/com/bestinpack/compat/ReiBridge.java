package com.bestinpack.compat;

import com.mojang.blaze3d.platform.InputConstants;
import me.shedaniel.rei.api.client.view.ViewSearchBuilder;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.util.EntryStacks;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Roughly Enough Items click-through. Loaded by name only when REI is installed. */
public final class ReiBridge implements Viewer {
    /** The items REI lists, as last read; null before the first look. */
    private static java.util.Set<net.minecraft.world.item.Item> visible;
    /** When REI's list was last read (System.nanoTime). */
    private static long lastRead;

    @Override
    public String name() {
        return "REI";
    }

    /**
     * Asked before every look at the rankings (and at the start of a build), so this is also where a change in REI
     * is noticed: the player hid or showed something since the rankings were built – they are built again. The list
     * is compared by the items in it, not by its length: hiding one item and showing another keeps the length.
     */
    @Override
    public boolean ready() {
        try {
            java.util.List<EntryStack<?>> list = me.shedaniel.rei.api.client.registry.entry.EntryRegistry.getInstance().getPreFilteredList();
            if (list == null || list.isEmpty()) return false; // REI has not filled its list yet: nothing is known
            // Opening the screen asks once per tab, right after one another: one look at the list serves them all.
            long now = System.nanoTime();
            if (lastRead == 0 || now - lastRead > 500_000_000L) { // also after a look that failed: not at once again
                java.util.Set<net.minecraft.world.item.Item> before = visible;
                boolean changed = read(list);
                lastRead = now;
                if (changed && before != null) com.bestinpack.index.ItemIndex.markDirty();
            }
            return visible != null; // a list that could not be read is no list: not ready
        } catch (Throwable t) {
            return false;
        }
    }

    /** Reads the items REI lists now; true when they are not the ones read before. */
    private static boolean read(java.util.List<EntryStack<?>> list) {
        java.util.Set<net.minecraft.world.item.Item> set = new java.util.HashSet<>();
        try {
            for (EntryStack<?> e : new java.util.ArrayList<>(list)) {
                if (e != null && e.getValue() instanceof ItemStack s) set.add(s.getItem());
            }
        } catch (RuntimeException e) {
            return false; // REI is filtering its list right now: keep what was read, the next look reads again
        }
        boolean changed = !set.equals(visible);
        visible = set;
        return changed;
    }

    /** True when REI's filtered list does not contain the item (hidden by the pack or the player). */
    @Override
    public boolean isHidden(ItemStack stack) {
        if (visible == null) {
            java.util.List<EntryStack<?>> list = me.shedaniel.rei.api.client.registry.entry.EntryRegistry.getInstance().getPreFilteredList();
            if (list == null || list.isEmpty()) return false;
            read(list);
            if (visible == null) return false;
        }
        return !visible.contains(stack.getItem());
    }

    /** REI's recipe / usage keys, read reflectively so cloth-config is not needed at compile time. */
    private static boolean matchesKey(boolean uses, int keyCode, int scanCode) {
        try {
            Object cfg = me.shedaniel.rei.api.client.config.ConfigObject.getInstance();
            Object kc = cfg.getClass().getMethod(uses ? "getUsageKeybind" : "getRecipeKeybind").invoke(cfg);
            return kc != null && (Boolean) kc.getClass().getMethod("matchesKey", int.class, int.class).invoke(kc, keyCode, scanCode);
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public boolean matchesRecipeKey(InputConstants.Key key, int keyCode, int scanCode) {
        return matchesKey(false, keyCode, scanCode);
    }

    @Override
    public boolean matchesUsesKey(InputConstants.Key key, int keyCode, int scanCode) {
        return matchesKey(true, keyCode, scanCode);
    }

    @Override
    public Component recipeKeyName() {
        return null;
    }

    @Override
    public Component usesKeyName() {
        return null;
    }

    @Override
    public ItemStack hovered() {
        var overlay = me.shedaniel.rei.api.client.REIRuntime.getInstance().getOverlay();
        if (overlay.isEmpty()) return null;
        EntryStack<?> focused = overlay.get().getEntryList().getFocusedStack();
        if (focused == null || focused.isEmpty()) return null;
        return focused.getValue() instanceof ItemStack s ? s : null;
    }

    @Override
    public boolean typing() {
        var field = me.shedaniel.rei.api.client.REIRuntime.getInstance().getSearchTextField();
        //#if MC >= 1.20.2 || MC < 1.19.4
        return field != null && field.isFocused();
        //#else
        //$$ // REI 12 (1.20.1) for Forge does not expose isFocused() on its TextField; the widget behind it is a vanilla listener.
        //$$ return field instanceof net.minecraft.client.gui.components.events.GuiEventListener l && l.isFocused();
        //#endif
    }

    @Override
    public boolean show(ItemStack stack, boolean usages) {
        EntryStack<ItemStack> entry = EntryStacks.of(stack);
        ViewSearchBuilder builder = ViewSearchBuilder.builder();
        if (usages) builder.addUsagesFor(entry);
        else builder.addRecipesFor(entry);
        return builder.open();
    }
}
