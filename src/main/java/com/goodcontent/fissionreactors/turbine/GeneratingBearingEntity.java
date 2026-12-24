package com.goodcontent.fissionreactors.turbine;

import com.goodcontent.fissionreactors.NuclearContent;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import com.simibubi.create.infrastructure.config.AllConfigs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

import static com.simibubi.create.content.kinetics.base.DirectionalKineticBlock.FACING;

public final class GeneratingBearingEntity extends GeneratingKineticBlockEntity {
    private float generated;
    private double total;
    private int samples;
    private long lastSample = Long.MIN_VALUE;
    private boolean firstTick = true;

    public GeneratingBearingEntity(BlockPos position, BlockState state) {
        super(NuclearContent.COUPLING_ENTITY.get(), position, state);
    }

    boolean faces(Direction outward) {
        return getBlockState().getValue(FACING) == outward;
    }

    // Keep Create's speed getter side-effect free: it may be queried many times per tick.
    void sample(double rpm) {
        lastSample = level.getGameTime();
        total += rpm;
        if (++samples == 20 || rpm == 0) {
            float speed = rpm == 0 ? 0 : (float) Math.min(total / samples, AllConfigs.server().kinetics.maxRotationSpeed.get());
            publish(convertToDirection(speed, getBlockState().getValue(FACING)));
        }
    }

    private void publish(float speed) {
        total = 0;
        samples = 0;
        if (generated != speed || firstTick) {
            generated = speed;
            firstTick = false;
            updateGeneratedRotation();
        }
    }

    @Override
    public void tick() {
        super.tick();
        // A broken or unloaded rotor stops sampling. Never let a saved Create network drive itself.
        if (!level.isClientSide && (firstTick || lastSample < level.getGameTime() - 1)) publish(0);
    }

    @Override public float getGeneratedSpeed() { return generated; }

    @Override
    protected void write(CompoundTag tag, boolean clientPacket) {
        super.write(tag, clientPacket);
        if (clientPacket) tag.putFloat("GeneratedRPM", generated);
    }

    @Override
    protected void read(CompoundTag tag, boolean clientPacket) {
        super.read(tag, clientPacket);
        if (clientPacket) generated = tag.getFloat("GeneratedRPM");
    }
}
