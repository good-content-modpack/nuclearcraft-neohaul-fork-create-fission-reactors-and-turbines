package com.goodcontent.fissionreactors.turbine;

import com.goodcontent.fissionreactors.NuclearContent;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** External Create coupling, placed against the outward face of a turbine rotor bearing. */
public final class GeneratingBearingBlock extends DirectionalKineticBlock implements IBE<GeneratingBearingEntity> {
    public GeneratingBearingBlock() {
        super(Properties.copy(Blocks.IRON_BLOCK));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace());
    }

    @Override
    public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) {
        return face == state.getValue(FACING);
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(FACING).getAxis();
    }

    @Override
    public Class<GeneratingBearingEntity> getBlockEntityClass() {
        return GeneratingBearingEntity.class;
    }

    @Override
    public BlockEntityType<? extends GeneratingBearingEntity> getBlockEntityType() {
        return NuclearContent.COUPLING_ENTITY.get();
    }
}
