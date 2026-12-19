package mcbot.agent.integration.perception;

import mcbot.agent.tool.port.PerceptionReceiptShape;
import mcbot.aniruf.perception.survey.PerceptionReceiptWire;

public final class IntegrationPerceptionReceiptShape implements PerceptionReceiptShape {
    @Override
    public boolean isRecognizedEvidenceField(String key) {
        return PerceptionReceiptWire.isRecognizedEvidenceField(key);
    }

    @Override
    public boolean isArrayEvidenceField(String key) {
        return PerceptionReceiptWire.ARRAY_EVIDENCE_FIELDS.contains(key);
    }

    @Override
    public boolean isObjectEvidenceField(String key) {
        return PerceptionReceiptWire.OBJECT_EVIDENCE_FIELDS.contains(key);
    }
}