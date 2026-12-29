package com.oliver.botanikos.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

@Environment(EnvType.CLIENT)
final class BotanikosHelpScreen extends Screen {
    private static final String PROJECT = "https://github.com/erydon-mod/botanikos";
    private static final Identifier PLAQUE = Identifier.fromNamespaceAndPath("botanikos", "textures/gui/botanikos-logo-gui.png");
    private static final int FRAME_WIDTH = 256;
    private static final int FRAME_HEIGHT = 70;
    private static final int COLUMNS = 8;
    private static final int FRAME_COUNT = 152;
    private static final int PANEL_HEIGHT = 166;
    private final Screen parent;

    BotanikosHelpScreen(Screen parent) {
        super(Component.translatable("screen.botanikos.help"));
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
        addRenderableWidget(Button.builder(Component.translatable("gui.back"), button -> onClose())
            .bounds(x, top + 136, buttonWidth, 20).build());
    }

    private void addLink(int x, int y, int width, String label, String url) {
        addRenderableWidget(Button.builder(Component.translatable(label), button -> ConfirmLinkScreen.confirmLinkNow(this, java.net.URI.create(url), false))
            .bounds(x, y, width, 20).tooltip(Tooltip.create(Component.literal(url))).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        extractBackground(context);
        int left = (width - panelWidth()) / 2;
        int top = (height - PANEL_HEIGHT) / 2;
        int right = left + panelWidth();
        context.fill(left, top, right, top + PANEL_HEIGHT, 0xFFB79960);
        context.fill(left + 1, top + 1, right - 1, top + PANEL_HEIGHT - 1, 0xFF14211B);
        drawPlaque(context, top + 10);
        context.centeredText(font, title, width / 2, top + 60, 0xFFF1DBAF);
        super.extractRenderState(context);
    }

    private void drawPlaque(GuiGraphicsExtractor context, int top) {
        // Select a frame from the same cached texture on every draw, as in ERYDON.
        int frame = (int) ((Util.getMillis() / 50L) % FRAME_COUNT);
        int h = Math.min(42, (panelWidth() - 24) * FRAME_HEIGHT / FRAME_WIDTH);
        int w = h * FRAME_WIDTH / FRAME_HEIGHT;
        context.blit(net.minecraft.client.gui.GuiPipeline.TEXTURED, PLAQUE, (width - w) / 2, top,
            (float) ((frame % COLUMNS) * FRAME_WIDTH), (float) ((frame / COLUMNS) * FRAME_HEIGHT),
            w, h, FRAME_WIDTH, FRAME_HEIGHT, FRAME_WIDTH * COLUMNS, FRAME_HEIGHT * (FRAME_COUNT / COLUMNS));
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
