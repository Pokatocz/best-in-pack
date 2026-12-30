package com.bestinpack.client;

import com.bestinpack.client.gui.BestInPackScreen;
import com.bestinpack.compat.HoveredItem;
import com.bestinpack.config.Config;
import com.bestinpack.index.ItemIndex;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.function.Consumer;

/**
 * Everything Best in Pack does on the client, shared by all loaders. Each loader's entry point creates the key
 * mapping, registers it, and forwards its events to the {@code on…} methods here.
 */
public final class BestInPackClient {
    private BestInPackClient() {}

    /** The open key ("Open Best in Pack", B by default). Set by the loader before the first tick. */
    public static KeyMapping openKey;

    public static final String KEY_NAME = "key.bestinpack.open";
    public static final String KEY_CATEGORY = "key.category.bestinpack.general";

    /** Ticks to wait after joining before the rankings are made, so the join itself is not slowed down. */
    private static final int BUILD_DELAY_TICKS = 40;
    private static int buildCountdown = -1;
    /** True from joining until the world is on screen – the delay before the first build starts only then. */
    private static boolean awaitingWorld;
    /** The longest wait for the world to show, in ticks; after it the index is built anyway. */
    private static int worldWait;
    private static int filesTicks;

    /**
     * Opens Best in Pack from another screen: on the hovered item's row when there is one, otherwise as usual.
     * Does nothing while the player is typing, or on screens that are neither inventories nor recipe viewers.
     */
    /** The default open key: "openKey" from the config (B unless a modpack changed it). */
    public static com.mojang.blaze3d.platform.InputConstants.Key defaultOpenKey() {
        try {
            return com.mojang.blaze3d.platform.InputConstants.getKey(com.bestinpack.config.Config.get().openKey);
        } catch (Throwable t) {
            com.bestinpack.BestInPack.LOGGER.warn("Unknown openKey in the config – using B", t);
            return com.mojang.blaze3d.platform.InputConstants.getKey("key.keyboard.b");
        }
    }

    public static boolean jumpFromScreen(Minecraft client, Screen screen) {
        if (client.level == null || HoveredItem.typing(screen)) return false;
        ItemStack hovered = HoveredItem.get(screen);
        if (hovered.isEmpty() && !(screen instanceof AbstractContainerScreen<?>)) return false;
        com.bestinpack.client.Screens.set(hovered.isEmpty() ? new BestInPackScreen(screen) : BestInPackScreen.openAt(screen, hovered));
        return !hovered.isEmpty();
    }

    // ------------------------------------------------------------------ events (called by the loader)

    public static void onClientTick(Minecraft client) {
        Discovery.tick(client);
        if (openKey != null) {
            while (openKey.consumeClick()) {
                if (com.bestinpack.client.Screens.current() == null) {
                    com.bestinpack.client.Screens.set(new BestInPackScreen(null));
                }
            }
        }
        // What was set in the list of enchantments is written when the screen is gone, whatever closed it. (Forge 67.0 closes a
        // screen without telling it: Screen.removed is never called there.)
        if (!(com.bestinpack.client.Screens.current() instanceof BestInPackScreen)) Config.get().saveEnchantments(false);
        if (client.level == null || client.player == null) return;
        // The settings files are edited in a text editor while the game runs: what is saved there counts at once.
        if (++filesTicks % 5 == 0 && Config.follow()) {
            ItemIndex.look();
            if (!(com.bestinpack.client.Screens.current() instanceof BestInPackScreen)) JoinMessages.trouble(client);
        }
        // The rankings are made shortly after joining, so that they are there for the first Shift-tooltip or opening.
        if (buildCountdown > 0) {
            boolean wait = false;
            // The delay starts when the world is on screen, not under "Loading terrain": what a server sends after
            // the login (a mod's own data such as Silent Gear's materials, NeoForge's data maps with mod fuels) can
            // arrive seconds after the join when the server is busy, and an index built before that misses it.
            if (awaitingWorld) {
                if (com.bestinpack.client.Screens.current() == null || --worldWait <= 0) awaitingWorld = false;
                else wait = true;
            }
            if (!wait && --buildCountdown == 0) JoinMessages.afterJoin(client);
        }
        // They are made a few milliseconds at a time: a big pack takes seconds, and nobody should have to stand still
        // for that. More while a menu is open, and most while the screen has nothing to show yet.
        Screen open = com.bestinpack.client.Screens.current();
        boolean here = open instanceof BestInPackScreen;
        if (buildCountdown == 0 || here) {
            ItemIndex.tick(client.level, client.player, here ? (ItemIndex.ready() ? 12 : 40) : open != null ? 8 : 5, here);
        }
    }

    /** The index depends on the world (enabled features, mod hooks), so it is rebuilt after each join. */
    public static void onJoin() {
        Config.current(); // what was edited in the menu
        ItemIndex.markDirty();
        buildCountdown = BUILD_DELAY_TICKS;
        awaitingWorld = true;
        worldWait = 1200;
        Discovery.onJoin(Minecraft.getInstance());
    }

    public static void onLeave() {
        Config.get().saveEnchantments(true);
        ItemIndex.clear();
        //#if MC >= 26.3
        //$$ com.bestinpack.index.Fuel.forget(); // the furnace context holds the world that is being left
        //#endif
        buildCountdown = -1;
        Discovery.onDisconnect();
    }

