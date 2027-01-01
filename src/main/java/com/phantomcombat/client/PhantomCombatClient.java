package com.phantomcombat.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public class PhantomCombatClient implements ClientModInitializer {
    private static boolean inBattle;
    private static Perspective previousPerspective = Perspective.FIRST_PERSON;
    private static float cameraBlend;
    private static KeyBinding openMenuKey;

    @Override
    public void onInitializeClient() {
        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.phantomcombat.open_menu",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_M,
                "category.phantomcombat"
        ));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("pcmenu").executes(context -> {
                    MinecraftClient.getInstance().setScreen(new CombatMenuScreen());
                    return 1;
                })));


        ClientSendMessageEvents.COMMAND.register(command -> {
            String normalized = command.trim().toLowerCase();
            if (normalized.equals("pc start")) beginBattleCamera();
            else if (normalized.equals("pc end")) endBattleCamera();
        });

        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
            String text = message.getString();
            if (text.contains("[PHANTOM_COMBAT_AMBUSH]") || text.contains("[PHANTOM_COMBAT_SURROUNDED]")) {
                beginBattleCamera();
                return false;
            }
            if (text.contains("[PHANTOM_COMBAT_END]")) {
                endBattleCamera();
                return false;
            }
            return true;
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openMenuKey.wasPressed()) {
                if (client.player != null && client.currentScreen == null) {
                    client.setScreen(new CombatMenuScreen());
                }
            }
            if (inBattle) cameraBlend = Math.min(1.0F, cameraBlend + 0.035F);
            else cameraBlend = Math.max(0.0F, cameraBlend - 0.035F);
        });
    }

    private static void beginBattleCamera() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || inBattle) return;
        previousPerspective = client.options.getPerspective();
        inBattle = true;
        client.options.setPerspective(Perspective.THIRD_PERSON_BACK);
    }

    private static void endBattleCamera() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!inBattle) return;
        inBattle = false;
        if (client.player != null) client.options.setPerspective(previousPerspective);
    }

    public static boolean isInBattle() {
        return inBattle;
    }

    public static float getCameraBlend() {
        return cameraBlend;
    }
}
