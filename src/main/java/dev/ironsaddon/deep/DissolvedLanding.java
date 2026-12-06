package dev.ironsaddon.deep;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Optional;

/** Where a revealed Dissolution flyer lands: straight down onto the first solid block, or into the first water or lava. */
public final class DissolvedLanding {
    private DissolvedLanding() {
    }

    /**
     * Scans down from {@code from} to the world bottom: the top of the first block with collision, or the bottom of the
     * topmost water or lava block, whichever comes first. Empty over the void.
     */
    public static Optional<Vec3> find(Level level, Vec3 from) {
        BlockPos.MutableBlockPos pos = BlockPos.containing(from).mutable();
        for (; pos.getY() >= level.getMinBuildHeight(); pos.move(Direction.DOWN)) {
            BlockState state = level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (!shape.isEmpty()) {
                return Optional.of(new Vec3(from.x, pos.getY() + shape.max(Direction.Axis.Y), from.z));
            }
            FluidState fluid = state.getFluidState();
            if (fluid.is(FluidTags.WATER) || fluid.is(FluidTags.LAVA)) {
                return Optional.of(new Vec3(from.x, pos.getY(), from.z));
            }
        }
        return Optional.empty();
    }
}
