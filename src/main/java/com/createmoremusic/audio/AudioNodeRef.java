package com.createmoremusic.audio;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

public record AudioNodeRef(
        ResourceKey<Level> dimension,
        @Nullable UUID contraptionEntityUuid,
        BlockPos localPos
) {
    public AudioNodeRef {
        localPos = localPos.immutable();
    }

    public static AudioNodeRef ofStatic(ResourceKey<Level> dimension, BlockPos worldPos) {
        return new AudioNodeRef(dimension, null, worldPos.immutable());
    }

    public static AudioNodeRef ofContraption(ResourceKey<Level> dimension, UUID contraptionUuid, BlockPos localPos) {
        return new AudioNodeRef(dimension, contraptionUuid, localPos.immutable());
    }

    public boolean isOnContraption() {
        return contraptionEntityUuid != null;
    }

    public static final Codec<AudioNodeRef> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(AudioNodeRef::dimension),
            UUIDUtil.STRING_CODEC.optionalFieldOf("contraption_uuid").forGetter(ref -> Optional.ofNullable(ref.contraptionEntityUuid())),
            BlockPos.CODEC.fieldOf("local_pos").forGetter(AudioNodeRef::localPos)
    ).apply(instance, (dim, uuid, pos) -> new AudioNodeRef(dim, uuid.orElse(null), pos)));

    public static final StreamCodec<ByteBuf, AudioNodeRef> STREAM_CODEC = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.DIMENSION), AudioNodeRef::dimension,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), ref -> Optional.ofNullable(ref.contraptionEntityUuid()),
            BlockPos.STREAM_CODEC, AudioNodeRef::localPos,
            (dim, uuid, pos) -> new AudioNodeRef(dim, uuid.orElse(null), pos)
    );

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Dimension", dimension.location().toString());
        if (contraptionEntityUuid != null) {
            tag.putUUID("ContraptionUuid", contraptionEntityUuid);
        }
        tag.putLong("LocalPos", localPos.asLong());
        return tag;
    }

    public static AudioNodeRef load(CompoundTag tag) {
        ResourceLocation dimId = ResourceLocation.parse(tag.getString("Dimension"));
        ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION, dimId);
        UUID contraptionUuid = tag.hasUUID("ContraptionUuid") ? tag.getUUID("ContraptionUuid") : null;
        BlockPos pos = BlockPos.of(tag.getLong("LocalPos"));
        return new AudioNodeRef(dim, contraptionUuid, pos);
    }
}
