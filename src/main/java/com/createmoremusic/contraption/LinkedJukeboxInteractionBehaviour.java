package com.createmoremusic.contraption;

import com.createmoremusic.audio.AudioChannelKey;
import com.createmoremusic.audio.AudioNetworkManager;
import com.createmoremusic.audio.AudioNodeRef;
import com.createmoremusic.block.LinkedJukeboxBlock;
import com.createmoremusic.block.LinkedJukeboxBlockEntity;
import com.createmoremusic.component.TrackInfo;
import com.createmoremusic.registry.ModDataComponents;
import com.simibubi.create.api.behaviour.interaction.MovingInteractionBehaviour;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.apache.commons.lang3.tuple.MutablePair;

import java.util.UUID;

/**
 * Allows toggling play/pause on a linked_jukebox while it is mounted on a Create contraption.
 */
public class LinkedJukeboxInteractionBehaviour extends MovingInteractionBehaviour {

    @Override
    public boolean handlePlayerInteraction(
            Player player,
            InteractionHand activeHand,
            BlockPos localPos,
            AbstractContraptionEntity contraptionEntity
    ) {
        if (player.level().isClientSide || !(player.level() instanceof ServerLevel serverLevel)) {
            return true;
        }
        MutablePair<StructureTemplate.StructureBlockInfo, MovementContext> actor =
                contraptionEntity.getContraption().getActorAt(localPos);
        if (actor == null || actor.getRight() == null || actor.getRight().blockEntityData == null) {
            return false;
        }
        MovementContext ctx = actor.getRight();
        CompoundTag beData = ctx.blockEntityData;
        UUID jukeboxId = beData.hasUUID("JukeboxId") ? beData.getUUID("JukeboxId") : UUID.randomUUID();
        beData.putUUID("JukeboxId", jukeboxId);

        AudioNodeRef ref = AudioNodeRef.ofContraption(serverLevel.dimension(), contraptionEntity.getUUID(), localPos);
        AudioChannelKey channel = AudioChannelKey.fromBlockEntityNbt(beData, serverLevel.registryAccess());
        boolean currentlyPlaying = beData.getBoolean("Playing");
        AudioNetworkManager manager = AudioNetworkManager.get(serverLevel);

        if (currentlyPlaying) {
            beData.putBoolean("Playing", false);
            manager.stopPlayback(serverLevel, jukeboxId, ref);
            player.displayClientMessage(Component.translatable("message.create_more_music.contraption.paused"), true);
        } else {
            ItemStackHandler playlist = new ItemStackHandler(LinkedJukeboxBlockEntity.PLAYLIST_SIZE);
            if (beData.contains("Playlist")) {
                playlist.deserializeNBT(serverLevel.registryAccess(), beData.getCompound("Playlist"));
            }
            int slot = beData.getInt("CurrentSlot");
            TrackInfo info = null;
            if (slot >= 0 && slot < playlist.getSlots()) {
                ItemStack s = playlist.getStackInSlot(slot);
                info = s.get(ModDataComponents.TRACK_INFO.get());
            }
            if (info == null) {
                for (int i = 0; i < playlist.getSlots(); i++) {
                    ItemStack s = playlist.getStackInSlot(i);
                    TrackInfo candidate = s.get(ModDataComponents.TRACK_INFO.get());
                    if (candidate != null) {
                        slot = i;
                        info = candidate;
                        break;
                    }
                }
            }
            if (info == null) {
                player.displayClientMessage(Component.translatable("gui.create_more_music.stopped"), true);
                return true;
            }
            long now = System.currentTimeMillis();
            float volume = beData.contains("VolumePercent") ? beData.getInt("VolumePercent") / 100.0f : 1.0f;
            boolean loopSingle = beData.getInt("LoopMode") == LinkedJukeboxBlockEntity.LoopMode.LOOP_SINGLE.ordinal();
            beData.putBoolean("Playing", true);
            beData.putInt("CurrentSlot", slot);
            beData.putUUID("ActiveTrackId", info.trackId());
            beData.putString("ActiveTrackTitle", info.title());
            beData.putInt("ActiveDuration", info.durationSeconds());
            beData.putLong("StartEpochMs", now);
            manager.startOrUpdatePlayback(serverLevel, jukeboxId, ref, channel,
                    info.trackId(), now, info.durationSeconds(), volume, loopSingle);
            player.displayClientMessage(Component.translatable("message.create_more_music.contraption.playing", info.title()), true);
        }

        StructureTemplate.StructureBlockInfo info = actor.getLeft();
        if (info.state().hasProperty(LinkedJukeboxBlock.PLAYING)) {
            StructureTemplate.StructureBlockInfo updated = new StructureTemplate.StructureBlockInfo(
                    info.pos(),
                    info.state().setValue(LinkedJukeboxBlock.PLAYING, beData.getBoolean("Playing")),
                    beData
            );
            setContraptionBlockData(contraptionEntity, localPos, updated);
        }
        return true;
    }
}
