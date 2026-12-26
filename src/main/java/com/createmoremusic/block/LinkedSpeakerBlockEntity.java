package com.createmoremusic.block;

import com.createmoremusic.audio.AudioChannelKey;
import com.createmoremusic.audio.AudioNetworkManager;
import com.createmoremusic.audio.AudioNodeRef;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

public class LinkedSpeakerBlockEntity extends SmartBlockEntity {

    public AudioLinkBehaviour link;

    public LinkedSpeakerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        link = AudioLinkBehaviour.create(this, true, this::syncWithNetwork);
        behaviours.add(link);
    }

    @Override
    public void initialize() {
        super.initialize();
        syncWithNetwork();
    }

    @Override
    public void remove() {
        if (level instanceof ServerLevel serverLevel) {
            AudioNetworkManager.get(serverLevel).unregisterSpeaker(
                    serverLevel,
                    AudioNodeRef.ofStatic(serverLevel.dimension(), worldPosition)
            );
        }
        super.remove();
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        // Do not unregister on chunk unload so players elsewhere in the dimension stay synced
    }

    public void syncWithNetwork() {
        if (!(level instanceof ServerLevel serverLevel) || link == null) {
            return;
        }
        AudioNodeRef ref = AudioNodeRef.ofStatic(serverLevel.dimension(), worldPosition);
        AudioChannelKey key = link.getAudioChannelKey();
        AudioNetworkManager.get(serverLevel).registerSpeaker(serverLevel, ref, key);
        setChanged();
        sendData();
    }

    public AudioChannelKey getChannelKey() {
        return link == null ? AudioChannelKey.EMPTY : link.getAudioChannelKey();
    }
}
