package mcbot.aniruf.interact;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import mcbot.aniruf.backpack.AnirufBackpackQueries;
import mcbot.aniruf.backpack.BuildingBlockStock;
import mcbot.aniruf.interact.domain.BlockPlacementFrameParam;
import mcbot.aniruf.interact.domain.BlockPlacementSelectParam;
import mcbot.aniruf.motion.actuate.MotionActuation;
import mcbot.aniruf.motion.actuate.domain.MotionLookIntent;
import mcbot.aniruf.motion.actuate.domain.MotionWorldMoveParam;
import mcbot.aniruf.motion.enums.GroundGait;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.activity.domain.AnirufUseActivityParam;
import mcbot.platform.api.aniruf.driver.AnirufTickSink;
import mcbot.platform.api.aniruf.inventory.backpack.AnirufBackpackAccess;
import mcbot.platform.api.aniruf.inventory.domain.AnirufInventoryOccupiedSlotView;
import mcbot.platform.api.aniruf.interact.domain.AnirufPlacementParam;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseParam;
import mcbot.platform.api.block.BlockRef;

/** Building-block use construction, post-place verification, and tick-sink frame helpers. */
public final class BlockPlacement {

    private BlockPlacement() {}

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public static AnirufUseParam useForPlacement(
            AnirufBackpackAccess access,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) BlockPlacementSelectParam param) {
        if (param == null) {
            return null;
        }
        return useForPlacement(access, self, param.getSupport(), param.getTarget(), param.getSupportId(),
                param.getAllowedItemIds(), param.isPreferLowerHotbarIndex());
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public static AnirufUseParam useForPlacement(
            AnirufBackpackAccess access,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.REFERENCE) BlockRef support,
            @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE}) BlockRef target,
            @InfoParam(ParamTag.IDENTITY) String supportId,
            @InfoParam(ParamTag.CONSTRAINT) Collection<String> allowedItemIds,
            @InfoParam(ParamTag.STATUS) boolean preferLowerHotbarIndex) {
        Collection<String> allowed = allowedItemIds == null ? List.of() : allowedItemIds;
        AnirufInventoryOccupiedSlotView slot =
                BuildingBlockStock.selectHotbarSlot(access, self, List.copyOf(allowed), preferLowerHotbarIndex);
        if (slot == null) {
            return null;
        }
        var use = new AnirufUseParam();
        use.setBlock(Optional.of(support));
        use.setMainHand(true);
        use.setPlacement(new AnirufPlacementParam(
                supportId,
                target,
                slot.getStack().getItemId(),
                slot.getSlotIndex(),
                slot.getStack().getCount()));
        return use;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    public static boolean stackDecremented(
            @InfoParam(ParamTag.GOAL) AnirufPlacementParam placed,
            AnirufBackpackAccess access,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.CONSTRAINT) Collection<String> allowedItemIds) {
        if (placed == null || access == null || self == null || allowedItemIds == null) {
            return false;
        }
        for (AnirufInventoryOccupiedSlotView slot :
                AnirufBackpackQueries.read(access, self).getOccupiedSlots()) {
            if (slot == null) {
                return false;
            }
            if (slot.getSlotIndex() == placed.getHotbarIndex()) {
                return BuildingBlockStock.isEligibleHotbarSlot(slot, allowedItemIds)
                        && slot.getStack().getItemId().equals(placed.getItemId())
                        && slot.getStack().getCount() == placed.getStackCount() - 1;
            }
        }
        return placed.getStackCount() == 1;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    public static void offerPlacementFrame(AnirufTickSink sink, @InfoParam(ParamTag.GOAL) BlockPlacementFrameParam param) {
        if (param == null) {
            return;
        }
        offerPlacementFrame(sink, param.getSourceId(), param.getPriority(), param.getRequestId(), param.getUse(),
                param.getAimYaw(), param.getAimPitch(), param.isSneak());
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.INTENTION})
    public static void offerPlacementFrame(
            AnirufTickSink sink,
            @InfoParam(ParamTag.SOURCE) String sourceId,
            @InfoParam(ParamTag.PRIORITY) int priority,
            @InfoParam(ParamTag.IDENTITY) long requestId,
            @InfoParam(ParamTag.GOAL) AnirufUseParam use,
            @InfoParam(ParamTag.ORIENTATION) float aimYaw,
            @InfoParam(ParamTag.ORIENTATION) float aimPitch,
            @InfoParam(ParamTag.STATUS) boolean sneak) {
        if (sink == null || use == null) {
            return;
        }
        MotionLookIntent look = new MotionLookIntent();
        look.setYaw(aimYaw);
        look.setPitch(aimPitch);
        MotionWorldMoveParam brake = new MotionWorldMoveParam();
        brake.setHeadingDeg((double) aimYaw);
        brake.setMagnitude(0.0);
        brake.setGait(sneak ? GroundGait.SNEAK : GroundGait.WALK);
        MotionActuation.applyWorldMove(sink, sourceId, priority, brake);
        MotionActuation.applyLook(sink, look);
        var activity = new AnirufUseActivityParam();
        activity.setRequestId(requestId);
        activity.setUse(use);
        sink.activity().use(activity);
    }
}