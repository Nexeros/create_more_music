package com.createmoremusic.block;

import com.createmoremusic.audio.AudioChannelKey;
import com.createmoremusic.audio.AudioNetworkManager;
import com.createmoremusic.audio.AudioNodeRef;
import com.createmoremusic.component.TrackInfo;
import com.createmoremusic.menu.LinkedJukeboxMenu;
import com.createmoremusic.registry.ModDataComponents;
import com.createmoremusic.registry.ModItems;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

public class LinkedJukeboxBlockEntity extends SmartBlockEntity implements MenuProvider {

    public static final int PLAYLIST_SIZE = 16;
    private static final Random RANDOM = new Random();

    public enum OrderMode {
        SEQUENTIAL,
        SHUFFLE;

        public OrderMode next() {
            return this == SEQUENTIAL ? SHUFFLE : SEQUENTIAL;
        }

        public static OrderMode byOrdinal(int ord) {
            OrderMode[] vals = values();
            return ord >= 0 && ord < vals.length ? vals[ord] : SEQUENTIAL;
        }
    }

    public enum LoopMode {
        OFF,
        LOOP_PLAYLIST,
        LOOP_SINGLE;

        public LoopMode next() {
            return switch (this) {
                case OFF -> LOOP_PLAYLIST;
                case LOOP_PLAYLIST -> LOOP_SINGLE;
                case LOOP_SINGLE -> OFF;
            };
        }

        public static LoopMode byOrdinal(int ord) {
            LoopMode[] vals = values();
            return ord >= 0 && ord < vals.length ? vals[ord] : OFF;
        }
    }

    public enum ControlAction {
        TOGGLE_PLAY,
        PREV,
        NEXT,
        CYCLE_ORDER,
        CYCLE_LOOP,
        SET_VOLUME,
        PLAY_SLOT;

        public static ControlAction byOrdinal(int ord) {
            ControlAction[] vals = values();
            return ord >= 0 && ord < vals.length ? vals[ord] : TOGGLE_PLAY;
        }
    }

    public AudioLinkBehaviour link;

    private UUID jukeboxId = UUID.randomUUID();
    private boolean playing = false;
    private int currentSlot = 0;
    private OrderMode orderMode = OrderMode.SEQUENTIAL;
    private LoopMode loopMode = LoopMode.LOOP_PLAYLIST;
    private int volumePercent = 100;
    private boolean lastRedstonePowered = false;

    @Nullable
    private UUID activeTrackId = null;
    private String activeTrackTitle = "";
    private int activeDurationSeconds = 0;
    private long startEpochMs = 0L;

    public final ItemStackHandler playlist = new ItemStackHandler(PLAYLIST_SIZE) {
        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return stack.is(ModItems.PRESSED_DISK.get()) && stack.has(ModDataComponents.TRACK_INFO.get());
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        protected void onContentsChanged(int slot) {
            onPlaylistSlotChanged(slot);
        }
    };

