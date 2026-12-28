package com.goodcontent.fissionreactors.plant;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionHand;

/** Empty-use admission and client-rendered messages for plant ports. */
final class PortInteraction {
    private PortInteraction() {}

    static boolean canToggle(InteractionHand hand, boolean empty) {
        return empty && hand == InteractionHand.MAIN_HAND;
    }

    static void appendFluid(MutableComponent status,int amount,Component name) {
        status.append(": "+amount+" mB ").append(name);
    }

    static void appendItem(MutableComponent status,int amount,Component name) {
        status.append(" | "+amount+" × ").append(name);
    }
}
