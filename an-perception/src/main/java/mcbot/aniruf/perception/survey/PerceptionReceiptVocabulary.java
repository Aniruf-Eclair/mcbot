package mcbot.aniruf.perception.survey;

import java.util.Set;

/** Authoritative perception MCP receipt root fields emitted by {@code an-perception}. */
public final class PerceptionReceiptVocabulary {
    public static final Set<String> RECOGNIZED_EVIDENCE_FIELDS = Set.of(
            "truncated", "body", "nearby", "visibleEntities", "visibleBlocks", "block", "surroundings", "senses",
            "recent", "climate", "environment", "events", "inventory", "equipment", "drops", "groups", "threats",
            "applied", "issues", "lookAt");

    public static final Set<String> ARRAY_EVIDENCE_FIELDS = Set.of(
            "nearby", "visibleEntities", "visibleBlocks", "issues");

    public static final Set<String> OBJECT_EVIDENCE_FIELDS = Set.of(
            "body", "block", "surroundings", "senses", "recent", "climate", "environment", "events", "inventory",
            "equipment", "drops", "groups", "threats", "applied", "lookAt");

    private PerceptionReceiptVocabulary() {}
}