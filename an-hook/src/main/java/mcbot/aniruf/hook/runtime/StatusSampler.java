package mcbot.aniruf.hook.runtime;

import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.aniruf.status.StatusQuery;
import mcbot.aniruf.status.domain.StatusParam;
import mcbot.aniruf.status.domain.StatusResult;
import mcbot.aniruf.hook.runtime.constant.StatusSamplingLimits;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;

@RequiredArgsConstructor
final class StatusSampler {
    private final AnirufQueryQueue queue;
    private final StatusQuery status;

    @InfoParam(ParamTag.REFERENCE)
    private AnirufRef bound;
    @InfoParam(ParamTag.DIMENSION)
    private String boundDimension;
    private CompletableFuture<StatusResult> pending;
    @InfoParam(ParamTag.REFERENCE)
    private AnirufRef pendingBinding;
    @InfoParam(ParamTag.TIMESTAMP)
    private long pendingSubmitTick = -1L;
    @InfoParam(ParamTag.TIMESTAMP)
    private long lastSubmitTick = Long.MIN_VALUE;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private long lastAcceptedSampleTick = Long.MIN_VALUE;
    @InfoParam(ParamTag.DEADLINE)
    private long backoffUntilTick;

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    Optional<StatusResult> poll(long now, @InfoParam(ParamTag.REFERENCE) AnirufRef binding) {
        reconcileBinding(binding);
        expireInFlight(now);
        var result = consumeCompleted(now, binding);
        if (result.isPresent()) {
            return result;
        }
        trySubmit(now, binding);
        return consumeCompleted(now, binding);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    void reset() {
        cancelPending();
        bound = null;
        boundDimension = null;
        pendingSubmitTick = -1L;
        lastSubmitTick = Long.MIN_VALUE;
        lastAcceptedSampleTick = Long.MIN_VALUE;
        backoffUntilTick = 0L;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    private void reconcileBinding(@InfoParam(ParamTag.REFERENCE) AnirufRef binding) {
        if (bound == binding && binding.dimensionKey().equals(boundDimension)) {
            return;
        }
        if (bound != null) {
            clearSamplingState();
        }
        bound = binding;
        boundDimension = binding.dimensionKey();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    private void clearSamplingState() {
        cancelPending();
        pendingSubmitTick = -1L;
        lastSubmitTick = Long.MIN_VALUE;
        lastAcceptedSampleTick = Long.MIN_VALUE;
        backoffUntilTick = 0L;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.ASSESSMENT})
    private void cancelPending() {
        if (pending != null) {
            pending.cancel(false);
            pending = null;
        }
        pendingBinding = null;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    private void expireInFlight(long now) {
        if (pending == null || pending.isDone()) {
            return;
        }
        if (now - pendingSubmitTick > StatusSamplingLimits.MAX_IN_FLIGHT_AGE_TICKS) {
            var stale = pending;
            pending = null;
            pendingBinding = null;
            pendingSubmitTick = -1L;
            stale.cancel(false);
            failAfter(now);
        }
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    private Optional<StatusResult> consumeCompleted(long now, @InfoParam(ParamTag.REFERENCE) AnirufRef binding) {
        if (pending == null || !pending.isDone()) {
            return Optional.empty();
        }
        var future = pending;
        var submittedTick = pendingSubmitTick;
        var submitBinding = pendingBinding;
        pending = null;
        pendingBinding = null;
        pendingSubmitTick = -1L;

        if (submitBinding != binding || submitBinding != bound) {
            discardFuture(future);
            return Optional.empty();
        }

        if (future.isCompletedExceptionally()) {
            discardFuture(future);
            failAfter(now);
            return Optional.empty();
        }

        StatusResult result = future.getNow(null);
        if (result == null) {
            discardFuture(future);
            failAfter(now);
            return Optional.empty();
        }

        Long sampleTick = result.getSampleTick();
        if (sampleTick == null
                || sampleTick < submittedTick
                || sampleTick > now
                || now - sampleTick > StatusSamplingLimits.MAX_SAMPLE_AGE_TICKS
                || sampleTick <= lastAcceptedSampleTick) {
            return Optional.empty();
        }

        lastAcceptedSampleTick = sampleTick;
        return Optional.of(result);
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    private void trySubmit(long now, @InfoParam(ParamTag.REFERENCE) AnirufRef binding) {
        if (pending != null && !pending.isDone()) {
            return;
        }
        if (now < backoffUntilTick) {
            return;
        }
        if (lastSubmitTick != Long.MIN_VALUE
                && now - lastSubmitTick < StatusSamplingLimits.SUBMIT_INTERVAL_TICKS) {
            return;
        }

        lastSubmitTick = now;
        var future = queue.submit(status, new StatusParam(false));
        if (future.isCompletedExceptionally()) {
            failAfter(now);
            return;
        }
        pending = future;
        pendingBinding = binding;
        pendingSubmitTick = now;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    private void failAfter(long now) {
        backoffUntilTick = now + StatusSamplingLimits.FAILURE_BACKOFF_TICKS;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    private static void discardFuture(CompletableFuture<StatusResult> future) {
        if (future.isDone() && !future.isCompletedExceptionally()) {
            future.getNow(null);
            return;
        }
        try {
            future.getNow(null);
        } catch (CancellationException | CompletionException ignored) {
            // Drop stale failures silently; sampler only surfaces successful fresh samples.
        }
    }
}