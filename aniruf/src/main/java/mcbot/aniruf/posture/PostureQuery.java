package mcbot.aniruf.posture;

import lombok.RequiredArgsConstructor;
import mcbot.aniruf.posture.domain.PostureParam;
import mcbot.aniruf.posture.domain.PostureResult;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.detail.EntityDetailRead;
import mcbot.platform.api.entity.detail.domain.EntityGeometryView;

@RequiredArgsConstructor
public final class PostureQuery implements AnirufQuery<PostureParam, PostureResult> {
    private final EntityRead entities;
    private final EntityDetailRead details;

    @InfoMethod({MethodTag.SELF, MethodTag.POSTURE, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<PostureResult> prepare(@InfoParam(ParamTag.GOAL) PostureParam param) {
        return frame -> QueryStep.ready(read(frame, param));
    }

    @InfoMethod({MethodTag.SELF, MethodTag.POSTURE, MethodTag.OBSERVATION})
    public PostureResult read(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.GOAL) PostureParam param) {
        return new PostureResult(frame.tick(), geometry(frame), param.isIncludeMotion() ? snapshot(frame) : null);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.POSTURE, MethodTag.OBSERVATION})
    public EntitySnapshot snapshot(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
        return frame.read(EntitySnapshot.class, entities, () -> entities.read(frame.self().entity()));
    }

    @InfoMethod({MethodTag.SELF, MethodTag.POSTURE, MethodTag.OBSERVATION})
    public EntityGeometryView geometry(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
        return frame.read(EntityGeometryView.class, details, () -> details.geometry(frame.self().entity()));
    }
}
