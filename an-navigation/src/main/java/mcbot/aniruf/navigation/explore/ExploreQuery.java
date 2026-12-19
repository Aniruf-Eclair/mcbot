package mcbot.aniruf.navigation.explore;

import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.navigation.common.Search;
import mcbot.aniruf.navigation.explore.domain.ExploreParam;
import mcbot.aniruf.navigation.explore.domain.ExploreResult;
import mcbot.aniruf.navigation.explore.domain.ExploredPoint;
import mcbot.aniruf.navigation.terrain.TerrainSampler;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

@RequiredArgsConstructor
public final class ExploreQuery implements AnirufQuery<ExploreParam, ExploreResult> {
    private final TerrainSampler terrain;

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.EXPLORATION, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<ExploreResult> prepare(@InfoParam(ParamTag.GOAL) ExploreParam param) {
        return terrain.prepare(param.getBounds(), ExploreQuery::explore);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.EXPLORATION, MethodTag.OBSERVATION})
    private static ExploreResult explore(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot snapshot) {
        var search = Search.breadthFirst(snapshot);
        var visited = new ArrayList<ExploredPoint>(search.expanded());
        for (int i = 0; i < search.expanded(); i++) {
            int node = search.at(i);
            visited.add(new ExploredPoint(search.feet(node), (int) search.cost(node)));
        }
        return new ExploreResult(snapshot.getSampling(), search.status(), search.expanded(), search.blocked(),
                List.copyOf(visited));
    }
}
