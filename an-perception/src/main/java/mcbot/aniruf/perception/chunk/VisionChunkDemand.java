package mcbot.aniruf.perception.chunk;

import static mcbot.aniruf.perception.chunk.constant.ViewRayLimits.*;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.chunk.ChunkDemand;
import mcbot.aniruf.chunk.domain.ChunkView;
import mcbot.aniruf.chunk.enums.ChunkNeed;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.vision.constant.VisionLimits;
import mcbot.platform.api.world.chunk.domain.ChunkRef;
import mcbot.platform.api.world.raycast.WorldRaycastRead;
import mcbot.platform.api.world.raycast.domain.RaycastHitKind;
import mcbot.platform.api.world.raycast.domain.RaycastParam;
import mcbot.platform.api.world.raycast.domain.RaycastResult;

/** Sparse center-out probes. Never request terrain beyond the first unseen cell of a ray. */
@RequiredArgsConstructor
public final class VisionChunkDemand implements ChunkDemand {
    private static final double EPSILON = 1.0e-7;
    private final WorldRaycastRead rays;

    @InfoMethod({MethodTag.VISION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    @Override
    public List<ChunkRef> sample(@InfoParam(ParamTag.EVIDENCE) ChunkView view, Function<ChunkRef, ChunkNeed> need) {
        Set<ChunkRef> visible = new LinkedHashSet<>();
        // Up to 15 block-only rays, with fewer samples vertically than across the horizon.
        for (int offset = 0; offset <= HALF_FOV; offset += YAW_STEP) {
            probe(view, offset, 0, need, visible);
            if (offset != 0) probe(view, -offset, 0, need, visible);
            if (offset == 0 || offset == HALF_FOV / 2) {
                for (int elevation : new int[] {-PITCH_STEP, PITCH_STEP}) {
                    probe(view, offset, elevation, need, visible);
                    if (offset != 0) probe(view, -offset, elevation, need, visible);
                }
            }
        }
        return List.copyOf(visible);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    private void probe(
            @InfoParam(ParamTag.EVIDENCE) ChunkView view,
            @InfoParam(ParamTag.DELTA) int offset, int elevation, Function<ChunkRef, ChunkNeed> need,
                       @InfoParam(ParamTag.VISIBILITY) Set<ChunkRef> visible) {
        double yaw = Math.toRadians(view.getYaw() + offset);
        double pitch = Math.toRadians(view.getPitch() + elevation);
        if (Math.abs(pitch) >= Math.PI / 2) return;
        double dx = -Math.sin(yaw) * Math.cos(pitch);
        double dz = Math.cos(yaw) * Math.cos(pitch);
        // Keep a cardinal ray exactly on its axis when the eye lies on a chunk edge.
        if (Math.abs(dx) < 1.0e-12) dx = 0;
        if (Math.abs(dz) < 1.0e-12) dz = 0;
        double limit = Math.min(VisionLimits.MAX_RANGE, view.getViewDistance() * 16.0);
        VecCoords eye = view.getEye();
        String dimension = view.getBinding().dimensionKey();
        int x = (int) Math.floor(eye.x()) >> 4;
        int z = (int) Math.floor(eye.z()) >> 4;
        int sx = dx < 0 ? -1 : 1;
        int sz = dz < 0 ? -1 : 1;
        double nextX = crossing(eye.x(), x, dx);
        double nextZ = crossing(eye.z(), z, dz);
        RaycastResult hit = null;

        // Walk horizontal chunk boundaries in ray-distance order. At corners step both axes.
        // A negative ray enters the previous chunk exactly on the boundary, before floor changes.
        while (Math.min(nextX, nextZ) <= limit + EPSILON) {
            double entry = Math.min(nextX, nextZ);
            if (nextX <= entry + EPSILON) {
                x += sx;
                nextX += 16.0 / Math.abs(dx);
            }
            if (nextZ <= entry + EPSILON) {
                z += sz;
                nextZ += 16.0 / Math.abs(dz);
            }
            ChunkRef ref = new ChunkRef(dimension, x, z);
            ChunkNeed state = need.apply(ref);
            if (state == ChunkNeed.IGNORE) continue;
            if (hit == null) {
                // A fully shared corridor needs no visibility work or additional tickets.
                VecCoords direction = new VecCoords(dx, -Math.sin(pitch), dz);
                hit = rays.cast(new RaycastParam(dimension, eye, null, direction, limit,
                        true, false, false, view.getBinding().entity()));
                if (hit.kind() != RaycastHitKind.MISS) limit = Math.min(limit, hit.distance());
            }
            if (entry > limit + EPSILON) return;
            if (state == ChunkNeed.RETAIN) visible.add(ref);
            if (hit.kind() == RaycastHitKind.UNLOADED && entry + EPSILON >= limit) {
                visible.add(ref);
                return;
            }
        }
    }

    @InfoMethod({MethodTag.VISION, MethodTag.TERRAIN, MethodTag.OBSERVATION})
    private static double crossing(double origin, int chunk, @InfoParam(ParamTag.VELOCITY) double speed) {
        if (speed == 0) return Double.POSITIVE_INFINITY;
        double edge = (chunk + (speed > 0 ? 1 : 0)) * 16.0;
        return (edge - origin) / speed;
    }
}
