package mcbot.aniruf.interact;

import java.util.Optional;
import mcbot.aniruf.exception.AnirufException;
import mcbot.aniruf.interact.domain.AnirufGazeUseResult;
import mcbot.aniruf.vision.AnirufVisionQueries;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.interact.AnirufInteractAccess;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseParam;
import mcbot.platform.api.aniruf.interact.domain.AnirufUseResult;
import mcbot.platform.api.aniruf.motion.AnirufMotionAccess;
import mcbot.platform.api.aniruf.motion.domain.AnirufLookParam;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.EntityView;
import mcbot.platform.api.entity.vision.VisionRead;
import mcbot.platform.api.entity.vision.domain.VisionPick;
import mcbot.platform.api.entity.vision.domain.VisionPickKind;
import mcbot.platform.api.interact.EntityInteractAccess;
import mcbot.platform.api.interact.domain.EntityUseParam;
import mcbot.platform.api.interact.domain.EntityUseResult;
import mcbot.platform.api.interact.domain.InteractBlockFace;

/**
 * Gameplay orchestration: gaze at a block with LOS within reach, then server-side use.
 *
 * <p>Aligns with historical {@code InteractionAim.face} + {@code CompanionSight#canAimAtInteraction}
 * ({@code 184afaf0}), without restoring {@code mod/an-behavior} APIs.
 *
 * <ol>
 *   <li>{@linkplain #canAimAtBlock canAim} — center-ray pick with LOS out to {@code maxReach}
 *   <li>{@linkplain AnirufMotionAccess#look look} — head toward block center (or pick hit)
 *   <li>{@linkplain AnirufInteractAccess#use use} — bound body right-click on block
 * </ol>
 *
 * <p>When aim fails, returns {@link AnirufGazeUseResult#setUsed false} and does <strong>not</strong> call use
 * (historical {@code EntityTaskExecutor#submitInteraction} would pathfind closer — later phase).
 */
public final class AnirufGazeThenUse {

    private AnirufGazeThenUse() {}

