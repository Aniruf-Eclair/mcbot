package mcbot.aniruf.perception.survey;

import java.util.HashSet;
import java.util.Set;

/** MCP perception receipt vocabulary derived from {@link PerceptionReceiptVocabulary}. */
public final class PerceptionReceiptWire {
    public static final Set<String> RECOGNIZED_EVIDENCE_FIELDS =
            wireCopy(PerceptionReceiptVocabulary.RECOGNIZED_EVIDENCE_FIELDS);

    public static final Set<String> ARRAY_EVIDENCE_FIELDS =
            wireCopy(PerceptionReceiptVocabulary.ARRAY_EVIDENCE_FIELDS);

    public static final Set<String> OBJECT_EVIDENCE_FIELDS =
            wireCopy(PerceptionReceiptVocabulary.OBJECT_EVIDENCE_FIELDS);

    private PerceptionReceiptWire() {}

    public static boolean isRecognizedEvidenceField(String key) {
        return RECOGNIZED_EVIDENCE_FIELDS.contains(key);
    }

    private static Set<String> wireCopy(Set<String> canonical) {
        return Set.copyOf(new HashSet<>(canonical));
    }
}