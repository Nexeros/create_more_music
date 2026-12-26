package com.createmoremusic.block;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import dev.engine_room.flywheel.lib.transform.TransformStack;
import net.createmod.catnip.math.AngleHelper;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/**
 * Side-mounted 2-slot frequency panel (blue = first/upper, red = second/lower)
 * matching Create's ValueBoxTransform.Sided orientation and hit-testing so both
 * hover boxes and frequency item icons face outward from the block's FACING face.
 */
public class AudioLinkSlot extends ValueBoxTransform.Dual {

    private final boolean directional;

    public AudioLinkSlot(boolean first, boolean directional) {
        super(first);
        this.directional = directional;
        this.scale = 0.5f;
    }

    private Direction getFacing(BlockState state) {
        if (directional && state.hasProperty(BlockStateProperties.FACING)) {
            return state.getValue(BlockStateProperties.FACING);
        }
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        }
        return Direction.NORTH;
    }

    @Override
    public Vec3 getLocalOffset(LevelAccessor level, BlockPos pos, BlockState state) {
        Direction facing = getFacing(state);
        // Matches Create's CenteredSideValueBoxTransform depth at the opening of the 0.75px recess
        Vec3 local = VecHelper.voxelSpace(8.0, isFirst() ? 11.0 : 5.0, 15.5);
        local = VecHelper.rotateCentered(local, AngleHelper.horizontalAngle(facing), Direction.Axis.Y);
        local = VecHelper.rotateCentered(local, AngleHelper.verticalAngle(facing), Direction.Axis.X);
        return local;
    }

    @Override
    public void rotate(LevelAccessor level, BlockPos pos, BlockState state, PoseStack ms) {
        Direction facing = getFacing(state);
        float yRot = AngleHelper.horizontalAngle(facing) + 180.0f;
        float xRot = facing == Direction.UP ? 90.0f : (facing == Direction.DOWN ? 270.0f : 0.0f);
        TransformStack.of(ms)
                .rotateYDegrees(yRot)
                .rotateXDegrees(xRot);
    }

    @Override
    public boolean testHit(LevelAccessor level, BlockPos pos, BlockState state, Vec3 localHit) {
        Vec3 offset = getLocalOffset(level, pos, state);
        if (offset == null) {
            return false;
        }
        return localHit.distanceTo(offset) < 0.18;
    }

    @Override
    public float getScale() {
        return 0.5f;
    }
}