    /**
     * Block use via {@link AnirufInteractAccess} (session-bound {@link AnirufRef}).
     */
    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    public static AnirufGazeUseResult gazeThenUseBlock(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) BlockRef block,
            VisionRead vision,
            EntityRead entities,
            AnirufMotionAccess motion,
            AnirufInteractAccess interact,
            @InfoParam(ParamTag.CONSTRAINT) double maxReach,
            @InfoParam(ParamTag.STATUS) boolean mainHand) {
        return gazeThenUseBlock(
                self, block, vision, entities, motion, interact, null, maxReach, mainHand, Optional.empty());
    }

    /**
     * Same flow via generic {@link EntityInteractAccess} on {@link AnirufRef#entity()} when interact ports are split.
     */
    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    public static AnirufGazeUseResult gazeThenUseBlock(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) BlockRef block,
            VisionRead vision,
            EntityRead entities,
            AnirufMotionAccess motion,
            EntityInteractAccess entityInteract,
            @InfoParam(ParamTag.CONSTRAINT) double maxReach,
            @InfoParam(ParamTag.STATUS) boolean mainHand) {
        return gazeThenUseBlock(
                self, block, vision, entities, motion, null, entityInteract, maxReach, mainHand, Optional.empty());
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    static AnirufGazeUseResult gazeThenUseBlock(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) BlockRef block,
            VisionRead vision,
            EntityRead entities,
            AnirufMotionAccess motion,
            AnirufInteractAccess anirufInteract,
            EntityInteractAccess entityInteract,
            @InfoParam(ParamTag.CONSTRAINT) double maxReach,
            @InfoParam(ParamTag.STATUS) boolean mainHand,
            Optional<InteractBlockFace> blockFace) {
        AnirufException.required(self, "self");
        AnirufException.required(block, "block");
        AnirufException.required(vision, "vision");
        AnirufException.required(entities, "entities");
        AnirufException.required(motion, "motion");
        if (anirufInteract == null && entityInteract == null) {
            throw AnirufException.invalidArgument("Provide anirufInteract or entityInteract");
        }
        if (anirufInteract != null && entityInteract != null) {
            throw AnirufException.invalidArgument("Specify one interact port, not both");
        }

        AnirufGazeUseResult result = new AnirufGazeUseResult();
        EntityRef observer = self.entity();
        if (!block.dimensionKey().equals(observer.dimensionKey())) {
            result.setAimed(false);
            result.setUsed(false);
            return result;
        }

        Optional<VisionPick> pick =
                AnirufVisionQueries.pickObserverRay(vision, observer, maxReach).filter(p -> canAimAtBlock(p, block));
        if (pick.isEmpty()) {
            result.setAimed(false);
            result.setUsed(false);
            return result;
        }
        result.setAimed(true);

        VecCoords aimPoint = pick.flatMap(VisionPick::hitPos).orElseGet(() -> blockCenter(block));
        lookToward(motion, self, entities, observer, aimPoint);

        if (anirufInteract != null) {
            AnirufUseParam param = new AnirufUseParam();
            param.setBlock(Optional.of(block));
            param.setMainHand(mainHand);
            AnirufUseResult useResult = anirufInteract.use(self, param);
            result.setUsed(true);
            result.setUseResult(Optional.of(useResult));
        } else {
            EntityUseParam param = new EntityUseParam();
            param.setBlock(Optional.of(block));
            param.setMainHand(mainHand);
            param.setBlockFace(blockFace);
            EntityUseResult useResult = entityInteract.use(observer, param);
            result.setUsed(true);
            result.setUseResult(Optional.of(toAnirufUseResult(useResult)));
        }
        return result;
    }

    /**
     * Whether {@code pick} is a LOS block hit on {@code target}.
     *
     * <p>TODO: multi-point aim like historical {@code InteractionAim.find} ({@code 184afaf0}) via
     * {@link mcbot.platform.api.world.raycast.WorldRaycastRead}.
     */
    @InfoMethod({MethodTag.INTERACTION, MethodTag.ASSESSMENT})
    public static boolean canAimAtBlock(VisionPick pick,
            @InfoParam({ParamTag.TARGET, ParamTag.REFERENCE}) BlockRef target) {
        if (pick == null || pick.kind() != VisionPickKind.BLOCK) {
            return false;
        }
        return pick.block().filter(b -> sameBlock(b, target)).isPresent();
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    private static void lookToward(
            AnirufMotionAccess motion,
                    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self, EntityRead entities,
                    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) EntityRef observer,
                    @InfoParam({ParamTag.ORIENTATION, ParamTag.POSITION}) VecCoords aim) {
        EntitySnapshot snapshot = entities.read(observer);
        VecCoords eye = snapshot.view().map(EntityView::eyePosition).orElse(snapshot.placement().position());
        AnirufLookParam look = yawPitchToward(eye, aim);
        motion.look(self, look);
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    static AnirufLookParam yawPitchToward(
            @InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) VecCoords from,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) VecCoords to) {
        double dx = to.x() - from.x();
        double dy = to.y() - from.y();
        double dz = to.z() - from.z();
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Math.toDegrees(Math.atan2(-dx, dz)));
        float pitch = (float) (-Math.toDegrees(Math.atan2(dy, horiz)));
        AnirufLookParam param = new AnirufLookParam();
        param.setYaw(yaw);
        param.setPitch(pitch);
        return param;
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    private static VecCoords blockCenter(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) BlockRef block) {
        Coords c = block.block();
        return VecCoords.of(c.x() + 0.5, c.y() + 0.5, c.z() + 0.5);
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    private static boolean sameBlock(@InfoParam(ParamTag.REFERENCE) BlockRef a,
            @InfoParam(ParamTag.REFERENCE) BlockRef b) {
        return a.dimensionKey().equals(b.dimensionKey()) && a.block().equals(b.block());
    }

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    private static AnirufUseResult toAnirufUseResult(@InfoParam(ParamTag.SUBJECT) EntityUseResult entity) {
        AnirufUseResult result = new AnirufUseResult();
        result.setSuccess(entity.isSuccess());
        result.setConsumed(entity.isConsumed());
        return result;
    }
}