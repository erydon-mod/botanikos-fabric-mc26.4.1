package com.oliver.botanikos.client;

import com.oliver.botanikos.options.FamilyUi;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

@Environment(EnvType.CLIENT)
final class BotanikosHelpScreen extends Screen {
    private static final String PROJECT = "https://github.com/erydon-mod/botanikos";
    private static final int PANEL_HEIGHT = 166;
    private final Screen parent;

    BotanikosHelpScreen(Screen parent) {
        super(FamilyUi.text(Component.translatable("screen.botanikos.help")));
        this.parent = parent;
    }

    private int panelWidth() {
        return Math.min(260, width - 24);
    }

    @Override
    protected void init() {
        int top = (height - PANEL_HEIGHT) / 2;
        int buttonWidth = panelWidth() - 40;
        int x = (width - buttonWidth) / 2;
        addLink(x, top + 79, buttonWidth, "button.botanikos.guide", PROJECT + "#readme");
        addLink(x, top + 103, buttonWidth, "button.botanikos.issues", PROJECT + "/issues");
        addRenderableWidget(new FamilyUi.Button(x, top + 133, buttonWidth, 20,
                Component.translatable("gui.back"), false, button -> onClose()));
    }

    private void addLink(int x, int y, int width, String label, String url) {
        var link = new FamilyUi.Button(x, y, width, 20, Component.translatable(label), false,
                button -> ConfirmLinkScreen.confirmLinkNow(this, java.net.URI.create(url), false));
        link.setTooltip(Tooltip.create(FamilyUi.text(url)));
        addRenderableWidget(link);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        FamilyUi.background(context, width, height);
        int left = (width - panelWidth()) / 2;
        int top = (height - PANEL_HEIGHT) / 2;
        FamilyUi.panel(context, left, top, panelWidth(), PANEL_HEIGHT);
        FamilyUi.mark(context, "botanikos", width / 2, top + 9, 46);
        Component heading = FamilyUi.fit(title.getString(), panelWidth() - 32);
        context.text(font, heading, (width - FamilyUi.width(heading)) / 2, top + 61,
                FamilyUi.INK, false);
        super.extractRenderState(context);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
