package mcbot.agent.integration.mcp;

import mcbot.aniruf.perception.threat.enums.ThreatObservationMode;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Delivery branch from ticket-1 modes only; no new score thresholds. */
public final class ObservationDeliveryDecisions {
    private ObservationDeliveryDecisions() {}

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    public static boolean structuredFirst(@InfoParam(ParamTag.EVIDENCE) ObservationFactProjection.Snapshot snapshot) {
        if (snapshot == null || snapshot.isEmpty()) return false;
        for (var row : snapshot.getRows()) {
            var mode = row.getMode();
            if (mode == ThreatObservationMode.CURRENT_CONFIRMED || mode == ThreatObservationMode.UNKNOWN) return true;
            if (mode == ThreatObservationMode.LATE_SERVER_INTENT_RECHECK
                    && Boolean.TRUE.equals(row.getServerIntentThreat())) return true;
        }
        return false;
    }
}