package dev.echoofthedeep.deep;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.Optional;

/** Where a revealed Dissolution flyer lands: straight down onto the first solid block, or into the first water or lava. */
public final class DissolvedLanding {
    private DissolvedLanding() {
    }

    /**
     * Where {@code entity} lands: its whole hitbox is moved straight down until it rests on a block, so a flyer beside a
     * step lands on the step, not in it; water or lava under its centre above that stops it first. Empty over the void.
     */
    public static Optional<Vec3> find(Entity entity) {
        Level level = entity.level();
        Vec3 from = entity.position();
        double drop = level.getMinBuildHeight() - from.y;
        Vec3 moved = Entity.collideBoundingBox(entity, new Vec3(0, drop, 0), entity.getBoundingBox(), level, List.of());
        if (moved.y <= drop + 1e-7) {
            return Optional.empty();
        }
        double groundY = from.y + moved.y;
        Optional<Vec3> column = find(level, from);
        if (column.isPresent() && column.get().y > groundY) {
            return column; // water or lava above the ground
        }
        return Optional.of(new Vec3(from.x, groundY, from.z));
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
