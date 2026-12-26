package com.createmoremusic.contraption;

import com.createmoremusic.audio.AudioChannelKey;
import com.createmoremusic.audio.AudioNetworkManager;
import com.createmoremusic.audio.AudioNodeRef;
import com.createmoremusic.block.LinkedJukeboxBlock;
import com.createmoremusic.block.LinkedJukeboxBlockEntity;
import com.createmoremusic.component.TrackInfo;
import com.createmoremusic.registry.ModDataComponents;
import com.simibubi.create.api.behaviour.movement.MovementBehaviour;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Keeps linked_jukebox playback alive and advancing while mounted on a Create
 * contraption (trains, bearings, pistons, gantries) without resetting timestamps.
 */
public class LinkedJukeboxMovementBehaviour implements MovementBehaviour {

    private static final Random RANDOM = new Random();

    @Override
    public boolean mustTickWhileDisabled() {
        return true;
    }

    @Override
    public void startMoving(MovementContext context) {
        if (!(context.world instanceof ServerLevel serverLevel)
                || context.contraption == null
                || context.contraption.entity == null
                || context.blockEntityData == null) {
            return;
        }
        CompoundTag beData = context.blockEntityData;
        if (!beData.hasUUID("JukeboxId")) {
            return;
        }
        UUID jukeboxId = beData.getUUID("JukeboxId");
        AudioChannelKey channel = AudioChannelKey.fromBlockEntityNbt(beData, serverLevel.registryAccess());
        BlockPos oldWorldPos = beData.contains("LastKnownPosition")
                ? BlockPos.of(beData.getLong("LastKnownPosition"))
                : context.contraption.anchor.offset(context.localPos);

        AudioNodeRef oldRef = AudioNodeRef.ofStatic(serverLevel.dimension(), oldWorldPos);
        AudioNodeRef newRef = AudioNodeRef.ofContraption(
                serverLevel.dimension(),
                context.contraption.entity.getUUID(),
                context.localPos
        );

        AudioNetworkManager manager = AudioNetworkManager.get(serverLevel);
        if (manager.getSessionByJukeboxId(jukeboxId) != null) {
            manager.migrateJukebox(serverLevel, jukeboxId, oldRef, newRef, channel);
        } else if (beData.getBoolean("Playing") && beData.hasUUID("ActiveTrackId")) {
            manager.startOrUpdatePlayback(
                    serverLevel,
                    jukeboxId,
                    newRef,
                    channel,
                    beData.getUUID("ActiveTrackId"),
                    beData.getLong("StartEpochMs"),
                    beData.getInt("ActiveDuration"),
                    beData.getInt("VolumePercent") / 100.0f,
                    beData.getInt("LoopMode") == LinkedJukeboxBlockEntity.LoopMode.LOOP_SINGLE.ordinal()
            );
        }
    }