    public final ItemStackHandler burnerSlot = new ItemStackHandler(1) {
        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return stack.is(ModItems.EMPTY_DISK.get()) || stack.is(ModItems.UNPRESSED_DISK.get());
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            sendData();
        }
    };

    private final IItemHandler combinedHandler = new CombinedInvWrapper(playlist, burnerSlot);

    public LinkedJukeboxBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        link = AudioLinkBehaviour.create(this, false, this::onFrequencyChanged);
        behaviours.add(link);
    }

    public IItemHandler getItemHandler() {
        return combinedHandler;
    }

    public UUID getJukeboxId() {
        return jukeboxId;
    }

    public AudioNodeRef getNodeRef() {
        return AudioNodeRef.ofStatic(level.dimension(), worldPosition);
    }

    public AudioChannelKey getChannelKey() {
        return link == null ? AudioChannelKey.EMPTY : link.getAudioChannelKey();
    }

    public boolean isPlaying() {
        return playing;
    }

    public int getCurrentSlot() {
        return currentSlot;
    }

    public OrderMode getOrderMode() {
        return orderMode;
    }

    public LoopMode getLoopMode() {
        return loopMode;
    }

    public int getVolumePercent() {
        return volumePercent;
    }

    public String getActiveTrackTitle() {
        return activeTrackTitle;
    }

    public int getActiveDurationSeconds() {
        return activeDurationSeconds;
    }

    public int getElapsedSeconds() {
        if (!playing || startEpochMs <= 0L) {
            return 0;
        }
        long elapsedMs = Math.max(0L, System.currentTimeMillis() - startEpochMs);
        int secs = (int) (elapsedMs / 1000L);
        if (activeDurationSeconds > 0 && loopMode == LoopMode.LOOP_SINGLE) {
            secs = secs % activeDurationSeconds;
        }
        return secs;
    }

    public int getLinkedSpeakerCount() {
        if (level instanceof ServerLevel serverLevel) {
            return AudioNetworkManager.get(serverLevel).countSpeakersForChannel(getChannelKey());
        }
        return 0;
    }

    public int getComparatorOutput() {
        if (!playing) {
            return 0;
        }
        return Math.min(15, Math.max(1, currentSlot + 1));
    }

    @Override
    public void initialize() {
        super.initialize();
        if (level instanceof ServerLevel serverLevel && playing && activeTrackId != null) {
            // Re-sync with network after chunk load or contraption disassembly
            AudioNetworkManager manager = AudioNetworkManager.get(serverLevel);
            AudioNodeRef ref = getNodeRef();
            if (manager.getSessionByJukeboxId(jukeboxId) != null) {
                manager.migrateJukebox(serverLevel, jukeboxId, null, ref, getChannelKey());
            } else {
                broadcastCurrentPlayback(serverLevel);
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!playing || activeDurationSeconds <= 0) {
            return;
        }
        long elapsedMs = System.currentTimeMillis() - startEpochMs;
        if (elapsedMs >= activeDurationSeconds * 1000L) {
            advanceTrack(serverLevel, true, false);
        }
    }

    public void onRedstoneSignalChanged(boolean powered) {
        if (powered && !lastRedstonePowered) {
            togglePlay();
        }
        lastRedstonePowered = powered;
        setChanged();
    }

    public void onFrequencyChanged() {
        if (level instanceof ServerLevel serverLevel) {
            AudioNetworkManager.get(serverLevel).updateJukeboxChannel(
                    serverLevel, jukeboxId, getNodeRef(), getChannelKey()
            );
        }
        setChanged();
        sendData();
    }

    private void onPlaylistSlotChanged(int slot) {
        if (level instanceof ServerLevel serverLevel && playing && slot == currentSlot) {
            ItemStack s = playlist.getStackInSlot(slot);
            TrackInfo info = s.get(ModDataComponents.TRACK_INFO.get());
            if (info == null || !info.trackId().equals(activeTrackId)) {
                stop();
            }
        }
        setChanged();
        sendData();
    }

    public void setFrequencyFromGui(boolean firstSlot, ItemStack stack) {
        if (link == null) {
            return;
        }
        ItemStack copy = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
        link.setFrequency(firstSlot, copy);
        onFrequencyChanged();
    }

    public void handleControl(ControlAction action, int intArg) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        switch (action) {
            case TOGGLE_PLAY -> togglePlay();
            case PREV -> previousTrack(serverLevel);
            case NEXT -> advanceTrack(serverLevel, false, true);
            case CYCLE_ORDER -> {
                orderMode = orderMode.next();
                setChanged();
                sendData();
            }
            case CYCLE_LOOP -> {
                loopMode = loopMode.next();
                AudioNetworkManager.get(serverLevel).updateJukeboxVolumeAndLoop(
                        serverLevel, getNodeRef(), volumePercent / 100.0f, loopMode == LoopMode.LOOP_SINGLE
                );
                setChanged();
                sendData();
            }
            case SET_VOLUME -> {
                volumePercent = Math.max(0, Math.min(100, intArg));
                AudioNetworkManager.get(serverLevel).updateJukeboxVolumeAndLoop(
                        serverLevel, getNodeRef(), volumePercent / 100.0f, loopMode == LoopMode.LOOP_SINGLE
                );
                setChanged();
                sendData();
            }
            case PLAY_SLOT -> {
                if (intArg >= 0 && intArg < PLAYLIST_SIZE) {
                    playSlot(serverLevel, intArg);
                }
            }
        }
    }

    public void togglePlay() {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (playing) {
            stop();
        } else {
            if (!playSlot(serverLevel, currentSlot)) {
                List<Integer> occupied = getOccupiedSlots();
                if (!occupied.isEmpty()) {
                    playSlot(serverLevel, occupied.get(0));
                }
            }
        }
    }

    public boolean playSlot(ServerLevel serverLevel, int slot) {
        if (slot < 0 || slot >= PLAYLIST_SIZE) {
            return false;
        }
        ItemStack stack = playlist.getStackInSlot(slot);
        TrackInfo info = stack.get(ModDataComponents.TRACK_INFO.get());
        if (info == null) {
            return false;
        }
        currentSlot = slot;
        activeTrackId = info.trackId();
        activeTrackTitle = info.title();
        activeDurationSeconds = info.durationSeconds();
        startEpochMs = System.currentTimeMillis();
        playing = true;
        updatePlayingBlockState(true);
        broadcastCurrentPlayback(serverLevel);
        setChanged();
        sendData();
        level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        return true;
    }

    public void stop() {
        playing = false;
        updatePlayingBlockState(false);
        if (level instanceof ServerLevel serverLevel) {
            AudioNetworkManager.get(serverLevel).stopPlayback(serverLevel, jukeboxId, getNodeRef());
            level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        }
        setChanged();
        sendData();
    }

    private void previousTrack(ServerLevel serverLevel) {
        List<Integer> occupied = getOccupiedSlots();
        if (occupied.isEmpty()) {
            stop();
            return;
        }
        int idx = occupied.indexOf(currentSlot);
        int prevSlot = idx <= 0 ? occupied.get(occupied.size() - 1) : occupied.get(idx - 1);
        playSlot(serverLevel, prevSlot);
    }

    private void advanceTrack(ServerLevel serverLevel, boolean naturalEnd, boolean manualSkip) {
        if (naturalEnd && loopMode == LoopMode.LOOP_SINGLE && activeTrackId != null) {
            startEpochMs = System.currentTimeMillis();
            broadcastCurrentPlayback(serverLevel);
            setChanged();
            sendData();
            return;
        }
        List<Integer> occupied = getOccupiedSlots();
        if (occupied.isEmpty()) {
            stop();
            return;
        }
        int nextSlot;
        if (orderMode == OrderMode.SHUFFLE && occupied.size() > 1) {
            int currentIdx = occupied.indexOf(currentSlot);
            int pick = RANDOM.nextInt(occupied.size() - 1);
            if (currentIdx >= 0 && pick >= currentIdx) {
                pick++;
            }
            nextSlot = occupied.get(pick);
        } else {
            int idx = occupied.indexOf(currentSlot);
            if (idx < 0 || idx + 1 >= occupied.size()) {
                if (manualSkip || loopMode == LoopMode.LOOP_PLAYLIST || loopMode == LoopMode.LOOP_SINGLE) {
                    nextSlot = occupied.get(0);
                } else {
                    stop();
                    return;
                }
            } else {
                nextSlot = occupied.get(idx + 1);
            }
        }
        playSlot(serverLevel, nextSlot);
    }

    private List<Integer> getOccupiedSlots() {
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < PLAYLIST_SIZE; i++) {
            ItemStack s = playlist.getStackInSlot(i);
            if (!s.isEmpty() && s.has(ModDataComponents.TRACK_INFO.get())) {
                slots.add(i);
            }
        }
        return slots;
    }

    private void broadcastCurrentPlayback(ServerLevel serverLevel) {
        if (activeTrackId == null) {
            return;
        }
        AudioNetworkManager.get(serverLevel).startOrUpdatePlayback(
                serverLevel,
                jukeboxId,
                getNodeRef(),
                getChannelKey(),
                activeTrackId,
                startEpochMs,
                activeDurationSeconds,
                volumePercent / 100.0f,
                loopMode == LoopMode.LOOP_SINGLE
        );
    }

    private void updatePlayingBlockState(boolean isPlaying) {
        if (level == null) {
            return;
        }
        BlockState state = getBlockState();
        if (state.getBlock() instanceof LinkedJukeboxBlock && state.getValue(LinkedJukeboxBlock.PLAYING) != isPlaying) {
            level.setBlock(worldPosition, state.setValue(LinkedJukeboxBlock.PLAYING, isPlaying), 3);
        }
    }

    /**
     * Called when the player finishes uploading a burned track.
     * Replaces an empty_disk in the burner slot with an unpressed_disk holding TrackInfo.
     */
    public boolean completeBurn(TrackInfo info) {
        ItemStack current = burnerSlot.getStackInSlot(0);
        if (!current.is(ModItems.EMPTY_DISK.get())) {
            return false;
        }
        ItemStack unpressed = new ItemStack(ModItems.UNPRESSED_DISK.get(), 1);
        unpressed.set(ModDataComponents.TRACK_INFO.get(), info);
        burnerSlot.setStackInSlot(0, unpressed);
        setChanged();
        sendData();
        return true;
    }

    public boolean hasEmptyDiskInBurner() {
        return burnerSlot.getStackInSlot(0).is(ModItems.EMPTY_DISK.get());
    }

    public void onBlockBroken() {
        if (level != null && !level.isClientSide) {
            for (int i = 0; i < playlist.getSlots(); i++) {
                ItemStack s = playlist.getStackInSlot(i);
                if (!s.isEmpty()) {
                    Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, s);
                }
            }
            ItemStack burner = burnerSlot.getStackInSlot(0);
            if (!burner.isEmpty()) {
                Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, burner);
            }
        }
    }

    @Override
    public void remove() {
        if (level instanceof ServerLevel serverLevel) {
            // Grace period allows contraption assembly (which removes blocks before calling startMoving)
            // to migrate the active session seamlessly without cutting audio.
            AudioNetworkManager.get(serverLevel).scheduleStopPlayback(serverLevel, jukeboxId, getNodeRef());
        }
        super.remove();
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putUUID("JukeboxId", jukeboxId);
        tag.putLong("LastKnownPosition", worldPosition.asLong());
        tag.put("Playlist", playlist.serializeNBT(registries));
        tag.put("Burner", burnerSlot.serializeNBT(registries));
        tag.putBoolean("Playing", playing);
        tag.putInt("CurrentSlot", currentSlot);
        tag.putInt("OrderMode", orderMode.ordinal());
        tag.putInt("LoopMode", loopMode.ordinal());
        tag.putInt("VolumePercent", volumePercent);
        tag.putBoolean("LastRedstonePowered", lastRedstonePowered);
        if (activeTrackId != null) {
            tag.putUUID("ActiveTrackId", activeTrackId);
        }
        tag.putString("ActiveTrackTitle", activeTrackTitle);
        tag.putInt("ActiveDuration", activeDurationSeconds);
        tag.putLong("StartEpochMs", startEpochMs);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.hasUUID("JukeboxId")) {
            jukeboxId = tag.getUUID("JukeboxId");
        }
        if (tag.contains("Playlist")) {
            playlist.deserializeNBT(registries, tag.getCompound("Playlist"));
        }
        if (tag.contains("Burner")) {
            burnerSlot.deserializeNBT(registries, tag.getCompound("Burner"));
        }
        playing = tag.getBoolean("Playing");
        currentSlot = tag.getInt("CurrentSlot");
        orderMode = OrderMode.byOrdinal(tag.getInt("OrderMode"));
        loopMode = LoopMode.byOrdinal(tag.getInt("LoopMode"));
        volumePercent = tag.contains("VolumePercent") ? Math.max(0, Math.min(100, tag.getInt("VolumePercent"))) : 100;
        lastRedstonePowered = tag.getBoolean("LastRedstonePowered");
        activeTrackId = tag.hasUUID("ActiveTrackId") ? tag.getUUID("ActiveTrackId") : null;
        activeTrackTitle = tag.getString("ActiveTrackTitle");
        activeDurationSeconds = tag.getInt("ActiveDuration");
        startEpochMs = tag.getLong("StartEpochMs");
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("gui.create_more_music.linked_jukebox");
    }

    public void writeMenuData(RegistryFriendlyByteBuf buf) {
        buf.writeBlockPos(worldPosition);
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new LinkedJukeboxMenu(containerId, playerInventory, this);
    }
}
