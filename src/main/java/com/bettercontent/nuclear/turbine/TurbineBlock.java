package com.bettercontent.nuclear.turbine;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public final class TurbineBlock extends Block implements EntityBlock {
    final TurbinePart part;

    public TurbineBlock(TurbinePart part) {
        super(Properties.copy(Blocks.IRON_BLOCK));
        this.part = part;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (part != TurbinePart.CONTROLLER || !player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof TurbinePartEntity tile) {
            Component status = tile.getMultiblockController().flatMap(TurbineController::getLastError)
                    .map(error -> error.getChatMessage())
                    .orElseGet(() -> tile.isMachineAssembled() ? tile.cycle.status() : Component.translatable("better_nuclear_engineering.turbine.incomplete"));
            player.displayClientMessage(status, true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public TurbinePartEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TurbinePartEntity(pos, state);
    }
}
