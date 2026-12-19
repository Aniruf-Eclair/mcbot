package mcbot.aniruf.behavior.move.receipt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MoveReceiptWireAlignmentTest {

    @Test
    public void behaviorVocabularyMatchesMcpWireSets() {
        assertNotSame(MoveReceiptVocabulary.OUTCOMES, MoveReceiptWire.OUTCOMES);
        assertNotSame(MoveReceiptVocabulary.STAGES, MoveReceiptWire.STAGES);
        assertNotSame(MoveReceiptVocabulary.STOP_REASONS, MoveReceiptWire.STOP_REASONS);
        assertEquals(MoveReceiptVocabulary.OUTCOMES, MoveReceiptWire.OUTCOMES);
        assertEquals(MoveReceiptVocabulary.STAGES, MoveReceiptWire.STAGES);
        assertEquals(MoveReceiptVocabulary.STOP_REASONS, MoveReceiptWire.STOP_REASONS);
        assertTrue(MoveReceiptWire.OUTCOMES.containsAll(MoveReceiptVocabulary.OUTCOMES));
        assertTrue(MoveReceiptVocabulary.OUTCOMES.containsAll(MoveReceiptWire.OUTCOMES));
    }
}