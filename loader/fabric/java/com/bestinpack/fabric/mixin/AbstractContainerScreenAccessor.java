package com.bestinpack.fabric.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The slot under the mouse (Forge and NeoForge have getSlotUnderMouse(); Fabric needs this accessor). */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
    //#if MC >= 26.4
    //$$ // 26.4: slots are widgets; the screen keeps the hovered one behind a protected getter
    //$$ @org.spongepowered.asm.mixin.gen.Invoker("getHoveredSlot")
    //$$ net.minecraft.client.gui.components.inventory.SlotWidget bestinpack$getHoveredSlotWidget();
    //#else
    @Accessor("hoveredSlot")
    Slot bestinpack$getHoveredSlot();
    //#endif
}
