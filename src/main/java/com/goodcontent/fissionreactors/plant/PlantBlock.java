package com.goodcontent.fissionreactors.plant;

import com.goodcontent.fissionreactors.Catalog;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.items.wrapper.InvWrapper;
import java.util.List;

public final class PlantBlock extends Block implements EntityBlock {
    public final String name;
    final Catalog.Part part;

    public PlantBlock(String name, Catalog.Part part) {
        super(part.role().equals("glass") ? Properties.copy(Blocks.GLASS).noOcclusion() : Properties.copy(Blocks.IRON_BLOCK));
        this.name=name;
        this.part=part;
    }

    @Override public PlantEntity newBlockEntity(BlockPos pos, BlockState state) { return new PlantEntity(pos,state); }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        ItemStack held=player.getItemInHand(hand);
        if (!held.isEmpty()) {
            // Use Forge's ordinary held-container transfer for a stranded inlet without exposing
            // an extract capability to pipes or adding a destructive tank-clear operation.
            if (!part.role().equals("inlet") || !FluidUtil.getFluidHandler(held).isPresent()) return InteractionResult.PASS;
            if (level.isClientSide) return InteractionResult.SUCCESS;
            if (!(level.getBlockEntity(pos) instanceof PlantEntity tile) || !tile.online()
                || tile.getOutwardDirection().orElse(null)!=hit.getDirection() || tile.tank.isEmpty()
                || player.getAbilities().instabuild) return InteractionResult.PASS;
            var recovery=FluidUtil.tryFillContainerAndStow(held,tile.tank,new InvWrapper(player.getInventory()),Integer.MAX_VALUE,player,true);
            if (!recovery.isSuccess()) return InteractionResult.PASS;
            player.setItemInHand(hand,recovery.getResult());
            return InteractionResult.CONSUME;
        }
        // An unrelated main-hand item returning PASS must not let vanilla's offhand
        // retry flip a port and invalidate connected automation.
        if (!PortInteraction.canToggle(hand, held.isEmpty())) return InteractionResult.PASS;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PlantEntity tile) {
            if (tile.switchable()) tile.toggle();
            player.displayClientMessage(tile.status(),true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, net.minecraft.world.level.BlockGetter level, List<Component> lines, TooltipFlag flag) {
        var rule=Catalog.DATA.cooling().get(name);
        // The layout parser uses the original material names; localize only the hint.
        if (rule!=null) lines.add(Component.literal(rule.rate()+" H/t: ")
                .append(Component.translatableWithFallback(getDescriptionId()+".rule",rule.rule())));
        if (part.role().equals("source")) lines.add(Component.literal("Power to prime inward. Removing power does not shut down the reactor."));
        if (part.role().equals("control")) lines.add(Component.literal(part.exchanger()?"Run tubes between opposed ports. Redstone pauses flow.":"Redstone trips reactor. Keep cooling after shutdown."));
        if (part.role().endsWith("_port") || part.role().equals("vent") || part.role().equals("emergency"))
            lines.add(Component.literal("Empty hand: toggle input / output"));
        if (part.role().equals("inlet")) lines.add(Component.literal("Use a compatible fluid container on the outside face to recover inlet contents."));
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof PlantEntity tile && tile.items!=null) {
            for(int i=0;i<tile.items.getSlots();i++) Containers.dropItemStack(level,pos.getX(),pos.getY(),pos.getZ(),tile.items.getStackInSlot(i));
        }
        super.onRemove(state,level,pos,next,moving);
    }
}
