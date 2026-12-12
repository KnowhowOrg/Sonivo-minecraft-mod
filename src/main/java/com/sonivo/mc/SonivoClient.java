package com.sonivo.mc;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public final class SonivoClient implements ClientModInitializer {
    private static KeyBinding openKey;
    private static KeyBinding pauseKey;
    private static KeyBinding nextKey;
    private static KeyBinding prevKey;

    @Override
    public void onInitializeClient() {
        Library.load();
        AudioPlayer.I.setVolume(Library.volume());

        KeyBinding.Category category = KeyBinding.Category.create(Identifier.of("sonivo", "keys"));
        openKey = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.sonivo.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_P, category));
        pauseKey = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.sonivo.pause", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_BACKSLASH, category));
        nextKey = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.sonivo.next", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_BRACKET, category));
        prevKey = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.sonivo.prev", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_BRACKET, category));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openKey.wasPressed()) {
                if (client.currentScreen == null && client.player != null) {
                    client.setScreen(new SonivoScreen());
                }
            }
            while (pauseKey.wasPressed()) AudioPlayer.I.toggle();
            while (nextKey.wasPressed()) AudioPlayer.I.next();
            while (prevKey.wasPressed()) AudioPlayer.I.prev();
        });

        HudRenderCallback.EVENT.register(Hud::render);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> AudioPlayer.I.shutdown());
    }
}
