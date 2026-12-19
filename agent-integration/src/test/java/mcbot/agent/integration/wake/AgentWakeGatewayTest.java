package mcbot.agent.integration.wake;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicLong;
import mcbot.agent.runtime.domain.QueryTrigger;
import mcbot.agent.runtime.enums.EnvironmentQueryOutcome;
import mcbot.agent.runtime.port.EnvironmentQueryChannel;
import mcbot.attention.wake.domain.WakeProposal;
import mcbot.attention.wake.enums.WakePriority;
import org.junit.Test;

public class AgentWakeGatewayTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";

    @Test
    public void idleChannelConvertsProposalFieldsAndRepliedClearsPending() {
        var channel = new FakeChannel();
        var now = new AtomicLong(10);
        var gateway = new AgentWakeGateway(channel, now::get);
        gateway.updateScope(OVERWORLD, 5);

        gateway.offer(proposal(42, OVERWORLD, 5, 100));

        assertEquals(1, channel.triggers.size());
        var trigger = channel.triggers.get(0);
        assertEquals("wake-42", trigger.getTriggerId());
        assertEquals("attention.gaze.onset", trigger.getSourceId());
        assertEquals("attention.gaze.onset", trigger.getReason());
        assertEquals("subject-1", trigger.getSubject());
        assertEquals("task-1", trigger.getTaskId());
        assertEquals(7L, trigger.getObservedTick());
        assertEquals(100L, trigger.getExpiresTick());
        assertEquals("gaze:1@tick", trigger.getEvidence());
        assertEquals(OVERWORLD, trigger.getDimensionKey());
        assertTrue(gateway.hasPending());
        assertTrue(gateway.isInFlight());

        channel.settleLatest(EnvironmentQueryOutcome.REPLIED);
        assertFalse(gateway.hasPending());
        assertFalse(gateway.isInFlight());

        gateway.tick(11);
        assertEquals(1, channel.triggers.size());
    }

    @Test
    public void busyChannelHoldsOnePendingRetriesOnSettleAndIgnoresSecondOffer() {
        var channel = new FakeChannel();
        channel.busy = true;
        var now = new AtomicLong(10);
        var gateway = new AgentWakeGateway(channel, now::get);
        gateway.updateScope(OVERWORLD, 5);

        gateway.offer(proposal(1, OVERWORLD, 5, 100));
        assertEquals(0, channel.triggers.size());
        assertTrue(gateway.hasPending());
        assertFalse(gateway.isInFlight());

        gateway.offer(proposal(2, OVERWORLD, 5, 100));
        assertEquals(0, channel.triggers.size());

        channel.busy = false;
        channel.fireSettled();
        assertEquals(1, channel.triggers.size());
        assertEquals("wake-1", channel.triggers.get(0).getTriggerId());

        channel.settleLatest(EnvironmentQueryOutcome.REPLIED);
        assertFalse(gateway.hasPending());
    }

    @Test
    public void expiredPendingIsDroppedByTickAndCanBeReplaced() {
        var channel = new FakeChannel();
        channel.busy = true;
        var now = new AtomicLong(10);
        var gateway = new AgentWakeGateway(channel, now::get);
        gateway.updateScope(OVERWORLD, 5);

        gateway.offer(proposal(1, OVERWORLD, 5, 20));
        gateway.tick(19);
        assertTrue(gateway.hasPending());
        channel.busy = false;
        gateway.tick(20);
        assertFalse(gateway.hasPending());
        assertEquals(0, channel.triggers.size());

        channel.busy = true;
        now.set(10);
        gateway.offer(proposal(2, OVERWORLD, 5, 20));
        now.set(25);
        gateway.offer(proposal(3, OVERWORLD, 5, 100));
        channel.busy = false;
        gateway.tick(25);
        assertEquals(1, channel.triggers.size());
        assertEquals("wake-3", channel.triggers.get(0).getTriggerId());
    }

    @Test
    public void scopeValidationRejectsUnboundMismatchAndExpiredProposals() {
        var channel = new FakeChannel();
        var now = new AtomicLong(10);
        var gateway = new AgentWakeGateway(channel, now::get);

        gateway.offer(proposal(1, OVERWORLD, 5, 100));
        assertEquals(0, channel.triggers.size());
        assertFalse(gateway.hasPending());

        gateway.updateScope(OVERWORLD, 5);
        assertTrue(gateway.isBound());
        gateway.offer(proposal(2, NETHER, 5, 100));
        gateway.offer(proposal(3, OVERWORLD, 4, 100));
        gateway.offer(proposal(4, OVERWORLD, 5, 10));
        assertEquals(0, channel.triggers.size());
        assertFalse(gateway.hasPending());

        gateway.offer(proposal(5, "", 0, 100));
        assertEquals(1, channel.triggers.size());
        assertEquals("wake-5", channel.triggers.get(0).getTriggerId());
        assertEquals(OVERWORLD, channel.triggers.get(0).getDimensionKey());
        channel.settleLatest(EnvironmentQueryOutcome.REPLIED);

        gateway.unbind();
        assertFalse(gateway.isBound());
        gateway.offer(proposal(6, OVERWORLD, 5, 100));
        assertEquals(1, channel.triggers.size());
        assertFalse(gateway.hasPending());
    }

    @Test
    public void channelGenerationChangeDropsPending() {
        var channel = new FakeChannel();
        channel.busy = true;
        var now = new AtomicLong(10);
        var gateway = new AgentWakeGateway(channel, now::get);
        gateway.updateScope(OVERWORLD, 5);

        gateway.offer(proposal(1, OVERWORLD, 5, 100));
        assertTrue(gateway.hasPending());
        channel.generation = 2;
        gateway.tick(10);
        assertFalse(gateway.hasPending());
        assertEquals(0, channel.triggers.size());
    }

    @Test
    public void busyOutcomeRetriesOnNextTick() {
        var channel = new FakeChannel();
        channel.immediateOutcome = EnvironmentQueryOutcome.BUSY;
        var now = new AtomicLong(10);
        var gateway = new AgentWakeGateway(channel, now::get);
        gateway.updateScope(OVERWORLD, 5);

        gateway.offer(proposal(1, OVERWORLD, 5, 100));
        assertEquals(1, channel.triggers.size());
        assertTrue(gateway.hasPending());
        assertFalse(gateway.isInFlight());

        channel.immediateOutcome = null;
        gateway.tick(11);
        assertEquals(2, channel.triggers.size());
        assertTrue(gateway.isInFlight());
        channel.settleLatest(EnvironmentQueryOutcome.REPLIED);
        assertFalse(gateway.hasPending());
    }

    @Test
    public void abortedAndFailedOutcomesClearPending() {
        var channel = new FakeChannel();
        var now = new AtomicLong(10);
        var gateway = new AgentWakeGateway(channel, now::get);
        gateway.updateScope(OVERWORLD, 5);

        gateway.offer(proposal(1, OVERWORLD, 5, 100));
        channel.settleLatest(EnvironmentQueryOutcome.ABORTED);
        assertFalse(gateway.hasPending());
        assertFalse(gateway.isInFlight());

        gateway.offer(proposal(2, OVERWORLD, 5, 100));
        channel.settleLatest(EnvironmentQueryOutcome.FAILED);
        assertFalse(gateway.hasPending());
        assertFalse(gateway.isInFlight());
        assertEquals(2, channel.triggers.size());
    }

    @Test
    public void closeClearsPendingAndPreventsFurtherSubmissions() {
        var channel = new FakeChannel();
        channel.busy = true;
        var now = new AtomicLong(10);
        var gateway = new AgentWakeGateway(channel, now::get);
        gateway.updateScope(OVERWORLD, 5);

        gateway.offer(proposal(1, OVERWORLD, 5, 100));
        assertTrue(gateway.hasPending());
        gateway.close();
        assertFalse(gateway.hasPending());
        assertFalse(gateway.isInFlight());

        channel.busy = false;
        gateway.offer(proposal(2, OVERWORLD, 5, 100));
        gateway.tick(10);
        assertTrue(channel.triggers.isEmpty());
        gateway.close();
    }

    @Test
    public void constructorRejectsNullArguments() {
        var channel = new FakeChannel();
        assertThrows(IllegalArgumentException.class, () -> new AgentWakeGateway(null, () -> 10L));
        assertThrows(IllegalArgumentException.class, () -> new AgentWakeGateway(channel, null));
    }

    private static WakeProposal proposal(long proposalId, String dimensionKey, long bindingGeneration,
            long expiresTick) {
        var proposal = new WakeProposal();
        proposal.setProposalId(proposalId);
        proposal.setSourceId("attention.gaze.onset");
        proposal.setSubject("subject-1");
        proposal.setTaskId("task-1");
        proposal.setReason("attention.gaze.onset");
        proposal.setEventId("event-1");
        proposal.setEvidence("gaze:1@tick");
        proposal.setDimensionKey(dimensionKey);
        proposal.setPriority(WakePriority.NORMAL);
        proposal.setCreatedAtTick(5);
        proposal.setUpdatedAtTick(7);
        proposal.setExpiresTick(expiresTick);
        proposal.setMergedCount(0);
        proposal.setBindingGeneration(bindingGeneration);
        return proposal;
    }

    private static final class FakeChannel implements EnvironmentQueryChannel {
        long generation = 1;
        boolean busy;
        EnvironmentQueryOutcome immediateOutcome;
        final List<QueryTrigger> triggers = new ArrayList<>();
        final List<CompletableFuture<EnvironmentQueryOutcome>> futures = new ArrayList<>();
        final List<Runnable> settledListeners = new ArrayList<>();

        @Override
        public long generation() {
            return generation;
        }

        @Override
        public boolean busy() {
            return busy;
        }

        @Override
        public CompletionStage<EnvironmentQueryOutcome> submit(QueryTrigger trigger) {
            triggers.add(trigger);
            var future = new CompletableFuture<EnvironmentQueryOutcome>();
            futures.add(future);
            if (immediateOutcome != null) future.complete(immediateOutcome);
            return future;
        }

        @Override
        public void onSettled(Runnable listener) {
            settledListeners.add(listener);
        }

        void settleLatest(EnvironmentQueryOutcome outcome) {
            futures.get(futures.size() - 1).complete(outcome);
        }

        void fireSettled() {
            for (Runnable listener : settledListeners) listener.run();
        }
    }
}
