package com.createmoremusic.contraption;

import com.createmoremusic.audio.AudioChannelKey;
import com.createmoremusic.audio.AudioNetworkManager;
import com.createmoremusic.audio.AudioNodeRef;
import com.simibubi.create.api.behaviour.movement.MovementBehaviour;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Migrates linked_speaker nodes cleanly between static world positions and moving
 * Create contraption coordinates on assembly and disassembly.
 */
public class LinkedSpeakerMovementBehaviour implements MovementBehaviour {

    @Override
    public void startMoving(MovementContext context) {
        if (!(context.world instanceof ServerLevel serverLevel) || context.contraption == null || context.contraption.entity == null) {
            return;
        }
        AudioChannelKey channel = AudioChannelKey.fromBlockEntityNbt(context.blockEntityData, serverLevel.registryAccess());
        BlockPos oldWorldPos = resolveOldWorldPos(context);
        AudioNodeRef oldRef = AudioNodeRef.ofStatic(serverLevel.dimension(), oldWorldPos);
        AudioNodeRef newRef = AudioNodeRef.ofContraption(
                serverLevel.dimension(),
                context.contraption.entity.getUUID(),
                context.localPos
        );
        AudioNetworkManager.get(serverLevel).migrateSpeaker(serverLevel, oldRef, newRef, channel);
    }

    @Override
    public void stopMoving(MovementContext context) {
        if (!(context.world instanceof ServerLevel serverLevel) || context.contraption == null || context.contraption.entity == null) {
            return;
        }
        AudioChannelKey channel = AudioChannelKey.fromBlockEntityNbt(context.blockEntityData, serverLevel.registryAccess());
        AudioNodeRef oldRef = AudioNodeRef.ofContraption(
                serverLevel.dimension(),
                context.contraption.entity.getUUID(),
                context.localPos
        );
        BlockPos newWorldPos = context.position != null
                ? BlockPos.containing(context.position)
                : context.contraption.anchor.offset(context.localPos);
        AudioNodeRef newRef = AudioNodeRef.ofStatic(serverLevel.dimension(), newWorldPos);
        AudioNetworkManager.get(serverLevel).migrateSpeaker(serverLevel, oldRef, newRef, channel);
    }

    private static BlockPos resolveOldWorldPos(MovementContext context) {
        if (context.blockEntityData != null && context.blockEntityData.contains("LastKnownPosition")) {
            return BlockPos.of(context.blockEntityData.getLong("LastKnownPosition"));
        }
        if (context.contraption.anchor != null) {
            return context.contraption.anchor.offset(context.localPos);
        }
        return context.localPos;
    }
}
