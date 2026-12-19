package mcbot.agent.testsupport;

import mcbot.agent.tool.port.PerceptionReceiptShape;
import mcbot.aniruf.perception.survey.PerceptionReceiptWire;

/** Test-only perception receipt shape from {@code an-perception}. */
final class TestPerceptionReceiptShape implements PerceptionReceiptShape {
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