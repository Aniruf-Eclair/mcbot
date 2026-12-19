package mcbot.agent.integration.wake;

import java.util.concurrent.CompletionStage;
import java.util.function.LongSupplier;
import mcbot.attention.wake.domain.WakeProposal;
import mcbot.agent.runtime.domain.QueryTrigger;
import mcbot.agent.runtime.enums.EnvironmentQueryOutcome;
import mcbot.agent.runtime.port.EnvironmentQueryChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Bridge from attention wake proposals to the agent environment query channel. Holds at most one pending
 * proposal while the serial query lane is busy, validates scope/binding generations, and retries after channel
 * settlement. Server-thread state transitions are synchronized; it never blocks on submission futures.
 */
public final class AgentWakeGateway implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(AgentWakeGateway.class);

    private final EnvironmentQueryChannel channel;
    private final LongSupplier serverTick;

    private String dimensionKey;
    private long bindingGeneration;
    private WakeProposal pending;
    private boolean inFlight;
    private long channelGeneration;
    private long token;
    private boolean closed;

    public AgentWakeGateway(EnvironmentQueryChannel channel, LongSupplier serverTick) {
        if (channel == null) {
            throw new IllegalArgumentException("channel is null");
        }
        if (serverTick == null) {
            throw new IllegalArgumentException("serverTick is null");
        }
        this.channel = channel;
        this.serverTick = serverTick;
        channel.onSettled(this::onChannelSettled);
    }

    /** Updates the current world/binding scope. Any change clears pending bookkeeping and ignores stale callbacks. */
    public synchronized void updateScope(String dimensionKey, long bindingGeneration) {
        boolean valid = dimensionKey != null && !dimensionKey.isBlank() && bindingGeneration > 0;
        String nextDimension = valid ? dimensionKey : null;
        long nextGeneration = valid ? bindingGeneration : 0;
        if (equalsString(this.dimensionKey, nextDimension) && this.bindingGeneration == nextGeneration) return;
        this.dimensionKey = nextDimension;
        this.bindingGeneration = nextGeneration;
        clearPending();
    }

    public synchronized void unbind() {
        this.dimensionKey = null;
        this.bindingGeneration = 0;
        clearPending();
    }

    public synchronized void offer(WakeProposal proposal) {
        if (proposal == null || closed) return;
        if (!isBound()) {
            LOG.info("wake rejected proposalId={} sourceId={} reason=unbound", proposal.getProposalId(),
                    proposal.getSourceId());
            return;
        }
        String proposalDimension = proposal.getDimensionKey();
        if (proposalDimension != null && !proposalDimension.isBlank()
                && !proposalDimension.equals(dimensionKey)) {
            LOG.info("wake rejected proposalId={} sourceId={} reason=dimension_mismatch", proposal.getProposalId(),
                    proposal.getSourceId());
            return;
        }
        long proposalGeneration = proposal.getBindingGeneration();
        if (proposalGeneration != 0 && proposalGeneration != bindingGeneration) {
            LOG.info("wake rejected proposalId={} sourceId={} reason=generation_mismatch", proposal.getProposalId(),
                    proposal.getSourceId());
            return;
        }
        long now = serverTick.getAsLong();
        if (isExpired(proposal, now)) {
            LOG.info("wake rejected proposalId={} sourceId={} reason=expired", proposal.getProposalId(),
                    proposal.getSourceId());
            return;
        }
        if (pending != null) {
            if (!inFlight && isExpired(pending, now)) clearPending();
            if (pending != null) {
                LOG.info("wake rejected proposalId={} sourceId={} reason=pending_busy", proposal.getProposalId(),
                        proposal.getSourceId());
                return;
            }
        }
        pending = proposal;
        channelGeneration = channel.generation();
        LOG.info("wake received proposalId={} sourceId={} reason={}", proposal.getProposalId(),
                proposal.getSourceId(), proposal.getReason());
        submitPending(now);
    }

    /** Server-thread safety net: drops stale/expired pending work and retries when the channel is idle. */
    public synchronized void tick(long serverTick) {
        if (closed || pending == null) return;
        if (channel.generation() != channelGeneration) {
            LOG.info("wake dropped proposalId={} sourceId={} reason=channel_generation_changed",
                    pending.getProposalId(), pending.getSourceId());
            clearPending();
            return;
        }
        if (isExpired(pending, serverTick)) {
            LOG.info("wake dropped proposalId={} sourceId={} reason=expired", pending.getProposalId(),
                    pending.getSourceId());
            clearPending();
            return;
        }
        if (!inFlight) submitPending(serverTick);
    }

    public synchronized boolean hasPending() {
        return pending != null;
    }

    public synchronized boolean isInFlight() {
        return inFlight;
    }

    public synchronized boolean isBound() {
        return dimensionKey != null && !dimensionKey.isBlank() && bindingGeneration > 0;
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        clearPending();
    }

    private void onChannelSettled() {
        synchronized (this) {
            if (closed) return;
            tick(serverTick.getAsLong());
        }
    }

    private void submitPending(long now) {
        if (pending == null || inFlight || closed) return;
        if (!isBound()) {
            clearPending();
            return;
        }
        if (channel.generation() != channelGeneration) {
            LOG.info("wake dropped proposalId={} sourceId={} reason=channel_generation_changed",
                    pending.getProposalId(), pending.getSourceId());
            clearPending();
            return;
        }
        if (isExpired(pending, now)) {
            LOG.info("wake dropped proposalId={} sourceId={} reason=expired", pending.getProposalId(),
                    pending.getSourceId());
            clearPending();
            return;
        }
        if (channel.busy()) return;

        WakeProposal proposal = pending;
        QueryTrigger trigger = new QueryTrigger();
        trigger.setTriggerId("wake-" + proposal.getProposalId());
        trigger.setSourceId(proposal.getSourceId());
        trigger.setReason(proposal.getReason());
        trigger.setSubject(proposal.getSubject());
        trigger.setTaskId(proposal.getTaskId());
        trigger.setObservedTick(proposal.getUpdatedAtTick());
        trigger.setExpiresTick(proposal.getExpiresTick());
        trigger.setEvidence(proposal.getEvidence());
        String proposalDimension = proposal.getDimensionKey();
        trigger.setDimensionKey(proposalDimension != null && !proposalDimension.isBlank()
                ? proposalDimension : dimensionKey);

        long submitToken = ++token;
        inFlight = true;
        LOG.info("wake submitted proposalId={} sourceId={} triggerId={}", proposal.getProposalId(),
                proposal.getSourceId(), trigger.getTriggerId());
        CompletionStage<EnvironmentQueryOutcome> stage;
        try {
            stage = channel.submit(trigger);
        } catch (RuntimeException error) {
            inFlight = false;
            pending = null;
            LOG.info("wake submit failed proposalId={} sourceId={} triggerId={} error={}",
                    proposal.getProposalId(), proposal.getSourceId(), trigger.getTriggerId(),
                    error.getClass().getSimpleName());
            return;
        }
        if (stage == null) {
            inFlight = false;
            pending = null;
            LOG.info("wake submit failed proposalId={} sourceId={} triggerId={} error=null_stage",
                    proposal.getProposalId(), proposal.getSourceId(), trigger.getTriggerId());
            return;
        }
        stage.whenComplete((outcome, error) -> onCompletion(submitToken, proposal, trigger, outcome, error));
    }

    private void onCompletion(long submitToken, WakeProposal proposal, QueryTrigger trigger,
            EnvironmentQueryOutcome outcome, Throwable error) {
        synchronized (this) {
            if (closed || token != submitToken) return;
            inFlight = false;
            if (error != null) {
                pending = null;
                LOG.info("wake settled proposalId={} sourceId={} triggerId={} outcome=error error={}",
                        proposal.getProposalId(), proposal.getSourceId(), trigger.getTriggerId(),
                        error.getClass().getSimpleName());
                return;
            }
            LOG.info("wake settled proposalId={} sourceId={} triggerId={} outcome={}", proposal.getProposalId(),
                    proposal.getSourceId(), trigger.getTriggerId(), outcome);
            if (outcome == EnvironmentQueryOutcome.BUSY) return;
            if (outcome == EnvironmentQueryOutcome.REPLIED
                    || outcome == EnvironmentQueryOutcome.FAILED
                    || outcome == EnvironmentQueryOutcome.REJECTED
                    || outcome == EnvironmentQueryOutcome.EXPIRED
                    || outcome == EnvironmentQueryOutcome.ABORTED) {
                pending = null;
                return;
            }
            pending = null;
        }
    }

    private void clearPending() {
        pending = null;
        inFlight = false;
        channelGeneration = 0;
        token++;
    }

    private static boolean isExpired(WakeProposal proposal, long now) {
        return proposal.getExpiresTick() > 0 && now >= proposal.getExpiresTick();
    }

    private static boolean equalsString(String left, String right) {
        return left == null ? right == null : left.equals(right);
    }
}
