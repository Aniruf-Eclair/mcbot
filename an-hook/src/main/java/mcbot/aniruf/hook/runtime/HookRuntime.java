package mcbot.aniruf.hook.runtime;

import java.util.List;
import java.util.Optional;
import mcbot.aniruf.query.AnirufQueryQueue;
import mcbot.aniruf.status.StatusQuery;
import mcbot.aniruf.status.domain.StatusResult;
import mcbot.aniruf.hook.breath.LowAirHook;
import mcbot.aniruf.hook.breath.domain.LowAirParam;
import mcbot.aniruf.hook.runtime.domain.HookSignalResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;

/** Per-session hook orchestration: samples status, dispatches registered hooks, surfaces latest signal. */
public final class HookRuntime {
    private final AnirufSession session;
    private final StatusSampler sampler;
    private HookDispatcher dispatcher;
    @InfoParam(ParamTag.REFERENCE)
    private AnirufRef activeBinding;
    @InfoParam({ParamTag.EVIDENCE, ParamTag.CURRENT})
    private HookSignalResult cachedLatest;
    private long nextSequence = 1L;
    private boolean closed;

    public HookRuntime(AnirufSession session, AnirufQueryQueue queue, StatusQuery status) {
        this.session = session;
        this.sampler = new StatusSampler(queue, status);
        this.dispatcher = new HookDispatcher(List.of(new LowAirHook()));
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.OBSERVATION})
    public void tick(@InfoParam(ParamTag.TIMESTAMP) long serverTick) {
        if (closed) {
            return;
        }
        Optional<AnirufRef> boundOpt = session.bound();
        if (boundOpt.isEmpty()) {
            if (activeBinding != null) {
                clearBindingState();
            }
            return;
        }
        AnirufRef bound = boundOpt.get();
        reconcileBinding(bound);
        sampler.poll(serverTick, bound).ifPresent(result -> publish(result, bound));
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.EVENT})
    public Optional<HookSignalResult> latest() {
        if (closed) {
            return Optional.empty();
        }
        Optional<AnirufRef> boundOpt = session.bound();
        if (boundOpt.isEmpty() || activeBinding == null || boundOpt.get() != activeBinding) {
            return Optional.empty();
        }
        if (cachedLatest == null) {
            return Optional.empty();
        }
        return Optional.of(copySignal(cachedLatest));
    }

    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        cachedLatest = null;
        activeBinding = null;
        sampler.reset();
        dispatcher.reset();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    private void reconcileBinding(@InfoParam(ParamTag.REFERENCE) AnirufRef bound) {
        if (activeBinding == bound) {
            return;
        }
        cachedLatest = null;
        sampler.reset();
        dispatcher = new HookDispatcher(List.of(new LowAirHook()));
        activeBinding = bound;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    private void clearBindingState() {
        cachedLatest = null;
        activeBinding = null;
        sampler.reset();
        dispatcher.reset();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.EVENT})
    private void publish(@InfoParam(ParamTag.STATUS) StatusResult status,
            @InfoParam(ParamTag.REFERENCE) AnirufRef bound) {
        Long sampleTickBox = status.getSampleTick();
        if (sampleTickBox == null) {
            return;
        }
        long sampleTick = sampleTickBox;
        LowAirParam param = new LowAirParam();
        param.setAirSupply(status.getAirSupply());
        param.setMaxAirSupply(status.getMaxAirSupply());
        String dimensionKey = bound.dimensionKey();
        List<HookSignalResult> signals =
                dispatcher.dispatch(dimensionKey, sampleTick, param, () -> nextSequence++);
        if (!signals.isEmpty()) {
            cachedLatest = copySignal(signals.get(signals.size() - 1));
        }
    }

    @InfoMethod({MethodTag.SELF, MethodTag.VITAL, MethodTag.EVENT})
    private static HookSignalResult copySignal(@InfoParam(ParamTag.SOURCE) HookSignalResult source) {
        HookSignalResult copy = new HookSignalResult();
        copy.setHookId(source.getHookId());
        copy.setSampleTick(source.getSampleTick());
        copy.setSequence(source.getSequence());
        copy.setDimensionKey(source.getDimensionKey());
        return copy;
    }
}