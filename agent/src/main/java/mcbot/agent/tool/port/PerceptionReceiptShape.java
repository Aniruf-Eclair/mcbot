package mcbot.agent.tool.port;

/** Recognized perception receipt root fields for agent-side structural validation. */
public interface PerceptionReceiptShape {
    boolean isRecognizedEvidenceField(String key);

    boolean isArrayEvidenceField(String key);

    boolean isObjectEvidenceField(String key);
}