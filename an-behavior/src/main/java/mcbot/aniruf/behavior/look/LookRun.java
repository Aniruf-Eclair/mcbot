package mcbot.aniruf.behavior.look;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import lombok.extern.slf4j.Slf4j;
import mcbot.aniruf.behavior.exception.BehaviorException;
import mcbot.aniruf.motion.actuate.MotionActuation;
import mcbot.aniruf.motion.actuate.domain.MotionLookIntent;
import mcbot.aniruf.motion.look.GazeProfile;
import mcbot.aniruf.motion.look.LookTurnMotionShaper;
import mcbot.aniruf.motion.look.MotionLookStepState;
import mcbot.aniruf.motion.scheduler.ActionLane;
import mcbot.aniruf.motion.scheduler.AnirufActionScheduler;
import mcbot.aniruf.motion.scheduler.domain.ActionOffer;
import mcbot.aniruf.perception.look.domain.LookAtParam;
import mcbot.aniruf.perception.look.domain.LookAtResult;
import mcbot.aniruf.perception.survey.constant.SurveyLimits;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.exception.McbotException;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityView;
import mcbot.task.scheduler.TaskTierDefaults;

/** One behavior task. Only a granted LOOK advances the shaper, and only a readback starts the survey. */
@Slf4j
public final class LookRun<R extends AnirufResult> {
    private static final int TURN_TICKS = 48;
    private static final double EPSILON = .001;
    private final LookTurnMotionShaper gaze = new LookTurnMotionShaper(GazeProfile.SOCIAL);
    private final LookTarget target;
    private final Executor server;
    private final BooleanSupplier current;
    private final Consumer<Boolean> release;
    private final Function<LookAtResult, CompletableFuture<R>> sample;
    @InfoParam(ParamTag.RESULT)
    private final CompletableFuture<R> reply = new CompletableFuture<>();
    @InfoParam(ParamTag.ORIGIN)
    private final EntityView initial;
    @InfoParam(ParamTag.GOAL)
    private MotionLookIntent intent;
    @InfoParam(ParamTag.ORIENTATION)
    private EntityView view;
    @InfoParam(ParamTag.RESULT)
    private CompletableFuture<R> survey;
    @InfoParam(ParamTag.DURATION)
    private int ticks, alignedTick;
    private boolean granted, released;

    public LookRun(LookTarget target, @InfoParam(ParamTag.GOAL) LookAtParam param, Executor server,
            BooleanSupplier current, Consumer<Boolean> release, Function<LookAtResult, CompletableFuture<R>> sample) {
        this.target = target;
        this.server = server;
        this.current = current;
        this.release = release;
        this.sample = sample;
        initial = target.prepare(param);
        reply.whenComplete((result, error) -> {
            if (reply.isCancelled()) server.execute(() -> stop("cancelled"));
        });
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.OUTCOME})
    public CompletableFuture<R> result() {
        return reply;
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.PROGRESS})
    public void offer(AnirufActionScheduler actions, @InfoParam(ParamTag.OWNER) long owner) {
        granted = false;
        try {
            if (reply.isCancelled()) {
                stop("cancelled");
                return;
            }
            ++ticks;
            if (survey == null ? ticks > TURN_TICKS : ticks - alignedTick > SurveyLimits.SURVEY_TICKS + 2) {
                stop(survey == null ? "turn_timeout" : "survey_timeout");
                return;
            }
            view = target.view();
            if (survey == null) intent = target.aim(view);
            else if (!aligned(view)) {
                stop("view_lost");
                return;
            }
            actions.submit(new ActionOffer(owner, ActionLane.LOOK, TaskTierDefaults.BEHAVIOR, sink -> {
                if (released || reply.isDone() || !current.getAsBoolean()) return;
                gaze.beginIncrementalStep(this, ticks, null);
                MotionActuation.applyLook(sink, intent, gaze, new MotionLookStepState(view.yaw(), view.pitch()));
                granted = true;
            }));
        } catch (RuntimeException error) {
            finish(null, error instanceof McbotException ? error : new BehaviorException("target_unavailable", error));
        }
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.ASSESSMENT})
    public void afterArbitration() {
        if (released) return;
        if (reply.isCancelled() || !granted || !current.getAsBoolean()) {
            stop("control_lost");
            return;
        }
        if (survey != null || !aligned(view)) return;
        // This view predates this tick's pulse. In particular, offering the last step is not evidence.
        alignedTick = ticks;
        var pose = new LookAtResult(!aligned(initial), view.yaw(), view.pitch());
        log.info("perception.look aligned ticks={} turned={} yaw={} pitch={}", ticks, pose.isTurned(),
                pose.getYaw(), pose.getPitch());
        try {
            survey = sample.apply(pose);
            survey.whenCompleteAsync(this::finish, server);
        } catch (RuntimeException error) {
            finish(null, error);
        }
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.ASSESSMENT})
    private boolean aligned(@InfoParam(ParamTag.ORIENTATION) EntityView pose) {
        return Math.abs(Math.IEEEremainder(pose.yaw() - (double) intent.getYaw(), 360)) <= EPSILON
                && Math.abs(pose.pitch() - intent.getPitch()) <= EPSILON;
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.OUTCOME})
    public void stop(@InfoParam(ParamTag.REASON) String reason) {
        finish(null, new BehaviorException(reason));
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.OUTCOME})
    private void finish(@InfoParam(ParamTag.RESULT) R result, @InfoParam(ParamTag.FAILURE) Throwable failure) {
        if (released) return;
        released = true;
        if (failure == null) {
            try {
                if (!current.getAsBoolean() || !aligned(target.view())) failure = new BehaviorException("view_lost");
            } catch (RuntimeException error) {
                failure = new BehaviorException("view_lost", error);
            }
        }
        if (reply.isCancelled()) failure = new BehaviorException("cancelled");
        release.accept(failure == null);
        if (failure == null) {
            reply.complete(result);
        } else {
            if (survey != null) survey.cancel(false);
            log.info("perception.look stopped ticks={} alignedTick={} reason={}", ticks, alignedTick,
                    failure instanceof BehaviorException known ? known.getCode() : failure.getClass().getSimpleName());
            reply.completeExceptionally(failure);
        }
    }
}
