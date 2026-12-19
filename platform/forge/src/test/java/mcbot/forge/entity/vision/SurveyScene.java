package mcbot.forge.entity.vision;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.block.BlockRead;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.block.domain.BlockDetailView;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.entity.EntityView;
import mcbot.platform.api.entity.vision.VisionRead;
import mcbot.platform.api.entity.vision.domain.VisionQueryParam;
import mcbot.platform.api.entity.vision.domain.VisionQueryResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;
import mcbot.platform.api.world.entities.domain.WorldEntitiesQueryResult;
import mcbot.platform.api.world.raycast.WorldRaycastRead;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastParam;
import mcbot.platform.api.world.raycast.domain.RaycastResult;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The production angular grid and the extra sight lines share a synthetic first-hit scene. */
public final class SurveyScene implements VisionRead, WorldRaycastRead, BlockRead {
    private static final List<AABB> SHAPES = List.of(
            new AABB(-32, 63, -32, 33, 64, 33), // alternating ground materials
            new AABB(7, 64, 13, 8, 70, 14),    // trunk and canopy, about 30 degrees left
            new AABB(0, 65, -5, 1, 66, -4));   // stone behind the observer
    private final Supplier<EntityView> pose;
    public final List<Integer> pages = new ArrayList<>();
    public int grids, frontRays, extraRays, closerGroundCells;

    public SurveyScene(EntityView view) {
        this(() -> view);
    }

    public SurveyScene(Supplier<EntityView> pose) {
        this.pose = pose;
    }

    @Override public boolean supportsBlockRaySlices() { return true; }

    @Override public VisionQueryResult query(VisionQueryParam param) {
        var page = param.getBlockRaySlice();
        if (page == null || page.getNextOffset() == 0) grids++;
        ForgeVisionRead.validate(param);
        var view = pose.get();
        var result = new ForgeVisionSamples(param, view.eyePosition(), view.yaw(), view.pitch(), this)
                .query(world -> new WorldEntitiesQueryResult(List.of()), Function.identity(), ref -> null, ref -> null);
        if (page != null) pages.add(page.getUsed());
        else closerGroundCells = (int) result.blockHits().stream()
                    .takeWhile(hit -> hit.getBlock().block().y() == 63).count();
        return result;
    }

    @Override public RaycastResult cast(RaycastParam ray) {
        Vec3 from = vector(ray.getFrom());
        Vec3 to;
        if (ray.getDirection() != null) {
            extraRays++;
            to = from.add(vector(ray.getDirection()).normalize().scale(ray.getMaxRange()));
        } else {
            frontRays++;
            to = vector(ray.getTo());
        }
        var hit = AABB.clip(SHAPES, from, to, BlockPos.ZERO);
        if (hit == null) return new RaycastResult(RaycastHitKind.MISS, ray.getFrom(), 0, Optional.empty(), Optional.empty());
        var point = hit.getLocation();
        var cell = BlockPos.containing(point.lerp(to, 1e-7));
        var ref = new BlockRef(ray.getDimensionKey(), new Coords(cell.getX(), cell.getY(), cell.getZ()));
        return new RaycastResult(RaycastHitKind.BLOCK, new VecCoords(point.x, point.y, point.z), from.distanceTo(point),
                Optional.of(ref), Optional.empty(), Optional.of(InteractBlockFace.valueOf(hit.getDirection().name())));
    }

    private static Vec3 vector(VecCoords point) {
        return new Vec3(point.x(), point.y(), point.z());
    }

    @Override public BlockSnapshot read(BlockRef ref) {
        var p = ref.block();
        if (p.y() == 63) return new BlockSnapshot(ref, false,
                (p.x() + p.z()) % 2 == 0 ? "minecraft:pink_petals" : "minecraft:grass_block");
        if (p.z() == -5) return new BlockSnapshot(ref, false, "minecraft:stone");
        if (p.x() != 7 || p.z() != 13) return new BlockSnapshot(ref, true, "minecraft:air");
        boolean trunk = p.y() < 68;
        var details = new BlockDetailView(trunk ? Map.of("axis", "y") : Map.of(),
                List.of(trunk ? "minecraft:logs" : "minecraft:leaves"), null, null, null, null);
        return new BlockSnapshot(ref, false, trunk ? "minecraft:cherry_log" : "minecraft:cherry_leaves",
                TerrainStatus.LOADED, details);
    }
}
