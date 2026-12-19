package mcbot.aniruf.perception.environment;

import lombok.RequiredArgsConstructor;
import mcbot.aniruf.posture.PostureQuery;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.common.domain.Coords;
import mcbot.aniruf.perception.block.BlockQuery;
import mcbot.aniruf.perception.environment.domain.EnvironmentParam;
import mcbot.aniruf.perception.environment.domain.EnvironmentResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;

/** Describes individual cells, without inferring support or clearance from block types. */
@RequiredArgsConstructor
public final class EnvironmentQuery implements AnirufQuery<EnvironmentParam, EnvironmentResult> {
    private final PostureQuery posture;
    private final BlockQuery blocks;

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<EnvironmentResult> prepare(@InfoParam(ParamTag.GOAL) EnvironmentParam param) {
        return frame -> QueryStep.ready(read(frame));
    }

    @InfoMethod({MethodTag.ENVIRONMENT, MethodTag.OBSERVATION})
    public EnvironmentResult read(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {
        var box = posture.geometry(frame).getBounds();
        String dimension = frame.self().dimensionKey();
        int x = (int) Math.floor((box.minX() + box.maxX()) / 2);
        int z = (int) Math.floor((box.minZ() + box.maxZ()) / 2);
        // The box is half-open at its upper face. Just below a slab may still be in the feet cell.
        int below = (int) Math.floor(Math.nextDown(box.minY()));
        int feet = (int) Math.floor(box.minY());
        int head = (int) Math.floor(Math.nextDown(box.maxY()));
        return new EnvironmentResult(frame.tick(),
                blocks.inspect(frame, new BlockRef(dimension, new Coords(x, below, z))),
                blocks.inspect(frame, new BlockRef(dimension, new Coords(x, feet, z))),
                blocks.inspect(frame, new BlockRef(dimension, new Coords(x, head, z))),
                blocks.inspect(frame, new BlockRef(dimension, new Coords(x, head + 1, z))));
    }
}
