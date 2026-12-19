package mcbot.aniruf.perception.nearby;

import static mcbot.aniruf.perception.constant.PerceptionLimits.MAX_CANDIDATES;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.common.domain.VecCoords;
import mcbot.aniruf.perception.common.ObservationLimits;
import mcbot.aniruf.perception.exception.PerceptionException;
import mcbot.aniruf.perception.nearby.domain.EntityLocation;
import mcbot.aniruf.perception.nearby.domain.NearbyParam;
import mcbot.aniruf.perception.nearby.domain.SpatialSample;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.world.entities.WorldEntitiesRead;
import mcbot.platform.api.world.entities.domain.WorldEntitiesQueryParam;

/** Shared broad phase. Apply the caller's output limit only after the relevant type filter. */
@RequiredArgsConstructor
public final class NearbyScan {
    private final PostureQuery posture;
    private final WorldEntitiesRead world;

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    public static void validate(@InfoParam(ParamTag.GOAL) NearbyParam param) {
        if (param == null) throw new PerceptionException("Nearby parameters are required");
        ObservationLimits.range(param.getRadius());
        if (param.getLimit() == null || param.getLimit() < 1 || param.getLimit() > MAX_CANDIDATES) {
            throw new PerceptionException("Entity limit must be in [1, " + MAX_CANDIDATES + "]");
        }
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    public SpatialSample read(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.GOAL) NearbyParam param) {
        var origin = observer(frame).placement().position();
        double radius = param.getRadius();
        return frame.read(SpatialSample.class, List.of(world, origin, radius), MAX_CANDIDATES + 1,
                () -> locate(frame.self().entity(), origin, radius));
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    EntitySnapshot observer(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
        return posture.snapshot(frame);
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    private SpatialSample locate(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef self,
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) VecCoords origin,
            @InfoParam(ParamTag.RANGE) double radius) {
        var min = new VecCoords(origin.x() - radius, origin.y() - radius, origin.z() - radius);
        var max = new VecCoords(origin.x() + radius, origin.y() + radius, origin.z() + radius);
        var query = new WorldEntitiesQueryParam(self.dimensionKey(), min, max, self, false, MAX_CANDIDATES + 1);
        var entries = world.query(query).getEntries();
        var locations = new ArrayList<EntityLocation>();
        var seen = new HashSet<EntityRef>();
        int missing = 0;
        for (int i = 0; i < Math.min(entries.size(), MAX_CANDIDATES); i++) {
            var entry = entries.get(i);
            var ref = entry.getEntity();
            if (ref.equals(self) || !ref.dimensionKey().equals(self.dimensionKey()) || !seen.add(ref)) continue;
            var point = entry.getPosition().orElse(null);
            if (point == null) {
                missing++;
                continue;
            }
            double dx = point.x() - origin.x();
            double dy = point.y() - origin.y();
            double dz = point.z() - origin.z();
            double distanceSquared = dx * dx + dy * dy + dz * dz;
            if (distanceSquared <= radius * radius) {
                locations.add(new EntityLocation(ref, point, Math.sqrt(distanceSquared)));
            }
        }
        locations.sort(Comparator.comparingDouble(EntityLocation::getDistance)
                .thenComparing(location -> location.getEntity().uuid()));
        return new SpatialSample(origin, List.copyOf(locations), entries.size() > MAX_CANDIDATES, missing);
    }
}
