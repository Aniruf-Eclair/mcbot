package mcbot.aniruf.behavior.look;

import static mcbot.aniruf.behavior.runtime.enums.BehaviorResidency.OPPORTUNISTIC;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.LongSupplier;
import mcbot.aniruf.behavior.exception.BehaviorException;
import mcbot.aniruf.behavior.runtime.BehaviorJob;
import mcbot.aniruf.behavior.runtime.BehaviorJobHandle;
import mcbot.aniruf.behavior.runtime.BehaviorRuntime;
import mcbot.aniruf.behavior.runtime.domain.BehaviorSubmitParam;
import mcbot.aniruf.behavior.runtime.domain.BehaviorTickParam;
import mcbot.aniruf.behavior.runtime.enums.BehaviorTickStatus;
import mcbot.aniruf.motion.scheduler.AnirufActionScheduler;
import mcbot.aniruf.perception.look.LookControl;
import mcbot.aniruf.perception.look.domain.LookAtParam;
import mcbot.aniruf.perception.look.domain.LookAtResult;
import mcbot.aniruf.perception.scene.SceneReferenceResolver;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRead;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.player.PlayerRead;
import mcbot.task.scheduler.TaskQueue;
import org.springframework.lang.Nullable;

/** Look-at orchestration submitted as an opportunistic behavior job. */
public final class LookBehavior {
    private final class LookJob<R extends AnirufResult> implements BehaviorJob {
        private final LookRun<R> run;
        private LookJob(LookRun<R> run) { this.run = run; }

        @Override public BehaviorTickStatus tick(BehaviorTickParam context, AnirufActionScheduler actions) {
            run.offer(actions, context.getOwner());
            return BehaviorTickStatus.RUNNING;
        }

        @Override public void afterArbitration(BehaviorTickParam context) {
            run.afterArbitration();
        }

        @Override public void onSuperseded() { run.stop("movement_started"); }

        @Override public void onControlLost() { run.stop("control_lost"); }

        @Override public void onUnbound() { run.stop("unbound"); }

        @Override public void onBindingChanged() { run.stop("binding_changed"); }

        @Override public void onClosed() { run.stop("closed"); }
    }

    private final BehaviorRuntime runtime;
    private final EntityRead entities;
    private final @Nullable BlockRead blocks;
    private final @Nullable SceneReferenceResolver references;
    private final @Nullable LongSupplier serverTick;

    public LookBehavior(BehaviorRuntime runtime, EntityRead entities, @Nullable BlockRead blocks,
            @Nullable SceneReferenceResolver references, @Nullable LongSupplier serverTick) {
        this.runtime = runtime;
        this.entities = entities;
        this.blocks = blocks;
        this.references = references;
        this.serverTick = serverTick;
    }

    /** The server executor marshals asynchronous cancellation and survey completion back to this world. */
    public <R extends AnirufResult> LookControl<R> lookControl(PlayerRead players, Executor server) {
        return (target, sample) -> observe(target, sample, players, server);
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.VISION, MethodTag.INTENTION})
    private <R extends AnirufResult> CompletableFuture<R> observe(@InfoParam(ParamTag.GOAL) LookAtParam target,
            Function<LookAtResult, CompletableFuture<R>> sample, PlayerRead players, Executor server) {
        if (runtime.isClosed()) {
            return CompletableFuture.failedFuture(new BehaviorException("closed"));
        }
        var self = runtime.refreshAndReadBinding();
        if (self == null) {
            return CompletableFuture.failedFuture(new BehaviorException("unbound"));
        }
        try {
            var aim = new LookTarget(self, entities, players, blocks, references, serverTick);
            BehaviorJobHandle[] handle = new BehaviorJobHandle[1];
            var run = new LookRun<>(aim, target, server,
                    () -> runtime.ownsControl(self),
                    success -> {
                        if (handle[0] != null) {
                            if (success) handle[0].succeed();
                            else handle[0].fail();
                        }
                    }, sample);
            if (self != runtime.refreshAndReadBinding()) {
                throw new BehaviorException("binding_changed");
            }
            var job = new LookJob<>(run);
            var submit = runtime.submit(job,
                    new BehaviorSubmitParam(Set.of("look"), TaskQueue.Priority.NORMAL, OPPORTUNISTIC, null));
            if (!Boolean.TRUE.equals(submit.getAccepted())) {
                return CompletableFuture.failedFuture(new BehaviorException("busy"));
            }
            handle[0] = submit.getHandle();
            return run.result();
        } catch (BehaviorException error) {
            return CompletableFuture.failedFuture(error);
        } catch (RuntimeException error) {
            return CompletableFuture.failedFuture(new BehaviorException("target_unavailable", error));
        }
    }
}