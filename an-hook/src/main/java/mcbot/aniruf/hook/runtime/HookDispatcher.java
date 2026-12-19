package mcbot.aniruf.hook.runtime;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.exception.McbotExceptions;
import mcbot.aniruf.hook.exception.HookException;
import mcbot.aniruf.hook.runtime.domain.HookSignalResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/**
 * Frozen registry and deterministic evaluation order for hooks. Only this type may call
 * {@link AbstractHook#evaluate} and {@link AbstractHook#reset}.
 */
public final class HookDispatcher {
    private static final System.Logger LOG = System.getLogger(HookDispatcher.class.getName());

    @InfoParam(ParamTag.COLLECTION)
    private final List<AbstractHook<?>> hooks;
    @InfoParam(ParamTag.COLLECTION)
    private final Map<String, PerHookState> states;
    private int dispatchDepth;

    public HookDispatcher(@InfoParam(ParamTag.COLLECTION) List<? extends AbstractHook<?>> hooks) {
        if (hooks == null) {
            throw HookException.invalidArgument("hooks list is required");
        }
        Set<String> seenIds = new HashSet<>();
        List<AbstractHook<?>> sorted = new ArrayList<>();
        for (AbstractHook<?> hook : hooks) {
            if (hook == null) {
                throw HookException.invalidArgument("hook instance is required");
            }
            if (!seenIds.add(hook.getId())) {
                throw HookException.invalidArgument("duplicate hook id: " + hook.getId());
            }
            sorted.add(hook);
        }
        sorted.sort(Comparator.comparing(AbstractHook::getId));
        this.hooks = List.copyOf(sorted);
        this.states = new HashMap<>();
        for (AbstractHook<?> hook : this.hooks) {
            this.states.put(hook.getId(), new PerHookState());
        }
    }

  /**
   * Samples {@code input}, evaluates matching hooks in ascending ID order, then publishes all
   * signals for this call. Returns an immutable list (possibly empty).
   */
    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.EVENT})
    List<HookSignalResult> dispatch(
            @InfoParam(ParamTag.DIMENSION)
            String dimensionKey,
                    @InfoParam(ParamTag.SAMPLE_TICK) long sampleTick,
                    @InfoParam(ParamTag.GOAL) AnirufParam input, LongSupplier nextSequence) {
        if (dispatchDepth > 0) {
            throw HookException.invalidState("recursive hook dispatch is not allowed");
        }
        if (dimensionKey == null || dimensionKey.isEmpty()) {
            throw HookException.invalidArgument("dimensionKey is required");
        }
        if (input == null) {
            throw HookException.invalidArgument("input is required");
        }
        if (nextSequence == null) {
            throw HookException.invalidArgument("nextSequence is required");
        }

        dispatchDepth++;
        try {
            List<String> pendingIds = new ArrayList<>();
            for (AbstractHook<?> hook : hooks) {
                PerHookState state = states.get(hook.getId());
                if (state.quarantined) {
                    continue;
                }
                if (hook.getInputType() != input.getClass()) {
                    continue;
                }
                if (state.alreadyJudged(dimensionKey, sampleTick)) {
                    continue;
                }
                state.markJudged(dimensionKey, sampleTick);

                boolean shouldSignal;
                try {
                    shouldSignal = evaluateUnchecked(hook, input);
                } catch (HookException error) {
                    throw error;
                } catch (RuntimeException error) {
                    McbotExceptions.log(
                            LOG,
                            "Hook evaluation failed for id=" + hook.getId() + " sampleTick=" + sampleTick,
                            error);
                    isolate(hook, state);
                    continue;
                }

                if (shouldSignal && state.canPublish(sampleTick, hook.getCooldownFrames())) {
                    pendingIds.add(hook.getId());
                }
            }

            List<HookSignalResult> published = new ArrayList<>(pendingIds.size());
            for (String hookId : pendingIds) {
                long sequence = nextSequence.getAsLong();
                HookSignalResult signal = new HookSignalResult();
                signal.setHookId(hookId);
                signal.setSampleTick(sampleTick);
                signal.setSequence(sequence);
                signal.setDimensionKey(dimensionKey);
                published.add(signal);
                states.get(hookId).recordPublish(sampleTick);
            }
            return List.copyOf(published);
        } finally {
            dispatchDepth--;
        }
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    void reset() {
        for (AbstractHook<?> hook : hooks) {
            hook.reset();
            states.get(hook.getId()).clear();
        }
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    private void isolate(AbstractHook<?> hook, @InfoParam(ParamTag.STATUS) PerHookState state) {
        try {
            hook.reset();
        } catch (RuntimeException resetError) {
            McbotExceptions.log(
                    LOG, "Hook reset failed after isolation for id=" + hook.getId(), resetError);
        }
        state.quarantined = true;
        state.clearJudgmentWaterline();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.ASSESSMENT})
    @SuppressWarnings("unchecked")
    private static <P extends AnirufParam> boolean evaluateUnchecked(
            AbstractHook<P> hook, @InfoParam(ParamTag.GOAL) AnirufParam input) {
        return hook.evaluate(hook.getInputType().cast(input));
    }

    private static final class PerHookState {
        @InfoParam(ParamTag.DIMENSION)
        private String lastJudgedDimensionKey;
        @InfoParam(ParamTag.SAMPLE_TICK)
        private long lastJudgedSampleTick = Long.MIN_VALUE;
        private long lastPublishTick = Long.MIN_VALUE;
        private boolean quarantined;

        @InfoMethod({MethodTag.SELF, MethodTag.STATE})
        boolean alreadyJudged(@InfoParam(ParamTag.DIMENSION) String dimensionKey,
                @InfoParam(ParamTag.SAMPLE_TICK) long sampleTick) {
            return lastJudgedSampleTick == sampleTick
                    && dimensionKey.equals(lastJudgedDimensionKey);
        }

        @InfoMethod({MethodTag.SELF, MethodTag.STATE})
        void markJudged(@InfoParam(ParamTag.DIMENSION) String dimensionKey,
                @InfoParam(ParamTag.SAMPLE_TICK) long sampleTick) {
            lastJudgedDimensionKey = dimensionKey;
            lastJudgedSampleTick = sampleTick;
        }

        @InfoMethod({MethodTag.SELF, MethodTag.STATE})
        void clearJudgmentWaterline() {
            lastJudgedDimensionKey = null;
            lastJudgedSampleTick = Long.MIN_VALUE;
        }

        @InfoMethod({MethodTag.SELF, MethodTag.ASSESSMENT})
        boolean canPublish(@InfoParam(ParamTag.SAMPLE_TICK) long sampleTick, int cooldownFrames) {
            if (lastPublishTick == Long.MIN_VALUE) {
                return true;
            }
            if (cooldownFrames == 0) {
                return sampleTick > lastPublishTick;
            }
            return sampleTick - lastPublishTick >= cooldownFrames;
        }

        @InfoMethod({MethodTag.SELF, MethodTag.STATE})
        void recordPublish(@InfoParam(ParamTag.SAMPLE_TICK) long sampleTick) {
            lastPublishTick = sampleTick;
        }

        @InfoMethod({MethodTag.SELF, MethodTag.STATE})
        void clear() {
            clearJudgmentWaterline();
            lastPublishTick = Long.MIN_VALUE;
            quarantined = false;
        }
    }
}