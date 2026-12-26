package com.createmoremusic.client;

import com.createmoremusic.block.LinkedJukeboxBlockEntity;
import com.createmoremusic.menu.LinkedJukeboxMenu;
import com.createmoremusic.network.JukeboxControlPayload;
import com.createmoremusic.network.SetJukeboxFrequencyPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Clean Create-styled brass & dark-wood container screen for the Linked Jukebox.
 */
public class LinkedJukeboxScreen extends AbstractContainerScreen<LinkedJukeboxMenu> {

    private static final int GUI_WIDTH = 236;
    private static final int GUI_HEIGHT = 230;

    private static final int FREQ_X = 198;
    private static final int FREQ_BLUE_Y = 24;
    private static final int FREQ_RED_Y = 48;

    private static final int SLIDER_X = 100;
    private static final int SLIDER_Y = 124;
    private static final int SLIDER_W = 124;
    private static final int SLIDER_H = 12;

    private EditBox songTitleBox;
    private Button burnButton;
    private Button playPauseButton;
    private Button orderButton;
    private Button loopButton;
    private boolean draggingVolume = false;

    public LinkedJukeboxScreen(LinkedJukeboxMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = GUI_WIDTH;
        this.imageHeight = GUI_HEIGHT;
        this.inventoryLabelX = LinkedJukeboxMenu.PLAYER_INV_X;
        this.inventoryLabelY = LinkedJukeboxMenu.PLAYER_INV_Y - 11;
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos;
        int y = topPos;

        songTitleBox = new EditBox(font, x + 96, y + 48, 92, 14, Component.translatable("gui.create_more_music.song_name"));
        songTitleBox.setMaxLength(64);
        songTitleBox.setHint(Component.translatable("gui.create_more_music.song_name"));
        addRenderableWidget(songTitleBox);

        burnButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_more_music.select_file"),
                        btn -> onBurnClicked())
                .bounds(x + 96, y + 66, 92, 16)
                .build());

        // Playback controls row
        addRenderableWidget(Button.builder(Component.literal("|<"),
                        btn -> sendControl(LinkedJukeboxBlockEntity.ControlAction.PREV, 0))
                .bounds(x + 12, y + 102, 22, 18)
                .build());

        playPauseButton = addRenderableWidget(Button.builder(Component.literal(">"),
                        btn -> sendControl(LinkedJukeboxBlockEntity.ControlAction.TOGGLE_PLAY, 0))
                .bounds(x + 36, y + 102, 26, 18)
                .build());

        addRenderableWidget(Button.builder(Component.literal(">|"),
                        btn -> sendControl(LinkedJukeboxBlockEntity.ControlAction.NEXT, 0))
                .bounds(x + 64, y + 102, 22, 18)
                .build());

        orderButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_more_music.order.sequential"),
                        btn -> sendControl(LinkedJukeboxBlockEntity.ControlAction.CYCLE_ORDER, 0))
                .bounds(x + 96, y + 102, 66, 18)
                .build());

        loopButton = addRenderableWidget(Button.builder(
                        Component.translatable("gui.create_more_music.loop.playlist"),
                        btn -> sendControl(LinkedJukeboxBlockEntity.ControlAction.CYCLE_LOOP, 0))
                .bounds(x + 164, y + 102, 60, 18)
                .build());

        updateButtonLabels();
    }

    private void onBurnClicked() {
        if (!menu.hasEmptyDiskInBurner()) {
            ClientAudioUploader.setStatus("Insert an Empty Disk into the burner slot first.", 0xFF5555);
            return;
        }
        ClientAudioUploader.startPickAndUpload(menu.getJukeboxRef(), songTitleBox.getValue());
    }

    private void sendControl(LinkedJukeboxBlockEntity.ControlAction action, int arg) {
        PacketDistributor.sendToServer(new JukeboxControlPayload(menu.getJukeboxRef(), action.ordinal(), arg));
    }

    private void updateButtonLabels() {
        if (playPauseButton != null) {
            playPauseButton.setMessage(Component.literal(menu.isPlaying() ? "||" : ">"));
        }
        if (orderButton != null) {
            String key = menu.getOrderMode() == LinkedJukeboxBlockEntity.OrderMode.SHUFFLE
                    ? "gui.create_more_music.order.shuffle"
                    : "gui.create_more_music.order.sequential";
            orderButton.setMessage(Component.translatable(key));
        }
        if (loopButton != null) {
            String key = switch (menu.getLoopMode()) {
                case OFF -> "gui.create_more_music.loop.off";
                case LOOP_PLAYLIST -> "gui.create_more_music.loop.playlist";
                case LOOP_SINGLE -> "gui.create_more_music.loop.single";
            };
            loopButton.setMessage(Component.translatable(key));
        }
        if (burnButton != null) {
            burnButton.active = !ClientAudioUploader.isBusy();
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateButtonLabels();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (songTitleBox != null && songTitleBox.isFocused()) {
            if (keyCode == 256) { // Escape closes screen
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
            if (songTitleBox.keyPressed(keyCode, scanCode, modifiers) || songTitleBox.canConsumeInput()) {
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Frequency Blue/Red slot clicks (synced with side panel)
        if (isHoveringSlot(FREQ_X, FREQ_BLUE_Y, mouseX, mouseY)) {
            ItemStack toSet = (button == 1) ? ItemStack.EMPTY : menu.getCarried().copyWithCount(1);
            PacketDistributor.sendToServer(new SetJukeboxFrequencyPayload(menu.getJukeboxRef(), true, toSet));
            return true;
        }
        if (isHoveringSlot(FREQ_X, FREQ_RED_Y, mouseX, mouseY)) {
            ItemStack toSet = (button == 1) ? ItemStack.EMPTY : menu.getCarried().copyWithCount(1);
            PacketDistributor.sendToServer(new SetJukeboxFrequencyPayload(menu.getJukeboxRef(), false, toSet));
            return true;
        }

        // Volume slider
        int sx = leftPos + SLIDER_X;
        int sy = topPos + SLIDER_Y;
        if (mouseX >= sx && mouseX <= sx + SLIDER_W && mouseY >= sy && mouseY <= sy + SLIDER_H) {
            draggingVolume = true;
            applyVolumeFromMouse(mouseX);
            return true;
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingVolume) {
            applyVolumeFromMouse(mouseX);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        draggingVolume = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void applyVolumeFromMouse(double mouseX) {
        double rel = (mouseX - (leftPos + SLIDER_X)) / SLIDER_W;
        int pct = (int) Math.round(Math.max(0.0, Math.min(1.0, rel)) * 100.0);
        sendControl(LinkedJukeboxBlockEntity.ControlAction.SET_VOLUME, pct);
    }

    private boolean isHoveringSlot(int relX, int relY, double mouseX, double mouseY) {
        int sx = leftPos + relX;
        int sy = topPos + relY;
        return mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;

        // Outer Create brass-trimmed dark wood frame
        g.fill(x, y, x + GUI_WIDTH, y + GUI_HEIGHT, 0xFF2B2118);
        g.fill(x + 2, y + 2, x + GUI_WIDTH - 2, y + GUI_HEIGHT - 2, 0xFF4A3728);
        g.renderOutline(x, y, GUI_WIDTH, GUI_HEIGHT, 0xFFC89B44);
        g.renderOutline(x + 2, y + 2, GUI_WIDTH - 4, GUI_HEIGHT - 4, 0xFF8A6728);

        // Title header band
        g.fill(x + 4, y + 4, x + GUI_WIDTH - 4, y + 19, 0xFF35261A);

        // Playlist 4x4 panel
        g.fill(x + 9, y + 21, x + 87, y + 99, 0xFF2F241B);
        g.renderOutline(x + 9, y + 21, 78, 78, 0xFF9C7634);
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 4; col++) {
                int idx = row * 4 + col;
                int sx = x + LinkedJukeboxMenu.PLAYLIST_START_X + col * 18 - 1;
                int sy = y + LinkedJukeboxMenu.PLAYLIST_START_Y + row * 18 - 1;
                drawSlot(g, sx, sy, menu.isPlaying() && menu.getCurrentSlot() == idx ? 0xFFFFCC44 : 0xFF6B533E);
            }
        }

        // Burner panel
        g.fill(x + 92, y + 21, x + 192, y + 99, 0xFF2F241B);
        g.renderOutline(x + 92, y + 21, 100, 78, 0xFF9C7634);
        drawSlot(g, x + LinkedJukeboxMenu.BURNER_SLOT_X - 1, y + LinkedJukeboxMenu.BURNER_SLOT_Y - 1, 0xFFB88A38);

        // Frequency slots panel (Blue & Red)
        g.fill(x + 195, y + 21, x + 225, y + 73, 0xFF2F241B);
        g.renderOutline(x + 195, y + 21, 30, 52, 0xFF9C7634);
        drawSlot(g, x + FREQ_X, y + FREQ_BLUE_Y, 0xFF3D7BD9); // Blue slot
        drawSlot(g, x + FREQ_X, y + FREQ_RED_Y, 0xFFD94A3D);  // Red slot

        // Volume bar
        int volPct = menu.getVolumePercent();
        g.fill(x + SLIDER_X, y + SLIDER_Y, x + SLIDER_X + SLIDER_W, y + SLIDER_Y + SLIDER_H, 0xFF1E1711);
        int fillW = (int) (SLIDER_W * (volPct / 100.0f));
        g.fill(x + SLIDER_X + 1, y + SLIDER_Y + 1, x + SLIDER_X + Math.max(1, fillW - 1), y + SLIDER_Y + SLIDER_H - 1, 0xFFC89B44);
        g.renderOutline(x + SLIDER_X, y + SLIDER_Y, SLIDER_W, SLIDER_H, 0xFF8A6728);

        // Player inventory slots
        g.fill(x + LinkedJukeboxMenu.PLAYER_INV_X - 4, y + LinkedJukeboxMenu.PLAYER_INV_Y - 14,
                x + LinkedJukeboxMenu.PLAYER_INV_X + 9 * 18 + 3, y + LinkedJukeboxMenu.HOTBAR_Y + 21, 0xFF33261C);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                drawSlot(g, x + LinkedJukeboxMenu.PLAYER_INV_X + col * 18 - 1,
                        y + LinkedJukeboxMenu.PLAYER_INV_Y + row * 18 - 1, 0xFF6B533E);
            }
        }
        for (int col = 0; col < 9; col++) {
            drawSlot(g, x + LinkedJukeboxMenu.PLAYER_INV_X + col * 18 - 1,
                    y + LinkedJukeboxMenu.HOTBAR_Y - 1, 0xFF6B533E);
        }

        // Render synced frequency item icons
        g.renderItem(menu.getFirstFrequencyStack(), x + FREQ_X + 1, y + FREQ_BLUE_Y + 1);
        g.renderItem(menu.getSecondFrequencyStack(), x + FREQ_X + 1, y + FREQ_RED_Y + 1);
    }

    private void drawSlot(GuiGraphics g, int x, int y, int borderColor) {
        g.fill(x, y, x + 18, y + 18, 0xFF1F1914);
        g.renderOutline(x, y, 18, 18, borderColor);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 8, 8, 0xFFF2D28B, false);
        g.drawString(font, Component.translatable("gui.create_more_music.speakers", menu.getLinkedSpeakerCount()),
                156, 8, 0xFFAEE2FF, false);

        // Status line inside burner panel
        String status = ClientAudioUploader.getStatusText();
        if (status.isEmpty()) {
            status = menu.hasEmptyDiskInBurner() ? "Ready to burn!" : "Insert Empty Disk";
        }
        String trimmed = font.plainSubstrByWidth(status, 92);
        g.drawString(font, trimmed, 96, 86, ClientAudioUploader.getStatusText().isEmpty() ? 0xCCCCCC : ClientAudioUploader.getStatusColor(), false);

        // Volume & time text
        String volLabel = "Vol: " + menu.getVolumePercent() + "%";
        g.drawString(font, volLabel, SLIDER_X + 4, SLIDER_Y + 2, 0xFFFFFFFF, true);

        String timeLabel = formatTime(menu.getElapsedSeconds()) + " / " + formatTime(menu.getDurationSeconds());
        g.drawString(font, menu.isPlaying() ? timeLabel : "Stopped", 12, 126, menu.isPlaying() ? 0xFFF2D28B : 0xAAAAAA, false);

        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFFD9C7A7, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        if (isHoveringSlot(FREQ_X, FREQ_BLUE_Y, mouseX, mouseY)) {
            g.renderTooltip(font, Component.translatable("gui.create_more_music.freq_blue"), mouseX, mouseY);
        } else if (isHoveringSlot(FREQ_X, FREQ_RED_Y, mouseX, mouseY)) {
            g.renderTooltip(font, Component.translatable("gui.create_more_music.freq_red"), mouseX, mouseY);
        }
    }

    private static String formatTime(int seconds) {
        int s = Math.max(0, seconds);
        return String.format("%d:%02d", s / 60, s % 60);
    }
}
