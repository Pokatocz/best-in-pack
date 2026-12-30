package com.bestinpack.client.gui;

import com.bestinpack.config.Config;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * What the mod list's "Config" button opens: there is no settings screen – the JSON file is the settings, like JEI –
 * so this opens config/bestinpack/ on its first tick and goes straight back to the mod list.
 */
public final class OpenFolderScreen extends Screen {
    private final Screen parent;
    private boolean done;

    public OpenFolderScreen(Screen parent) {
        super(Component.translatable("bestinpack.button.config"));
        this.parent = parent;
    }

    @Override
    public void tick() {
        if (done || this.minecraft == null) return;
        done = true;
        Config.current().ensureFile(); // make sure the folder and both files exist, and leave alone what was edited
        com.bestinpack.config.Overrides.get(); // and overrides.json, for modpack authors
        Gfx.openFolder(Config.dir());
        com.bestinpack.client.Screens.set(parent);
    }

    @Override
    //#if MC >= 26.4
    //$$ public void render(GuiGraphics graphics) {
    //$$     if (parent != null) graphics.extractWithoutMouse(() -> parent.render(graphics));
    //$$ }
    //#elif MC >= 1.20
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (parent != null) parent.render(graphics, -1, -1, delta);
    }
    //#else
    //$$ public void render(com.mojang.blaze3d.vertex.PoseStack pose, int mouseX, int mouseY, float delta) {
    //$$     if (parent != null) parent.render(pose, -1, -1, delta);
    //$$ }
    //#endif
}
