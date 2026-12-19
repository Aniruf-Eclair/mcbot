package mcbot.aniruf.perception.scene;

import java.util.List;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.vision.domain.VisionParam;
import mcbot.aniruf.perception.block.BlockQuery;
import mcbot.aniruf.perception.block.domain.BlockResult;
import mcbot.aniruf.perception.drop.DropQuery;
import mcbot.aniruf.perception.drop.domain.DropResult;
import mcbot.aniruf.perception.environment.EnvironmentQuery;
import mcbot.aniruf.perception.environment.domain.EnvironmentResult;
import mcbot.aniruf.perception.exception.PerceptionException;
import mcbot.aniruf.perception.group.GroupQuery;
import mcbot.aniruf.perception.group.GroupWindow;
import mcbot.aniruf.perception.nearby.NearbyQuery;
import mcbot.aniruf.perception.nearby.NearbyScan;
import mcbot.aniruf.perception.nearby.domain.NearbyParam;
import mcbot.aniruf.perception.nearby.domain.NearbyResult;
import mcbot.aniruf.perception.scene.domain.SceneObservationParam;
import mcbot.aniruf.perception.scene.domain.SceneObservationResult;
import mcbot.aniruf.perception.scene.domain.SceneParam;
import mcbot.aniruf.perception.scene.domain.SceneResult;
import mcbot.aniruf.perception.scene.domain.SceneSnapshot;
import mcbot.aniruf.perception.visible.VisibleQuery;
import mcbot.aniruf.perception.visible.domain.VisibleResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

@RequiredArgsConstructor
public final class SceneQuery implements AnirufQuery<SceneParam, SceneResult> {
    private final VisibleQuery visible;
    private final NearbyQuery nearby;
    private final BlockQuery block;
    private final DropQuery drop;
    private final GroupQuery group;
    private final EnvironmentQuery environment;

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public AnirufQuery<SceneObservationParam, SceneObservationResult> observation(SceneReferenceResolver references) {
        return new SceneObservation(visible, nearby, environment, block, references);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<SceneResult> prepare(@InfoParam(ParamTag.GOAL) SceneParam param) {
        return new Cursor(param);
    }

    private final class Cursor implements QuerySampler<SceneResult> {
        @InfoParam(ParamTag.GOAL)
        private final SceneParam param;
        @InfoParam(ParamTag.GOAL)
        private final VisionParam field;
        @InfoParam(ParamTag.GOAL)
        private final NearbyParam dropRange;
        private final GroupWindow window;
        @InfoParam(ParamTag.VISIBILITY)
        private VisibleResult seen;
        @InfoParam(ParamTag.RESULT)
        private NearbyResult around;
        @InfoParam(ParamTag.TARGET)
        private BlockResult target;
        @InfoParam(ParamTag.SUBJECT)
        private DropResult items;
        @InfoParam(ParamTag.RESULT)
        private EnvironmentResult surroundings;

        Cursor(@InfoParam(ParamTag.GOAL) SceneParam param) {
            // All gameplay fields (including nested requests) are final. Ignore mutable timestamps.
            this.param = param;
            field = param.getVisible() == null ? null : VisibleQuery.request(param.getVisible());
            dropRange = param.getDrop() == null ? null : DropQuery.range(param.getDrop());
            window = param.getGroup() == null ? null : group.window(param.getGroup());
            if (param.getNearby() != null) NearbyScan.validate(param.getNearby());
            if (param.getBlock() != null) BlockQuery.validate(param.getBlock());
            if (field == null && dropRange == null && window == null && param.getNearby() == null
                    && param.getBlock() == null && param.getEnvironment() == null) {
                throw new PerceptionException("Scene requires at least one observation");
            }
        }

        @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
        @Override
        public QueryStep<SceneResult> sample(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
            // Keep each completed observation when a later read yields on the shared tick budget.
            if (field != null && seen == null) seen = visible.read(frame, field);
            if (param.getBlock() != null && target == null) target = block.read(frame, param.getBlock());
            if (param.getEnvironment() != null && surroundings == null) surroundings = environment.read(frame);
            if (param.getNearby() != null && around == null) around = nearby.read(frame, param.getNearby());
            if (dropRange != null && items == null) items = drop.read(frame, dropRange);
            List<NearbyResult> groups = null;
            if (window != null) {
                groups = window.sample(frame);
                if (groups == null) return QueryStep.defer();
            }
            var snapshot = new SceneSnapshot(seen, around, target, items, groups, surroundings,
                    field != null && field.getMaxHits() > 0, field != null && field.getMaxBlockHits() > 0);
            return QueryStep.compute(snapshot, SceneMerge::merge);
        }
    }
}
