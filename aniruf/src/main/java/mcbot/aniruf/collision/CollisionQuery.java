package mcbot.aniruf.collision;

import java.util.List;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.collision.domain.CollisionParam;
import mcbot.aniruf.collision.domain.CollisionResult;
import mcbot.aniruf.exception.AnirufException;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.platform.api.world.collision.WorldCollisionRead;
import mcbot.platform.api.world.collision.domain.CollisionQueryParam;
import mcbot.platform.api.world.collision.domain.CollisionQueryResult;
import mcbot.platform.api.world.terrain.TerrainVolumes;

@RequiredArgsConstructor
public final class CollisionQuery implements AnirufQuery<CollisionParam, CollisionResult> {
    private final PostureQuery posture;
    private final WorldCollisionRead collisions;

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<CollisionResult> prepare(@InfoParam(ParamTag.GOAL) CollisionParam param) {
        return frame -> QueryStep.ready(read(frame, param));
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    public CollisionResult read(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.GOAL) CollisionParam param) {
        double depth = AnirufException.required(param.getSupportDepth(), "supportDepth");
        if (!Double.isFinite(depth) || depth < 0) throw AnirufException.invalidArgument("Invalid support depth");
        var box = position(posture.geometry(frame).getBounds(), param.getFeet());
        int cells = TerrainVolumes.collisionScanCells(box, depth);
        if (cells == 0) throw AnirufException.invalidArgument("Invalid or oversized collision scan");
        var hit = frame.read(CollisionQueryResult.class, List.of(collisions, box, depth), cells, () -> {
            var probe = new CollisionQueryParam(frame.self().dimensionKey(), box);
            probe.setActor(frame.self().entity());
            probe.setSupportDepth(depth);
            return collisions.query(probe);
        });
        return new CollisionResult(frame.tick(), box, hit.getStatus(), hit.getBlockCollision(),
                hit.getEntityCollision(), hit.getSupports() == null ? null : List.copyOf(hit.getSupports()));
    }

    @InfoMethod({MethodTag.TERRAIN, MethodTag.OBSERVATION})
    private static Box3d position(@InfoParam(ParamTag.AREA) Box3d box, @InfoParam(ParamTag.POSITION) VecCoords feet) {
        if (feet == null) return box;
        if (!Double.isFinite(feet.x()) || !Double.isFinite(feet.y()) || !Double.isFinite(feet.z())) {
            throw AnirufException.invalidArgument("Feet coordinates must be finite");
        }
        double halfX = (box.maxX() - box.minX()) / 2;
        double halfZ = (box.maxZ() - box.minZ()) / 2;
        return new Box3d(feet.x() - halfX, feet.y(), feet.z() - halfZ,
                feet.x() + halfX, feet.y() + (box.maxY() - box.minY()), feet.z() + halfZ);
    }
}
