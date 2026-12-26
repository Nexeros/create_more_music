package com.createmoremusic.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.renderer.SmartBlockEntityRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Samples exterior light in front of the block's FACING face so items/blocks
 * rendered inside the recessed Blue/Red frequency slots are never darkened by
 * interior ambient occlusion or self-shadowing.
 */
public class AudioLinkBlockEntityRenderer<T extends SmartBlockEntity> extends SmartBlockEntityRenderer<T> {

    public AudioLinkBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(
            T blockEntity,
            float partialTicks,
            PoseStack ms,
            MultiBufferSource buffer,
            int light,
            int overlay
    ) {
        int slotLight = light;
        if (blockEntity.getLevel() != null) {
            BlockState state = blockEntity.getBlockState();
            Direction facing = Direction.NORTH;
            if (state.hasProperty(BlockStateProperties.FACING)) {
                facing = state.getValue(BlockStateProperties.FACING);
            } else if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            }
            slotLight = LevelRenderer.getLightColor(blockEntity.getLevel(), blockEntity.getBlockPos().relative(facing));
        }
        super.renderSafe(blockEntity, partialTicks, ms, buffer, slotLight, overlay);
    }
}
