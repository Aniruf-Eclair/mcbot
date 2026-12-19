package mcbot.agent.memory;

import java.util.ArrayList;
import java.util.List;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.MemorySource;
import mcbot.agent.memory.enums.EvidenceAvailability;
import mcbot.agent.memory.enums.MemorySourceKind;

/** Answers the provenance three-questions for an impression without reading transcript E. */
public final class ImpressionTraceability {
    private ImpressionTraceability() {}

    /** 来源于哪里？ */
    public static String originSummary(MemoryImpression impression) {
        if (impression == null || impression.getSources() == null) return "";
        List<String> parts = new ArrayList<>();
        for (MemorySource source : impression.getSources()) {
            if (source == null || source.getKind() == null) continue;
            switch (source.getKind()) {
                case CHAT -> {
                    var chat = source.getChat();
                    if (chat != null && chat.getEventId() != null) {
                        String archive = chat.getScopeArchiveId();
                        parts.add(archive == null || archive.isBlank()
                                ? "chat:" + chat.getEventId()
                                : "chat:" + archive + "#" + chat.getEventId());
                    }
                }
                case ACTION -> {
                    var action = source.getAction();
                    if (action != null && action.getOutcomeEventId() != null && action.getSequence() != null) {
                        parts.add("action:" + action.getOutcomeEventId() + "#" + action.getSequence());
                    }
                }
                case OBSERVATION -> {
                    var obs = source.getObservation();
                    if (obs != null && obs.getSampleId() != null) {
                        parts.add("observation:" + obs.getBindingGeneration() + ":" + obs.getSampleId());
                    }
                }
                default -> {}
            }
        }
        var provenance = impression.getProvenance();
        if (provenance != null && provenance.getArchiveId() != null && !provenance.getArchiveId().isBlank()) {
            parts.add("archive:" + provenance.getArchiveId());
        }
        return String.join("; ", parts);
    }

    /** 为什么现在还需要？ */
    public static String retentionSummary(MemoryImpression impression) {
        if (impression == null) return "";
        String reason = impression.getRetentionReason();
        if (reason != null && !reason.isBlank()) return reason.strip();
        return "knowledgeAttr=" + impression.getKnowledgeAttr() + ", contentKind=" + impression.getContentKind();
    }

    /** 移出后能否准确找回 E？ */
    public static String evidenceRecovery(MemoryImpression impression) {
        if (impression == null || impression.getEvidenceAvailability() == null) {
            return "unknown";
        }
        return switch (impression.getEvidenceAvailability()) {
            case RETRIEVABLE -> "E may be read from transcript or archive using source identities";
            case IDENTITY_ONLY -> "Only source identities remain; sample bytes are not recoverable";
            case LOST -> "Evidence is lost; impression text must not substitute for verified fact";
        };
    }

    public static boolean impliesRecoverableEvidence(EvidenceAvailability availability) {
        return availability == EvidenceAvailability.RETRIEVABLE;
    }
}