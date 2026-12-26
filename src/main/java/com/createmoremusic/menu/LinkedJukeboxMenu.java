package com.createmoremusic.menu;

import com.createmoremusic.audio.AudioNodeRef;
import com.createmoremusic.block.LinkedJukeboxBlockEntity;
import com.createmoremusic.registry.ModBlocks;
import com.createmoremusic.registry.ModDataComponents;
import com.createmoremusic.registry.ModItems;
import com.createmoremusic.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class LinkedJukeboxMenu extends AbstractContainerMenu {

    public static final int DATA_PLAYING = 0;
    public static final int DATA_CURRENT_SLOT = 1;
    public static final int DATA_ORDER_MODE = 2;
    public static final int DATA_LOOP_MODE = 3;
    public static final int DATA_VOLUME = 4;
    public static final int DATA_SPEAKER_COUNT = 5;
    public static final int DATA_ELAPSED_SEC = 6;
    public static final int DATA_DURATION_SEC = 7;
    public static final int DATA_COUNT = 8;

    public static final int PLAYLIST_START_X = 12;
    public static final int PLAYLIST_START_Y = 24;
    public static final int BURNER_SLOT_X = 132;
    public static final int BURNER_SLOT_Y = 24;
    public static final int PLAYER_INV_X = 38;
    public static final int PLAYER_INV_Y = 148;
    public static final int HOTBAR_Y = 206;

    @Nullable
    public final LinkedJukeboxBlockEntity blockEntity;
    private final BlockPos blockPos;
    private final AudioNodeRef jukeboxRef;
    private final ContainerData data;

    // Client constructor
    public LinkedJukeboxMenu(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf buf) {
        this(containerId, playerInventory, findBlockEntity(playerInventory, buf.readBlockPos()), new SimpleContainerData(DATA_COUNT));
    }

    // Server constructor
    public LinkedJukeboxMenu(int containerId, Inventory playerInventory, LinkedJukeboxBlockEntity be) {
        this(containerId, playerInventory, be, createData(be));
    }

    private LinkedJukeboxMenu(
            int containerId,
            Inventory playerInventory,
            @Nullable LinkedJukeboxBlockEntity be,
            ContainerData data
    ) {
        super(ModMenus.LINKED_JUKEBOX.get(), containerId);
        this.blockEntity = be;
        this.blockPos = be != null ? be.getBlockPos() : BlockPos.ZERO;
        this.jukeboxRef = AudioNodeRef.ofStatic(playerInventory.player.level().dimension(), this.blockPos);
        this.data = data;

        IItemHandler playlist = be != null ? be.playlist : new ItemStackHandler(LinkedJukeboxBlockEntity.PLAYLIST_SIZE);
        IItemHandler burner = be != null ? be.burnerSlot : new ItemStackHandler(1);

        // 16 playlist slots (4x4 grid, slots 0..15)
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 4; col++) {
                int idx = row * 4 + col;
                addSlot(new SlotItemHandler(playlist, idx, PLAYLIST_START_X + col * 18, PLAYLIST_START_Y + row * 18) {
                    @Override
                    public boolean mayPlace(@NotNull ItemStack stack) {
                        return stack.is(ModItems.PRESSED_DISK.get()) && stack.has(ModDataComponents.TRACK_INFO.get());
                    }

                    @Override
                    public int getMaxStackSize() {
                        return 1;
                    }
                });
            }
        }

        // 1 burner slot (slot 16)
        addSlot(new SlotItemHandler(burner, 0, BURNER_SLOT_X, BURNER_SLOT_Y) {
            @Override
            public boolean mayPlace(@NotNull ItemStack stack) {
                return stack.is(ModItems.EMPTY_DISK.get()) || stack.is(ModItems.UNPRESSED_DISK.get());
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });

        // Player inventory (slots 17..43)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInventory, col + row * 9 + 9, PLAYER_INV_X + col * 18, PLAYER_INV_Y + row * 18));
            }
        }
        // Hotbar (slots 44..52)
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInventory, col, PLAYER_INV_X + col * 18, HOTBAR_Y));
        }

        addDataSlots(data);
    }

    @Nullable
    private static LinkedJukeboxBlockEntity findBlockEntity(Inventory inv, BlockPos pos) {
        BlockEntity be = inv.player.level().getBlockEntity(pos);
        return be instanceof LinkedJukeboxBlockEntity jbe ? jbe : null;
    }

    private static ContainerData createData(LinkedJukeboxBlockEntity be) {
        return new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case DATA_PLAYING -> be.isPlaying() ? 1 : 0;
                    case DATA_CURRENT_SLOT -> be.getCurrentSlot();
                    case DATA_ORDER_MODE -> be.getOrderMode().ordinal();
                    case DATA_LOOP_MODE -> be.getLoopMode().ordinal();
                    case DATA_VOLUME -> be.getVolumePercent();
                    case DATA_SPEAKER_COUNT -> be.getLinkedSpeakerCount();
                    case DATA_ELAPSED_SEC -> be.getElapsedSeconds();
                    case DATA_DURATION_SEC -> be.getActiveDurationSeconds();
                    default -> 0;
                };
            }

            @Override
            public void set(int index, int value) {
                // Server-authoritative via network packets
            }

            @Override
            public int getCount() {
                return DATA_COUNT;
            }
        };
    }

    public AudioNodeRef getJukeboxRef() {
        return jukeboxRef;
    }

    public BlockPos getBlockPos() {
        return blockPos;
    }

    public boolean isPlaying() {
        return data.get(DATA_PLAYING) != 0;
    }

    public int getCurrentSlot() {
        return data.get(DATA_CURRENT_SLOT);
    }

    public LinkedJukeboxBlockEntity.OrderMode getOrderMode() {
        return LinkedJukeboxBlockEntity.OrderMode.byOrdinal(data.get(DATA_ORDER_MODE));
    }

    public LinkedJukeboxBlockEntity.LoopMode getLoopMode() {
        return LinkedJukeboxBlockEntity.LoopMode.byOrdinal(data.get(DATA_LOOP_MODE));
    }

    public int getVolumePercent() {
        return data.get(DATA_VOLUME);
    }

    public int getLinkedSpeakerCount() {
        return data.get(DATA_SPEAKER_COUNT);
    }

    public int getElapsedSeconds() {
        return data.get(DATA_ELAPSED_SEC);
    }

    public int getDurationSeconds() {
        return data.get(DATA_DURATION_SEC);
    }

    public boolean hasEmptyDiskInBurner() {
        return getSlot(16).getItem().is(ModItems.EMPTY_DISK.get());
    }

    public ItemStack getFirstFrequencyStack() {
        if (blockEntity != null && blockEntity.link != null) {
            return blockEntity.link.getFirstStack();
        }
        return ItemStack.EMPTY;
    }

    public ItemStack getSecondFrequencyStack() {
        if (blockEntity != null && blockEntity.link != null) {
            return blockEntity.link.getSecondStack();
        }
        return ItemStack.EMPTY;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack result = ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (slot != null && slot.hasItem()) {
            ItemStack stack = slot.getItem();
            result = stack.copy();
            if (index < 17) {
                if (!moveItemStackTo(stack, 17, 53, true)) {
                    return ItemStack.EMPTY;
                }
            } else {
                if (stack.is(ModItems.PRESSED_DISK.get()) && stack.has(ModDataComponents.TRACK_INFO.get())) {
                    if (!moveItemStackTo(stack, 0, 16, false)) {
                        return ItemStack.EMPTY;
                    }
                } else if (stack.is(ModItems.EMPTY_DISK.get()) || stack.is(ModItems.UNPRESSED_DISK.get())) {
                    if (!moveItemStackTo(stack, 16, 17, false)) {
                        return ItemStack.EMPTY;
                    }
                } else {
                    return ItemStack.EMPTY;
                }
            }

            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
        }
        return result;
    }

    @Override
    public boolean stillValid(Player player) {
        if (blockEntity == null || blockEntity.getLevel() == null) {
            return false;
        }
        return stillValid(ContainerLevelAccess.create(blockEntity.getLevel(), blockPos), player, ModBlocks.LINKED_JUKEBOX.get());
    }
}
