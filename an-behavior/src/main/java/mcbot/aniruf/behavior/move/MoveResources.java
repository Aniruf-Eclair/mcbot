package mcbot.aniruf.behavior.move;

import static mcbot.aniruf.backpack.constant.BackpackLimits.HOTBAR_SIZE;
import static mcbot.aniruf.behavior.move.constant.MoveLimits.*;

import java.util.List;
import java.util.UUID;
import mcbot.aniruf.backpack.BuildingBlockStock;
import mcbot.aniruf.behavior.move.domain.MoveAccess;
import mcbot.aniruf.behavior.move.domain.MoveParam;
import mcbot.aniruf.interact.BlockPlacement;
import mcbot.aniruf.interact.domain.BlockPlacementSelectParam;
import mcbot.aniruf.player.OnlinePlayerBody;
import mcbot.aniruf.posture.PostureBody;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.route.domain.RoutePolicy;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.interact.constant.PlacementBlocks;
import mcbot.platform.api.aniruf.interact.domain.AnirufPlacementParam;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseParam;
import mcbot.platform.api.aniruf.inventory.domain.AnirufInventoryOccupiedSlotView;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.player.PlayerRef;

/** Ticket lifetime. A new dispatch may discard its path but cannot reset the caller's allowance. */
public final class MoveResources {
    final MoveAccess access;
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    final AnirufRef self;
    @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE})
    final PlayerRef player;
    @InfoParam(ParamTag.CONSTRAINT)
    private final RoutePolicy policy;
    @InfoParam(ParamTag.CONSTRAINT)
    private final List<String> allowed;
    @InfoParam(ParamTag.CONSTRAINT)
    private final boolean liveHotbar;
    @InfoParam(ParamTag.PROGRESS)
    private int remaining;

    public MoveResources(@InfoParam(ParamTag.GOAL) MoveParam param, MoveAccess access,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {
        this.access = access;
        this.self = self;
        player = null;
        policy = param.getPolicy();
        allowed = List.copyOf(param.getAllowedBlocks());
        liveHotbar = false;
        remaining = policy == null ? 0 : policy.getBlockBudget();
    }

    /** Public travel has a per-search limit. The live inventory is the only trip-wide allowance. */
    public MoveResources(MoveAccess access, @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam({ParamTag.TARGET, ParamTag.IDENTITY}) UUID player) {
        this.access = access;
        this.self = self;
        this.player = player == null ? null : new PlayerRef(new EntityRef(player, self.dimensionKey()));
        policy = new RoutePolicy(MAX_GAP, MAX_BLOCKS, 0., 0.);
        allowed = List.copyOf(PlacementBlocks.COMMON);
        liveHotbar = true;
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.MOVEMENT, MethodTag.OBSERVATION})
    public Vec3d playerFeet() {
        return validPlayer(null)
                ? OnlinePlayerBody.feet(access.getPlayers(), access.getDetails(), player, self) : null;
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.OBSERVATION})
    Box3d playerBounds() {
        return OnlinePlayerBody.bounds(access.getPlayers(), access.getDetails(), player, self);
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.OBSERVATION})
    boolean validPlayer(@InfoParam(ParamTag.SAMPLE_TICK) Long tick) {
        return OnlinePlayerBody.valid(access.getPlayers(), player, tick);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public static boolean valid(@InfoParam(ParamTag.GOAL) MoveParam param) {
        var blocks = param.getAllowedBlocks();
        if (blocks == null || blocks.stream().anyMatch(id -> id == null || !PlacementBlocks.COMMON.contains(id))) {
            return false;
        }
        var p = param.getPolicy();
        return p == null || p.getBlockBudget() != null && p.getBlockBudget() >= 0 && p.getBlockBudget() <= MAX_BLOCKS
                && p.getMaxGap() != null && p.getMaxGap() >= 0 && p.getMaxGap() <= MAX_GAP
                && validCost(p.getMaterialCost()) && validCost(p.getGapPenalty());
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private static boolean validCost(@InfoParam(ParamTag.COST) Double cost) {
        return cost != null && Double.isFinite(cost) && cost >= 0;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    public Vec3d feet(@InfoParam(ParamTag.SUBJECT) EntitySnapshot body) {
        return PostureBody.feet(access.getDetails().geometry(body.ref()).getBounds());
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.OBSERVATION})
    public void observe(@InfoParam(ParamTag.SUBJECT) EntitySnapshot body,
            @InfoParam(ParamTag.EVIDENCE) MoveFacts facts) {
        var feet = feet(body);
        if (PostureBody.matches(self, body) && WalkTargets.finite(feet)) {
            facts.observe(feet);
        }
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    boolean expanded() {
        return policy != null;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    RoutePolicy available() {
        int count = BuildingBlockStock.qualifiedBlockCount(access.getBackpack(), self, allowed);
        if (liveHotbar) {
            remaining = Math.min(policy.getBlockBudget(), count);
        }
        return new RoutePolicy(policy.getMaxGap(), Math.min(remaining, count),
                policy.getMaterialCost(), policy.getGapPenalty());
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    private boolean eligible(@InfoParam(ParamTag.TYPE) AnirufInventoryOccupiedSlotView slot) {
        return BuildingBlockStock.isEligibleHotbarSlot(slot, allowed);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    AnirufUseParam placement(@InfoParam(ParamTag.REFERENCE) BlockRef support,
            @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE}) BlockRef target,
            @InfoParam(ParamTag.IDENTITY) String supportId) {
        if (remaining == 0 || allowed.isEmpty()) {
            return null;
        }
        var param = new BlockPlacementSelectParam();
        param.setSupport(support);
        param.setTarget(target);
        param.setSupportId(supportId);
        param.setAllowedItemIds(allowed);
        param.setPreferLowerHotbarIndex(liveHotbar);
        return BlockPlacement.useForPlacement(access.getBackpack(), self, param);
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    boolean reserve() {
        if (remaining <= 0) {
            return false;
        }
        remaining--;
        return true;
    }

    @InfoMethod({MethodTag.MOVEMENT, MethodTag.STATE})
    boolean consumed(@InfoParam(ParamTag.GOAL) AnirufPlacementParam placed) {
        return BlockPlacement.stackDecremented(placed, access.getBackpack(), self, allowed);
    }
}