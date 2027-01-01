package com.phantomcombat;

import com.mojang.blaze3d.platform.InputUtil;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public class PhantomCombatClient implements ClientModInitializer {
    // The K key is a fallback if the client command is unavailable.
    private static KeyBinding openMenuKey;

    @Override
    public void onInitializeClient() {
        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.phantomcombat.open_menu",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_K,
            "category.phantomcombat"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openMenuKey.wasPressed()) {
                openMenu(client);
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
            dispatcher.register(ClientCommandManager.literal("pcmenu")
                .executes(context -> {
                    openMenu(MinecraftClient.getInstance());
                    return 1;
                })
            )
        );
    }

    private static void openMenu(MinecraftClient client) {
        if (client.player == null) return;
        client.setScreen(new PhantomCombatScreen());
    }
}
