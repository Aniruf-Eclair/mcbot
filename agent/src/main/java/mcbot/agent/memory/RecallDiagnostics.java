package mcbot.agent.memory;

import mcbot.agent.memory.domain.RecallSelectionDiagnostics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Sanitized recall injection metrics (ids and counts only). */
public final class RecallDiagnostics {
    private static final Logger LOG = LoggerFactory.getLogger(RecallDiagnostics.class);

    private RecallDiagnostics() {}

    public static void log(long sessionGeneration, RecallSelectionDiagnostics diagnostics) {
        if (diagnostics == null) return;
        if (LOG.isDebugEnabled()) {
            LOG.debug(
                    "Agent recall session_generation={} pool={} drop_context={} drop_dedup={}"
                            + " selected={} chat={} impression={} tokens={}",
                    sessionGeneration,
                    diagnostics.getCandidatesCollected(),
                    diagnostics.getDroppedContextOverlap(),
                    diagnostics.getDroppedDedup(),
                    diagnostics.getSelectedCount(),
                    diagnostics.getSelectedChat(),
                    diagnostics.getSelectedImpression(),
                    diagnostics.getSelectedTokens());
        } else if (diagnostics.getSelectedCount() > 0) {
            LOG.info(
                    "Agent recall session_generation={} selected={} chat={} impression={} tokens={}",
                    sessionGeneration,
                    diagnostics.getSelectedCount(),
                    diagnostics.getSelectedChat(),
                    diagnostics.getSelectedImpression(),
                    diagnostics.getSelectedTokens());
        }
    }
}