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
        int buttonWidth = 230;
        int left = (this.width - buttonWidth) / 2;
        int top = this.height / 2 - 112;
        int step = 23;

        addButton("SUMMON / ZOMBIE", "pc summon zombie", left, top);
        addButton("SUMMON / SKELETON", "pc summon skeleton", left, top + step);
        addButton("BASIC ATTACK / HELD ITEM", "pc attack", left, top + step * 2);
        addButton("ZOMBIE SKILL / POWER SLAM", "pc skill power_slam", left, top + step * 3);
        addButton("ZOMBIE SKILL / GROUND BREAK", "pc skill ground_break", left, top + step * 4);
        addButton("SKELETON SKILL / PIERCING SHOT", "pc skill piercing_shot", left, top + step * 5);
        addButton("SKELETON SKILL / BONE VOLLEY", "pc skill bone_volley", left, top + step * 6);
        addButton("TURN-BASED MODE / OFF", "pc mode off", left, top + step * 7);
        addButton("TURN-BASED MODE / ON", "pc mode on", left, top + step * 8);
        addDrawableChild(ButtonWidget.builder(Text.literal("CLOSE"), button -> this.close())
                .dimensions(left, top + step * 9, buttonWidth, 20).build());
    }

    private void addButton(String label, String command, int x, int y) {
        addDrawableChild(ButtonWidget.builder(Text.literal(label), button -> sendCommand(command))
                .dimensions(x, y, 230, 20).build());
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
        context.fill(width / 2 - 132, height / 2 - 140, width / 2 + 132, height / 2 + 132, 0xDD160D12);
        context.fill(width / 2 - 132, height / 2 - 140, width / 2 + 132, height / 2 - 137, 0xFFE32636);
        context.drawCenteredTextWithShadow(textRenderer, Text.literal("PHANTOM COMBAT"), width / 2, height / 2 - 128, 0xFFFF3344);
        context.drawCenteredTextWithShadow(textRenderer, Text.literal("CHOOSE YOUR ACTION"), width / 2, height / 2 - 116, 0xFFE8DDE0);
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}