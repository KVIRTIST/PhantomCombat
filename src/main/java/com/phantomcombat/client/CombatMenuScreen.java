package com.phantomcombat.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

public class CombatMenuScreen extends Screen {
    public CombatMenuScreen() {
        super(Text.literal("PHANTOM COMBAT"));
    }

    @Override
    protected void init() {
        int buttonWidth = 220;
        int left = (this.width - buttonWidth) / 2;
        int top = this.height / 2 - 72;

        addDrawableChild(ButtonWidget.builder(Text.literal("SUMMON  /  ZOMBIE"), button ->
                sendCommand("pc summon zombie")).dimensions(left, top, buttonWidth, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("SUMMON  /  SKELETON"), button ->
                sendCommand("pc summon skeleton")).dimensions(left, top + 25, buttonWidth, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("BASIC ATTACK  /  HELD ITEM"), button ->
                sendCommand("pc attack")).dimensions(left, top + 58, buttonWidth, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("PHANTOM SKILL"), button ->
                sendCommand("pc skill")).dimensions(left, top + 83, buttonWidth, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("CLOSE"), button ->
                this.close()).dimensions(left, top + 116, buttonWidth, 20).build());
    }

    private void sendCommand(String command) {
        if (client != null && client.player != null) {
            client.player.networkHandler.sendChatCommand(command);
            this.close();
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context, mouseX, mouseY, delta);
        context.fill(0, 0, width, height, 0x99080000);
        context.fill(width / 2 - 126, height / 2 - 112, width / 2 + 126, height / 2 + 160, 0xDD160D12);
        context.fill(width / 2 - 126, height / 2 - 112, width / 2 + 126, height / 2 - 109, 0xFFE32636);
        context.drawCenteredTextWithShadow(textRenderer, Text.literal("PHANTOM COMBAT"), width / 2, height / 2 - 99, 0xFFFF3344);
        context.drawCenteredTextWithShadow(textRenderer, Text.literal("CHOOSE YOUR ACTION"), width / 2, height / 2 - 84, 0xFFE8DDE0);
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
