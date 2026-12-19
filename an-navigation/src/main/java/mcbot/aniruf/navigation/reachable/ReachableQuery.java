package mcbot.aniruf.navigation.reachable;

import static mcbot.aniruf.navigation.enums.SearchStatus.REACHED;

import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QuerySampler;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.common.Search;
import mcbot.aniruf.navigation.common.Targets;
import mcbot.aniruf.navigation.reachable.domain.Landing;
import mcbot.aniruf.navigation.reachable.domain.ReachableParam;
import mcbot.aniruf.navigation.reachable.domain.ReachableResult;
import mcbot.aniruf.navigation.terrain.TerrainSampler;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;

@RequiredArgsConstructor
public final class ReachableQuery implements AnirufQuery<ReachableParam, ReachableResult> {
    private final TerrainSampler terrain;

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<ReachableResult> prepare(@InfoParam(ParamTag.GOAL) ReachableParam param) {
        var targets = Targets.freeze(param.getTargets());
        return terrain.prepare(param.getBounds(), snapshot -> range(snapshot, targets));
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.OBSERVATION})
    private static ReachableResult range(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot,
            @InfoParam({ParamTag.TARGET, ParamTag.POSITION}) List<Vec3d> targets) {
        var search = Search.dijkstra(snapshot, targets);
        var status = search.status();
        var landings = new ArrayList<Landing>();
        if (targets.isEmpty()) {
            for (int i = 0; i < search.expanded(); i++) {
                int node = search.at(i);
                landings.add(new Landing(search.feet(node), REACHED, search.cost(node)));
            }
        } else {
            for (int i = 0; i < targets.size(); i++) {
                int node = search.target(i);
                landings.add(search.reached(node) ? new Landing(targets.get(i), REACHED, search.cost(node))
                        : new Landing(targets.get(i), search.targetStatus(i), null));
            }
        }
        return new ReachableResult(snapshot.getSampling(), status, search.expanded(), search.blocked(),
                List.copyOf(landings));
    }
}