    @Override
    public void tick(MovementContext context) {
        if (!(context.world instanceof ServerLevel serverLevel)
                || context.contraption == null
                || context.contraption.entity == null
                || context.blockEntityData == null) {
            return;
        }
        CompoundTag beData = context.blockEntityData;
        if (!beData.getBoolean("Playing") || !beData.hasUUID("JukeboxId")) {
            return;
        }
        int durationSec = beData.getInt("ActiveDuration");
        if (durationSec <= 0) {
            return;
        }
        long startEpoch = beData.getLong("StartEpochMs");
        long now = System.currentTimeMillis();
        if (now - startEpoch < durationSec * 1000L) {
            return;
        }

        UUID jukeboxId = beData.getUUID("JukeboxId");
        AudioNodeRef ref = AudioNodeRef.ofContraption(
                serverLevel.dimension(),
                context.contraption.entity.getUUID(),
                context.localPos
        );
        AudioChannelKey channel = AudioChannelKey.fromBlockEntityNbt(beData, serverLevel.registryAccess());
        int loopModeOrd = beData.getInt("LoopMode");
        int orderModeOrd = beData.getInt("OrderMode");
        int currentSlot = beData.getInt("CurrentSlot");
        float volume = beData.contains("VolumePercent") ? beData.getInt("VolumePercent") / 100.0f : 1.0f;

        if (loopModeOrd == LinkedJukeboxBlockEntity.LoopMode.LOOP_SINGLE.ordinal() && beData.hasUUID("ActiveTrackId")) {
            beData.putLong("StartEpochMs", now);
            AudioNetworkManager.get(serverLevel).startOrUpdatePlayback(
                    serverLevel, jukeboxId, ref, channel,
                    beData.getUUID("ActiveTrackId"), now, durationSec, volume, true
            );
            return;
        }

        ItemStackHandler playlist = new ItemStackHandler(LinkedJukeboxBlockEntity.PLAYLIST_SIZE);
        if (beData.contains("Playlist")) {
            playlist.deserializeNBT(serverLevel.registryAccess(), beData.getCompound("Playlist"));
        }
        List<Integer> occupied = new ArrayList<>();
        for (int i = 0; i < playlist.getSlots(); i++) {
            ItemStack s = playlist.getStackInSlot(i);
            if (!s.isEmpty() && s.has(ModDataComponents.TRACK_INFO.get())) {
                occupied.add(i);
            }
        }
        if (occupied.isEmpty()) {
            stopInData(serverLevel, beData, jukeboxId, ref);
            return;
        }

        int nextSlot;
        if (orderModeOrd == LinkedJukeboxBlockEntity.OrderMode.SHUFFLE.ordinal()) {
            nextSlot = occupied.size() == 1 ? occupied.get(0) : occupied.get(RANDOM.nextInt(occupied.size()));
        } else {
            int idx = occupied.indexOf(currentSlot);
            if (idx < 0 || idx + 1 >= occupied.size()) {
                if (loopModeOrd == LinkedJukeboxBlockEntity.LoopMode.LOOP_PLAYLIST.ordinal()) {
                    nextSlot = occupied.get(0);
                } else {
                    stopInData(serverLevel, beData, jukeboxId, ref);
                    return;
                }
            } else {
                nextSlot = occupied.get(idx + 1);
            }
        }

        TrackInfo info = playlist.getStackInSlot(nextSlot).get(ModDataComponents.TRACK_INFO.get());
        if (info == null) {
            stopInData(serverLevel, beData, jukeboxId, ref);
            return;
        }
        beData.putInt("CurrentSlot", nextSlot);
        beData.putUUID("ActiveTrackId", info.trackId());
        beData.putString("ActiveTrackTitle", info.title());
        beData.putInt("ActiveDuration", info.durationSeconds());
        beData.putLong("StartEpochMs", now);
        AudioNetworkManager.get(serverLevel).startOrUpdatePlayback(
                serverLevel, jukeboxId, ref, channel,
                info.trackId(), now, info.durationSeconds(), volume, false
        );
    }

    private static void stopInData(ServerLevel level, CompoundTag beData, UUID jukeboxId, AudioNodeRef ref) {
        beData.putBoolean("Playing", false);
        beData.remove("ActiveTrackId");
        beData.putString("ActiveTrackTitle", "");
        beData.putInt("ActiveDuration", 0);
        AudioNetworkManager.get(level).stopPlayback(level, jukeboxId, ref);
    }

    @Override
    public void stopMoving(MovementContext context) {
        if (!(context.world instanceof ServerLevel serverLevel)
                || context.contraption == null
                || context.contraption.entity == null
                || context.blockEntityData == null) {
            return;
        }
        CompoundTag beData = context.blockEntityData;
        if (!beData.hasUUID("JukeboxId")) {
            return;
        }
        UUID jukeboxId = beData.getUUID("JukeboxId");
        AudioChannelKey channel = AudioChannelKey.fromBlockEntityNbt(beData, serverLevel.registryAccess());
        AudioNodeRef oldRef = AudioNodeRef.ofContraption(
                serverLevel.dimension(),
                context.contraption.entity.getUUID(),
                context.localPos
        );
        BlockPos newWorldPos = context.position != null
                ? BlockPos.containing(context.position)
                : context.contraption.anchor.offset(context.localPos);
        beData.putLong("LastKnownPosition", newWorldPos.asLong());
        AudioNodeRef newRef = AudioNodeRef.ofStatic(serverLevel.dimension(), newWorldPos);

        boolean playing = beData.getBoolean("Playing");
        if (context.state.hasProperty(LinkedJukeboxBlock.PLAYING)) {
            context.state = context.state.setValue(LinkedJukeboxBlock.PLAYING, playing);
        }

        AudioNetworkManager.get(serverLevel).migrateJukebox(serverLevel, jukeboxId, oldRef, newRef, channel);
    }
}
