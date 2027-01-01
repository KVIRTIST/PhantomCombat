package com.phantomcombat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

public class PhantomCombatScreen extends Screen {
    private static final int PANEL_WIDTH = 250;
    private static final int BUTTON_WIDTH = 190;

    public PhantomCombatScreen() {
        super(Text.literal("PHANTOM COMBAT"));
    }

    @Override
    protected void init() {
        int left = (this.width - BUTTON_WIDTH) / 2;
        int top = this.height / 2 - 62;

        addDrawableChild(ButtonWidget.builder(Text.literal("ATTACK"), button -> runCommand("pc attack"))
            .dimensions(left, top, BUTTON_WIDTH, 22).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("SKILL"), button -> runCommand("pc skill"))
            .dimensions(left, top + 27, BUTTON_WIDTH, 22).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("GUARD"), button -> runCommand("pc guard"))
            .dimensions(left, top + 54, BUTTON_WIDTH, 22).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("STATUS"), button -> runCommand("pc status"))
            .dimensions(left, top + 81, BUTTON_WIDTH, 22).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("END BATTLE"), button -> {
            runCommand("pc end");
            close();
        }).dimensions(left, top + 108, BUTTON_WIDTH, 22).build());
    }

    private void runCommand(String command) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null && client.getNetworkHandler() != null) {
            client.getNetworkHandler().sendChatCommand(command);
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context, mouseX, mouseY, delta);
        context.fill(0, 0, width, height, 0xA8000000);

        int left = (width - PANEL_WIDTH) / 2;
        int top = height / 2 - 100;
        context.fill(left - 3, top - 3, left + PANEL_WIDTH + 3, top + 166, 0xFFB51F2B);
        context.fill(left, top, left + PANEL_WIDTH, top + 160, 0xFF171318);
        context.fill(left, top, left + PANEL_WIDTH, top + 3, 0xFFE52B3A);
        context.drawCenteredTextWithShadow(textRenderer, Text.literal("PHANTOM COMBAT"), width / 2, top + 14, 0xFFFF4050);
        context.drawCenteredTextWithShadow(textRenderer, Text.literal("CHOOSE YOUR ACTION"), width / 2, top + 29, 0xFFDDDDDD);

        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
