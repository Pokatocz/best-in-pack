package com.bestinpack.client;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/** Key handling that changed between game versions. */
public final class Keys {
    private Keys() {}

    /** True when the key mapping is bound to this key (GLFW key code / scan code). */
    public static boolean matches(KeyMapping key, int keyCode, int scanCode) {
        //#if MC >= 26.4
        //$$ return key.matches(new net.minecraft.client.input.KeyEvent(keyCode, scanCode, 0, false));
        //#elif MC >= 1.21.9
        //$$ return key.matches(new net.minecraft.client.input.KeyEvent(keyCode, scanCode, 0));
        //#else
        return key.matches(keyCode, scanCode);
        //#endif
    }

    public static boolean shiftDown() {
        //#if MC >= 1.21.9
        //$$ return Minecraft.getInstance().hasShiftDown();
        //#else
        return net.minecraft.client.gui.screens.Screen.hasShiftDown();
        //#endif
    }

    /** The InputConstants key for a GLFW key code / scan code. */
    public static com.mojang.blaze3d.platform.InputConstants.Key key(int keyCode, int scanCode) {
        //#if MC >= 26.4
        //$$ return com.mojang.blaze3d.platform.InputConstants.getKey(new net.minecraft.client.input.KeyEvent(keyCode, scanCode, 0, false));
        //#elif MC >= 1.21.9
        //$$ return com.mojang.blaze3d.platform.InputConstants.getKey(new net.minecraft.client.input.KeyEvent(keyCode, scanCode, 0));
        //#else
        return com.mojang.blaze3d.platform.InputConstants.getKey(keyCode, scanCode);
        //#endif
    }

    /** Display name of the key mapping's category ("Movement", "Best in Pack"). */
    public static net.minecraft.network.chat.Component categoryName(KeyMapping key) {
        //#if MC >= 1.21.9
        //$$ return key.getCategory().label();
        //#else
        return net.minecraft.network.chat.Component.translatable(key.getCategory());
        //#endif
    }

    /** Self-test: moves the real cursor (window pixels). No-op where the game no longer uses GLFW (26.3+). */
    public static void setCursor(double x, double y) {
        //#if MC >= 26.3
        //#elif MC >= 1.21.9
        //$$ org.lwjgl.glfw.GLFW.glfwSetCursorPos(Minecraft.getInstance().getWindow().handle(), x, y);
        //#else
        org.lwjgl.glfw.GLFW.glfwSetCursorPos(Minecraft.getInstance().getWindow().getWindow(), x, y);
        //#endif
    }

    /** Mouse position in window pixels (26.4 keeps it private and hands out GUI coordinates). */
    public static double mouseX() {
        Minecraft mc = Minecraft.getInstance();
        //#if MC >= 26.4
        //$$ return mc.mouseHandler.getScaledXPos(mc.getWindow()) * mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
        //#else
        return mc.mouseHandler.xpos();
        //#endif
    }

    public static double mouseY() {
        Minecraft mc = Minecraft.getInstance();
        //#if MC >= 26.4
        //$$ return mc.mouseHandler.getScaledYPos(mc.getWindow()) * mc.getWindow().getScreenHeight() / mc.getWindow().getGuiScaledHeight();
        //#else
        return mc.mouseHandler.ypos();
        //#endif
    }

    /** The name of a key for a text: a letter in upper case, as the game itself writes it only from 1.20 on. */
    public static Component name(KeyMapping key) {
        Component name = key.getTranslatedKeyMessage();
        String s = name.getString();
        return s.length() == 1 ? Component.literal(s.toUpperCase(Locale.ROOT)) : name;
    }

    /** The GLFW code of a key by its vanilla name ("key.keyboard.b") – codes are not the same in every version. */
    public static int code(String keyName) {
        return com.mojang.blaze3d.platform.InputConstants.getKey(keyName).getValue();
    }
}
