package mcbot.agent.memory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.SegmentSummary;
import mcbot.agent.memory.domain.ChatSource;
import mcbot.agent.memory.domain.ImpressionProvenance;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.MemorySource;
import mcbot.agent.memory.domain.ObservationSource;
import mcbot.agent.memory.domain.ObservationSourceKeys;
import mcbot.agent.memory.enums.EvidenceAvailability;
import mcbot.agent.memory.enums.KnowledgeAttr;
import mcbot.agent.memory.enums.MemorySourceKind;
import mcbot.agent.memory.enums.UsageMode;
import org.slf4j.LoggerFactory;

/** Optional projections. A journal commit never depends on the availability of this index. */
final class JournalImpressions {
    private final ImpressionStore store;

    JournalImpressions(ImpressionStore store) {
        this.store = store;
    }

    /** Called only after verification against original turns and publication of their archive. */
    void quotes(String page, Long generation, List<PublicChatTurn> turns,
                SegmentSummary summary) {
        if (summary.getItems().isEmpty()) return;
        var byPlayer = new HashMap<String, PublicChatTurn>();
        for (var turn : turns) byPlayer.put(turn.getPlayer().getUuid(), turn);
        var additions = new ArrayList<MemoryImpression>();
        for (var item : summary.getItems()) {
            var turn = byPlayer.get(item.getMessageId());
            var line = "assistant".equals(item.getSource()) ? turn.getAssistant() : turn.getPlayer();
            var player = turn.getPlayer();
            var source = new ChatSource(
                    page, line.getUuid(), player.getPlayerUuid(), player.getSender());
            // A quote is evidence of speech, even when its contents describe a location or a world state.
            additions.add(new MemoryImpression(page + ":" + additions.size(), item.getKind(),
                    KnowledgeAttr.HISTORICAL, UsageMode.CLUE,
                    List.of(new MemorySource(MemorySourceKind.CHAT, source, null, null)),
                    EvidenceAvailability.RETRIEVABLE, new ImpressionProvenance(page, null, null, generation == null ? 0L : generation),
                    null, null, null, item.getQuote(), Map.of("speaker", item.getSource()), "verified_quote"));
        }
        merge(additions);
    }

    /** Keep the first sighting per subject and binding. New ticks alone never rewrite the index. */
    void observations(long generation, List<ObservationSource> cues) {
        var additions = new ArrayList<MemoryImpression>();
        for (var cue : cues) {
            String id = ObservationSourceKeys.impressionId(cue);
            if (id == null || store.index().get(id) != null) continue;
            boolean legacyCue = cue.getSourceRef() == null || cue.getSourceRef().isBlank();
            Map<String, String> structured = cue.getMemoryStructured();
            if (legacyCue && (structured == null || structured.isEmpty())) {
                structured = Map.of("clock", ObservationSourceKeys.CLOCK_SERVER_TICK);
            }
            String text = cue.getMemoryText();
            if (legacyCue && (text == null || text.isBlank())) {
                text = "World observation cue; verify before relying on it.";
            }
            if (text == null || text.isBlank()) {
                continue;
            }
            String contentKind = cue.getMemoryContentKind();
            String retention = cue.getMemoryRetentionReason();
            if (legacyCue) {
                if (contentKind == null || contentKind.isBlank()) {
                    contentKind = "location";
                }
                if (retention == null || retention.isBlank()) {
                    retention = "visual_identity";
                }
            } else if (contentKind == null || contentKind.isBlank() || retention == null || retention.isBlank()) {
                continue;
            }
            String region = cue.getMemoryRegion();
            var impression = new MemoryImpression(id, contentKind, KnowledgeAttr.WORLD_STATE,
                    UsageMode.REQUIRES_VERIFICATION,
                    List.of(new MemorySource(MemorySourceKind.OBSERVATION, null, null, cue)),
                    EvidenceAvailability.IDENTITY_ONLY, new ImpressionProvenance(null, null, null, generation),
                    cue.getObservedAt(), region, null, text, structured, retention);
            if (!MemoryImpressions.valid(impression)) {
                continue;
            }
            additions.add(impression);
        }
        merge(additions);
    }

    private void merge(List<MemoryImpression> additions) {
        if (additions.isEmpty()) return;
        try {
            store.merge(additions);
        } catch (IOException | RuntimeException unavailable) {
            LoggerFactory.getLogger(JournalImpressions.class).warn("Agent skipped unavailable impression index");
        }
    }
}
