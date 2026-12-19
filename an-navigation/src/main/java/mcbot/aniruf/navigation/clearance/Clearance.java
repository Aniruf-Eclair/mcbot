package mcbot.aniruf.navigation.clearance;

import static mcbot.aniruf.navigation.constant.NavigationLimits.EPSILON;
import static mcbot.aniruf.navigation.traversal.enums.Obstruction.*;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;

/**
 * Per-search workspace. A moving body intersects a box iff its centre segment enters
 * the box expanded by the body's half extents. Touching a face alone is legal.
 */
public final class Clearance {
    @InfoParam(ParamTag.EVIDENCE)
    private final TerrainSnapshot terrain;
    @InfoParam(ParamTag.POSITION)
    private final double halfX;
    @InfoParam(ParamTag.POSITION)
    private final double halfZ;
    @InfoParam(ParamTag.DISTANCE)
    private final double height;
    private final HorizontalSegment segment = new HorizontalSegment();

    public Clearance(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain) {
        this(terrain, terrain.getBody());
    }

    /** Supports a full placement cell or conservative jump envelope using the same collision rules. */
    public Clearance(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain, @InfoParam(ParamTag.SUBJECT) Box3d body) {
        this.terrain = terrain;
        halfX = (body.maxX() - body.minX()) / 2;
        halfZ = (body.maxZ() - body.minZ()) / 2;
        height = body.maxY() - body.minY();
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public Obstruction stand(@InfoParam(ParamTag.POSITION) Vec3d feet) {
        return test(feet, feet, true, false);
    }

    /** Exact for vertical lifts/drops and horizontal translations. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public Obstruction sweep(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d from,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3d to) {
        return test(from, to, false, false);
    }

    /** Same-height walking also needs a continuous union of support intervals. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public Obstruction walk(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d from,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3d to) {
        if (terrain.getBounds().isRequireWalkEnvelope()) {
            // Keep diagonal steps local after a failed prediction so steering can realign at each cell.
            double dx = Math.abs(to.x() - from.x()), dz = Math.abs(to.z() - from.z());
            if (dx > EPSILON && dz > EPSILON && Math.max(dx, dz) > 1 + EPSILON) return UNSUPPORTED;
            // The first centre may already be within handoff distance. A diagonal leaving that
            // cell must also work from the observed stop, including any residual offset.
            var start = terrain.getSampling().getStart();
            if (dx > EPSILON && dz > EPSILON && !start.equals(from) && start.y() == from.y()
                    && Math.floor(start.x()) == Math.floor(from.x()) && Math.floor(start.z()) == Math.floor(from.z())) {
                var approach = test(start, to, true, true);
                if (approach != null) return approach;
            }
        }
        return test(from, to, true, true);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private Obstruction test(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d from,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3d to,
            @InfoParam(ParamTag.CONSTRAINT) boolean support, @InfoParam(ParamTag.CONSTRAINT) boolean walk) {
        double x0 = Math.min(from.x(), to.x()) - halfX;
        double x1 = Math.max(from.x(), to.x()) + halfX;
        double z0 = Math.min(from.z(), to.z()) - halfZ;
        double z1 = Math.max(from.z(), to.z()) + halfZ;
        double bottom = Math.min(from.y(), to.y());
        double top = Math.max(from.y(), to.y()) + height;
        Box3d border = terrain.getBorder();
        if (border == null) return UNKNOWN;
        if (x0 < border.minX() || z0 < border.minZ() || bottom < border.minY()
                || x1 > border.maxX() || z1 > border.maxZ() || top > border.maxY()) return OUTSIDE;

        int side = terrain.getSide();
        int minX = terrain.getMin().x();
        int minZ = terrain.getMin().z();
        // A non-centred landing can put part of its footprint inside the outer halo.
        if (x0 < minX + 1 || z0 < minZ + 1 || x1 > minX + side - 1 || z1 > minZ + side - 1) return UNKNOWN;
        int left = Math.max(0, (int) Math.floor(x0) - minX - 1);
        int right = Math.min(side - 1, (int) Math.ceil(x1) - minX);
        int near = Math.max(0, (int) Math.floor(z0) - minZ - 1);
        int far = Math.min(side - 1, (int) Math.ceil(z1) - minZ);
        boolean unknown = false;
        boolean origin = false;
        segment.reset(from, to);
        for (int z = near; z <= far; z++) {
            for (int x = left; x <= right; x++) {
                var column = terrain.getColumns().get(z * side + x);
                // A missing neighbour may have a shape protruding into a loaded block.
                for (var box : column.getUnknown()) {
                    if (box.maxY() + 1 >= bottom && box.minY() - 1 < top
                            && segment.clips(box, halfX + 1, halfZ + 1)) unknown = true;
                }
                for (var box : column.getHazards()) {
                    if (box.maxY() >= bottom && box.minY() < top && segment.clips(box, halfX, halfZ)) return HAZARD;
                }
                var solids = column.getSolids();
                for (int i = 0; i < solids.size(); i++) {
                    Box3d box = solids.get(i);
                    if (box.maxY() < bottom - EPSILON || box.minY() >= top - EPSILON) continue;
                    if (box.maxY() > bottom + EPSILON) {
                        if (segment.clips(box, halfX, halfZ)) return BLOCK_CLEARANCE;
                    } else if (walk) {
                        segment.support(box);
                    } else if (support && !origin) {
                        origin = segment.clips(box, halfX, halfZ);
                    }
                }
            }
        }
        if (unknown) return UNKNOWN;
        if (walk) return segment.firstGap() == null ? null : UNSUPPORTED;
        return support && !origin ? UNSUPPORTED : null;
    }
}
