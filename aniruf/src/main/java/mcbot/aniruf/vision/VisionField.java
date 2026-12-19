package mcbot.aniruf.vision;

import java.util.Optional;
import java.util.function.BooleanSupplier;
import mcbot.aniruf.exception.AnirufException;
import mcbot.aniruf.exception.QueryBudgetException;
import mcbot.aniruf.query.QueryFrame;
import mcbot.aniruf.query.constant.QueryLimits;
import mcbot.aniruf.vision.domain.VisionParam;
import mcbot.aniruf.vision.domain.VisionSliceParam;
import mcbot.aniruf.vision.domain.VisionSliceResult;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.vision.BlockRaySlice;
import mcbot.platform.api.entity.vision.EntityRayBudget;
import mcbot.platform.api.entity.vision.VisionRead;

/** One field per request and binding. Only the block grid resumes; each entity pass is independent. */
public final class VisionField {
    private final VisionRead vision;
    @InfoParam(ParamTag.GOAL)
    private final VisionParam field;
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private AnirufRef binding;
    @InfoParam(ParamTag.ORIGIN)
    private VecCoords eye;
    @InfoParam(ParamTag.ORIENTATION)
    private float yaw;
    @InfoParam(ParamTag.ORIENTATION)
    private float pitch;
    @InfoParam(ParamTag.PROGRESS)
    private int offset;
    @InfoParam(ParamTag.STATUS)
    private boolean complete;

    VisionField(VisionRead vision, @InfoParam(ParamTag.GOAL) VisionParam field) {
        this.vision = vision;
        this.field = field;
        complete = field.getMaxBlockHits() == 0;
    }

    /**
     * Reads on the owning server thread, including idle prefetch. No frame, callback or mutable
     * platform request survives this call. Empty means no requested work could be sampled.
     */
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public Optional<VisionSliceResult> read(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame,
            @InfoParam(ParamTag.CONSTRAINT) VisionSliceParam limits, BooleanSupplier hasTime) {
        if (binding != null && binding != frame.self()) throw AnirufException.invalidState("Vision binding changed");
        int blocks = AnirufException.required(limits.getBlockRays(), "blockRays");
        int entities = AnirufException.required(limits.getEntityRays(), "entityRays");
        if (blocks < 0 || entities < 0) throw AnirufException.invalidArgument("Negative vision ray limit");
        int available = Math.min(frame.remaining(), QueryLimits.UNITS_PER_REQUEST);
        int entityLimit = field.getMaxHits() == 0 ? 0 : Math.min(entities, available);
        // Never apply a per-slice hit cap smaller than the number of possible distinct blocks.
        int blockLimit = complete ? 0 : Math.min(blocks, Math.min(field.getMaxBlockHits(), available - entityLimit));
        if (entityLimit == 0 && blockLimit == 0) return Optional.empty();

        BooleanSupplier open = () -> {
            try {
                frame.checkTime();
                return hasTime.getAsBoolean();
            } catch (QueryBudgetException expired) {
                // Stop before the next native cast so the adapter can publish the completed prefix.
                return false;
            }
        };
        if (!open.getAsBoolean()) return Optional.empty();
        var probe = VisionQuery.probe(frame, field);
        if (binding != null) {
            probe.setEyeOverride(eye);
            probe.setYawOverride(yaw);
            probe.setPitchOverride(pitch);
        }
        // The entity broad phase is indivisible. Reserve its cap; charge the grid one cast at a time.
        if (entityLimit > 0 && !frame.tryAcquire(entityLimit)) return Optional.empty();
        var budget = entityLimit == 0 ? null : new EntityRayBudget(entityLimit, open);
        var slice = blockLimit == 0 ? null : new BlockRaySlice(offset, blockLimit,
                () -> open.getAsBoolean() && frame.tryAcquire(1));
        probe.setMaxHits(budget == null ? 0 : field.getMaxHits());
        probe.setEntityRayBudget(budget);
        probe.setMaxBlockHits(blockLimit);
        probe.setBlockRaySlice(slice);
        var observation = VisionQuery.detach(vision.query(probe));
        if (slice != null) {
            if (!slice.isSupported()) throw AnirufException.invalidState("Vision reader ignored the block slice");
            offset = slice.getNextOffset();
            complete = slice.isComplete();
            if (budget == null && slice.getUsed() == 0 && !complete) return Optional.empty();
        }
        if (binding == null) {
            binding = frame.self();
            eye = observation.eye();
            yaw = observation.yaw();
            pitch = observation.pitch();
        }
        return Optional.of(new VisionSliceResult(frame.tick(), observation, offset,
                slice == null ? 0 : slice.getUsed(), budget == null ? 0 : budget.getUsed(),
                complete, budget != null && budget.isTruncated()));
    }
}