    /**
     * A key pressed while some screen is open. The open key also works inside inventories and recipe viewers:
     * over an item it jumps straight to that item's row, otherwise it just opens the screen. Returns true when the
     * key was used (the loader then stops the screen from also handling it).
     */
    public static boolean onScreenKey(Screen screen, int keyCode, int scanCode) {
        if (screen instanceof BestInPackScreen || openKey == null) return false;
        if (!Keys.matches(openKey, keyCode, scanCode) || !Config.get().openKeyInMenus) return false;
        Minecraft client = Minecraft.getInstance();
        Screen before = com.bestinpack.client.Screens.current();
        jumpFromScreen(client, screen);
        return com.bestinpack.client.Screens.current() != before;
    }

    /** Small button above the survival inventory, so the screen is reachable without remembering the key. */
    public static void onScreenInit(Screen screen, Consumer<AbstractWidget> addWidget) {
        if (!(screen instanceof InventoryScreen inv)) return;
        Button button = Button.builder(Component.translatable("bestinpack.button.inventory"),
                        btn -> com.bestinpack.client.Screens.set(new BestInPackScreen(screen)))
                .bounds((screen.width - 176) / 2 + 176 - 28, 0, 28, 20).build();
        button.setTooltip(Tooltip.create(Component.translatable("bestinpack.button.inventory.tooltip")));
        place(screen, button);
        addWidget.accept(button);
        BUTTONS.put(inv, new java.lang.ref.WeakReference<>(button));
    }

    /**
     * Puts the button where the settings say, or hides it. The inventory slides 77 px to the right while the recipe book
     * is open. Vanilla keeps its own recipe-book toggle at (x + 104), so the button follows that one instead of guessing.
     */
    private static void place(Screen screen, Button button) {
        Config cfg = Config.get();
        //#if MC >= 26.4
        //$$ button.setVisible(cfg.inventoryButton);
        //#else
        button.visible = cfg.inventoryButton;
        //#endif
        int left = (screen.width - 176) / 2, top = (screen.height - 166) / 2;
        for (GuiEventListener w : screen.children()) {
            if (w instanceof ImageButton img && w != button && img.getWidth() == 20 && img.getHeight() == 18) {
                left = img.getX() - 104;
                break;
            }
        }
        button.setX(left + 176 - 28 + cfg.inventoryButtonX);
        button.setY(top - 22 + cfg.inventoryButtonY);
    }

    /** Before every frame: the recipe book may have been opened, or the settings edited. */
    public static void onScreenRender(Screen screen) {
        if (!(screen instanceof InventoryScreen inv)) return;
        Button button = buttonOf(inv);
        if (button != null) place(screen, button);
    }

    /** Adds "Best in Pack: #3 of 54 chestplates" to an item tooltip (while Shift is held, by default). */
    public static void onTooltip(ItemStack stack, List<Component> lines) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || stack.isEmpty()) return;
        Config.TooltipRank mode = Config.get().tooltipRank;
        if (mode == Config.TooltipRank.OFF) return;
        if (mode == Config.TooltipRank.SHIFT && !Keys.shiftDown()) return;
        // onlyDiscovered: an item the player never had is "???" in the rankings; its place is not told here either
        // (in a recipe viewer, a chest or a trade), or the row could be found by it.
        if (Discovery.active() && !Discovery.isKnown(stack.getItem())) return;
        // Only reads the finished index – a tooltip never triggers the (slow) build itself.
        List<ItemIndex.RankEntry> ranks = ItemIndex.ranksFor(stack);
        Config cfg = Config.get();
        boolean set = false;
        for (ItemIndex.RankEntry r : ranks) {
            if (!cfg.tooltipShows(r.groupKey())) continue;
            Component group = Component.translatable("bestinpack.group." + r.groupKey());
            Component line = Component.translatable("bestinpack.tooltip.rank", r.rank(), r.total(), group)
                    .withStyle(r.rank() == 1 ? ChatFormatting.GOLD : ChatFormatting.YELLOW);
            lines.add(line);
            set |= r.set();
        }
        // What the modpack decided in overrides.json is said so (unless its "showMarks" is off).
        if (set && com.bestinpack.config.Overrides.get().showMarks) {
            lines.add(Component.translatable("bestinpack.tooltip.set").withStyle(ChatFormatting.LIGHT_PURPLE));
        }
    }

    /**
     * The BiP button of each open inventory screen. Weak on both sides: screens come and go, and a button knows its
     * screen (the click handler), so a map that held the button would hold every inventory screen ever opened.
     * The screen itself keeps its button alive for as long as it shows it.
     */
    private static final java.util.Map<Screen, java.lang.ref.WeakReference<Button>> BUTTONS = new java.util.WeakHashMap<>();

    public static Button buttonOf(Screen screen) {
        java.lang.ref.WeakReference<Button> ref = BUTTONS.get(screen);
        return ref == null ? null : ref.get();
    }

    /** Self-test: how many inventory screens are still remembered. */
    public static int buttonsRemembered() {
        return BUTTONS.size();
    }
}
