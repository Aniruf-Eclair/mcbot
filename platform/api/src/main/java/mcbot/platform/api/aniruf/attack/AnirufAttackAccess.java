package mcbot.platform.api.aniruf.attack;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufAttackEntityResult;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockParam;
import mcbot.platform.api.aniruf.attack.domain.AnirufBreakBlockResult;

/**
 * Server-side primary-hand combat and mining for the bound {@link AnirufRef} body.
 *
 * <p>Maps to vanilla <strong>default left-click</strong> semantics (attack living targets and advance block
 * destruction). This is <em>not</em> the client input layer; callers invoke one logical action per tick or step on
 * the Minecraft server thread.
 */
public interface AnirufAttackAccess {

    /**
     * Attack a world entity as the aniruf player (melee / left-click on entity).
     *
     * @param self bound aniruf body
     * @param param target and hand
     */
    @InfoMethod({MethodTag.COMBAT, MethodTag.INTENTION, MethodTag.OUTCOME})
    AnirufAttackEntityResult attackEntity(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) AnirufAttackEntityParam param);

    /**
     * Advance block destruction by one server step toward {@code param.block()}.
     *
     * <p>In survival, one call corresponds to one server tick of continuous mining on the same cell: implementations
     * should send vanilla <em>start destroy</em> once per cell, then per step advance {@code ServerPlayerGameMode}
     * destruction and sync an arm swing — not {@code STOP_DESTROY_BLOCK} every tick. Repeat until
     * {@link AnirufBreakBlockResult#isDestroyed()} or the cell is no longer diggable. Creative may destroy immediately
     * when permitted.
     *
     * <p>When mining stops before the block breaks (activity cancel, target change, session clear, etc.), callers or
     * the activity layer must invoke {@link #abortBlockDig} so crack overlays reset for all viewers.
     */
    @InfoMethod({MethodTag.BLOCK, MethodTag.DESTRUCTION, MethodTag.INTENTION, MethodTag.OUTCOME})
    AnirufBreakBlockResult breakBlock(
            @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self,
            @InfoParam(ParamTag.GOAL) AnirufBreakBlockParam param);

    /**
     * Abort in-progress survival mining presentation for {@code self} when destruction did not complete.
     *
     * <p>Implementations should mirror vanilla {@code ABORT_DESTROY_BLOCK} (clear crack state for all viewers). No-op
     * when no dig is in progress. Forge calls this from dig activity cancel, release, clear, target change, and
     * failed dig paths.
     */
    @InfoMethod({MethodTag.BLOCK, MethodTag.DESTRUCTION, MethodTag.INTENTION, MethodTag.OUTCOME})
    default void abortBlockDig(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef self) {}
}