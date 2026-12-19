package mcbot.aniruf.perception.block;

import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.query.AnirufQuery;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.QuerySampler;
import mcbot.aniruf.query.QueryStep;
import mcbot.aniruf.vision.VisionQuery;
import mcbot.aniruf.vision.domain.VisionParam;
import mcbot.aniruf.perception.block.domain.BlockDetails;
import mcbot.aniruf.perception.block.domain.BlockParam;
import mcbot.aniruf.perception.block.domain.BlockResult;
import mcbot.aniruf.perception.block.domain.BlockView;
import mcbot.aniruf.perception.block.domain.FluidView;
import mcbot.aniruf.perception.common.ObservationLimits;
import mcbot.aniruf.perception.enums.Visibility;
import mcbot.aniruf.perception.exception.PerceptionException;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRead;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.block.domain.BlockSnapshot;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

@RequiredArgsConstructor
public final class BlockQuery implements AnirufQuery<BlockParam, BlockResult> {
    private final BlockRead blocks;
    private final VisionQuery vision;

    @InfoMethod({MethodTag.BLOCK, MethodTag.OBSERVATION})
    @Override
    public QuerySampler<BlockResult> prepare(@InfoParam(ParamTag.GOAL) BlockParam param) {
        validate(param);
        return frame -> QueryStep.ready(read(frame, param));
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.OBSERVATION})
    public static void validate(@InfoParam(ParamTag.GOAL) BlockParam param) {
        if (param.getTarget() == null) throw new PerceptionException("Block target is required");
        if (param.getMaxRange() != null) ObservationLimits.range(param.getMaxRange());
        ObservationLimits.halfAngle(param.getHalfHorizontalFov());
        ObservationLimits.halfAngle(param.getHalfVerticalFov());
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.OBSERVATION})
    public BlockResult read(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.GOAL) BlockParam param) {
        var target = param.getTarget();
        if (!target.dimensionKey().equals(frame.self().dimensionKey())) {
            throw new PerceptionException("Target is outside the observer dimension");
        }
        var block = inspect(frame, target);
        if (block.getStatus() != TerrainStatus.LOADED) {
            return new BlockResult(frame.tick(), block, Visibility.UNKNOWN_TERRAIN, null);
        }
        if (param.getMaxRange() == null) {
            return new BlockResult(frame.tick(), block, Visibility.NOT_REQUESTED, null);
        }
        var request = new VisionParam(param.getMaxRange(), param.getHalfHorizontalFov(),
                param.getHalfVerticalFov(), 0, 0, false, target);
        var hits = vision.read(frame, request).getObservation().blockHits();
        return hits.isEmpty()
                ? new BlockResult(frame.tick(), block, Visibility.NOT_OBSERVED, null)
                : new BlockResult(frame.tick(), block, Visibility.VISIBLE, hits.get(0));
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.OBSERVATION})
    public BlockView inspect(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE}) BlockRef target) {
        return frame.read(BlockView.class, List.of(blocks, target), 1, () -> detach(blocks.inspect(target)));
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.OBSERVATION})
    private static BlockView detach(@InfoParam(ParamTag.EVIDENCE) BlockSnapshot sample) {
        if (sample.status() != TerrainStatus.LOADED) {
            return new BlockView(sample.ref(), sample.status(), null, null, null);
        }
        var details = sample.details();
        BlockDetails copy = null;
        if (details != null) {
            var fluid = details.getFluid();
            copy = new BlockDetails(Map.copyOf(details.getProperties()), List.copyOf(details.getTags()),
                    fluid == null ? null : new FluidView(fluid.getTypeKey(), fluid.getAmount(), fluid.isSource()),
                    details.getHardness(), details.getSkyLight(), details.getBlockLight());
        }
        return new BlockView(sample.ref(), sample.status(), sample.air(), sample.typeKey(), copy);
    }
}
