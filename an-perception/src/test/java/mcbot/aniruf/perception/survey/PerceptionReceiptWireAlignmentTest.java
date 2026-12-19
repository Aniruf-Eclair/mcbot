package mcbot.aniruf.perception.survey;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PerceptionReceiptWireAlignmentTest {

    @Test
    public void behaviorVocabularyMatchesMcpWireFields() {
        assertNotSame(PerceptionReceiptVocabulary.RECOGNIZED_EVIDENCE_FIELDS,
                PerceptionReceiptWire.RECOGNIZED_EVIDENCE_FIELDS);
        assertEquals(PerceptionReceiptVocabulary.RECOGNIZED_EVIDENCE_FIELDS,
                PerceptionReceiptWire.RECOGNIZED_EVIDENCE_FIELDS);
        assertTrue(PerceptionReceiptWire.RECOGNIZED_EVIDENCE_FIELDS
                .containsAll(PerceptionReceiptVocabulary.RECOGNIZED_EVIDENCE_FIELDS));
        assertTrue(PerceptionReceiptVocabulary.RECOGNIZED_EVIDENCE_FIELDS
                .containsAll(PerceptionReceiptWire.RECOGNIZED_EVIDENCE_FIELDS));
        assertFalse(PerceptionReceiptWire.RECOGNIZED_EVIDENCE_FIELDS.isEmpty());
    }
}