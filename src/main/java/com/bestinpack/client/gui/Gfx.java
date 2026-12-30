package com.bestinpack.client.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.nio.file.Path;
import java.util.List;

/** Drawing calls whose shape changed between game versions, in one place. */
public final class Gfx {
    private Gfx() {}

    /** Draws a texture region (u/v/size in pixels of a texW × texH texture). */
    public static void blit(GuiGraphics g, Object texture, int x, int y, float u, float v, int w, int h, int texW, int texH) {
        //#if MC >= 26.4
        //$$ g.blit(net.minecraft.client.gui.GuiPipeline.TEXTURED, (net.minecraft.resources.Identifier) texture, x, y, u, v, w, h, texW, texH);
        //#elif MC >= 1.21.11
        //$$ g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, (net.minecraft.resources.Identifier) texture, x, y, u, v, w, h, texW, texH);
        //#elif MC >= 1.21.6
        //$$ g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, (net.minecraft.resources.ResourceLocation) texture, x, y, u, v, w, h, texW, texH);
        //#elif MC >= 1.21.2
        //$$ g.blit(net.minecraft.client.renderer.RenderType::guiTextured, (net.minecraft.resources.ResourceLocation) texture, x, y, u, v, w, h, texW, texH);
        //#else
        g.blit((net.minecraft.resources.ResourceLocation) texture, x, y, u, v, w, h, texW, texH);
        //#endif
    }

    public static void outline(GuiGraphics g, int x, int y, int w, int h, int color) {
        //#if MC >= 26.1
        //$$ g.outline(x, y, w, h, color);
        //#elif MC >= 1.21.9 && MC < 1.21.11
        //$$ g.submitOutline(x, y, w, h, color);
        //#else
        g.renderOutline(x, y, w, h, color);
        //#endif
    }

    public static void itemTooltip(GuiGraphics g, Font font, ItemStack stack, int x, int y) {
        //#if MC >= 1.21.6
        //$$ g.setTooltipForNextFrame(font, stack, x, y);
        //#else
        g.renderTooltip(font, stack, x, y);
        //#endif
    }

    public static void textTooltip(GuiGraphics g, Font font, List<FormattedCharSequence> lines, int x, int y) {
        //#if MC >= 1.21.6
        //$$ g.setTooltipForNextFrame(font, lines, x, y);
        //#else
        g.renderTooltip(font, lines, x, y);
        //#endif
    }

    /** Icons are drawn at a depth of about 150, tooltips at 400: a window in between covers the one and not the other. */
    private static final float ABOVE = 200;

    /** Draws over everything that was drawn before, icons included, and under the tooltips. Icons in there: {@link #iconAbove}. */
    public static void above(GuiGraphics g, Runnable draw) {
        //#if MC >= 1.21.6
        //$$ g.nextStratum();
        //$$ draw.run();
        //#else
        g.pose().pushPose();
        g.pose().translate(0, 0, ABOVE);
        draw.run();
        g.pose().popPose();
        //#endif
    }

    /** The icon of an item in what {@link #above} draws. */
    public static void iconAbove(GuiGraphics context, ItemStack stack, int x, int y) {
        //#if MC < 1.19.4
        //$$ // Before 1.19.4 icons know nothing of the pose, they have a depth of their own.
        //$$ net.minecraft.client.renderer.entity.ItemRenderer items = net.minecraft.client.Minecraft.getInstance().getItemRenderer();
        //$$ float depth = items.blitOffset;
        //$$ items.blitOffset = depth + ABOVE;
        //$$ context.renderItem(stack, x, y);
        //$$ items.blitOffset = depth;
        //#else
        context.renderItem(stack, x, y);
        //#endif
    }

    /** The small arrow of a line that leads on, or of the way back: 4 by 7. */
    public static void arrow(GuiGraphics g, int x, int y, boolean right, int color) {
        for (int row = 0; row < 7; row++) {
            int in = Math.min(row, 6 - row), from = Math.max(0, in - 1), to = in + 1;
            if (right) g.fill(x + from, y + row, x + to, y + row + 1, color);
            else g.fill(x + 4 - to, y + row, x + 4 - from, y + row + 1, color);
        }
    }

    /** The sound of a button. */
    public static void clickSound() {
        //#if MC >= 26.4
        //$$ net.minecraft.client.gui.components.AbstractWidget.playButtonClickSound(net.minecraft.client.Minecraft.getInstance().getSoundManager());
        //#else
        net.minecraft.client.Minecraft.getInstance().getSoundManager().play(
                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
        //#endif
    }

    /** Draws texts in one go: up to 1.21.1 each text is a draw call of its own otherwise, two hundred for a full list. */
    public static void batched(GuiGraphics g, Runnable texts) {
        //#if MC >= 1.20 && MC < 1.21.2
        g.drawManaged(texts);
        //#else
        //$$ texts.run();
        //#endif
    }

    /** True where the model of an icon can be loaded ahead of drawing it. */
    //#if MC < 1.21.2
    public static final boolean CAN_LOAD_ICONS = true;
    //#else
    //$$ public static final boolean CAN_LOAD_ICONS = false;
    //#endif

    /**
     * Loads the model an icon is drawn with. The game has them all in memory; with ModernFix's dynamic resources, which
     * big packs use to save that memory, a model is only loaded when it is first asked for.
     */
    public static void loadIcon(ItemStack stack) {
        //#if MC < 1.21.2
        net.minecraft.client.Minecraft client = net.minecraft.client.Minecraft.getInstance();
        try {
            client.getItemRenderer().getModel(stack, client.level, client.player, 0);
        } catch (Throwable t) {
            // Whatever is wrong with it shows when it is drawn.
            com.bestinpack.BestInPack.LOGGER.debug("Loading the icon of {} ahead failed", stack, t);
        }
        //#endif
    }

    public static void openFolder(Path dir) {
        //#if MC >= 26.3
        //$$ com.mojang.blaze3d.Blaze3D.openPath(dir);
        //#elif MC >= 1.21.11
        //$$ net.minecraft.util.Util.getPlatform().openPath(dir);
        //#elif MC >= 1.21
        //$$ net.minecraft.Util.getPlatform().openPath(dir);
        //#else
        net.minecraft.Util.getPlatform().openFile(dir.toFile());
        //#endif
    }
}
