package mcbot.aniruf.experience.catalog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import mcbot.common.aniruf.AnirufParam;
import mcbot.common.aniruf.AnirufResult;
import mcbot.aniruf.experience.catalog.domain.TopicParam;
import mcbot.aniruf.experience.catalog.domain.TopicResult;
import mcbot.aniruf.experience.catalog.enums.TopicStatus;
import org.junit.Test;

public class TopicContractTest {

    @Test
    public void topicParamExtendsAnirufParamAndSupportsConstructors() {
        assertTrue(AnirufParam.class.isAssignableFrom(TopicParam.class));

        TopicParam empty = new TopicParam();
        assertNull(empty.getTopic());
        assertNull(empty.getTimestamp());

        TopicParam full = new TopicParam("edge_movement");
        assertEquals("edge_movement", full.getTopic());
        assertNull(full.getTimestamp());
    }

    @Test
    public void topicResultExtendsAnirufResultAndSupportsConstructors() {
        assertTrue(AnirufResult.class.isAssignableFrom(TopicResult.class));

        TopicResult empty = new TopicResult();
        assertNull(empty.getStatus());
        assertNull(empty.getTopic());
        assertNull(empty.getText());
        assertNull(empty.getTimestamp());

        TopicResult full = new TopicResult(TopicStatus.FOUND, "edge_movement", "note body");
        assertEquals(TopicStatus.FOUND, full.getStatus());
        assertEquals("edge_movement", full.getTopic());
        assertEquals("note body", full.getText());
        assertNull(full.getTimestamp());
    }

    @Test
    public void topicStatusDefinesFourOutcomes() {
        assertEquals(4, TopicStatus.values().length);
        assertEquals(TopicStatus.FOUND, TopicStatus.valueOf("FOUND"));
        assertEquals(TopicStatus.NOT_FOUND, TopicStatus.valueOf("NOT_FOUND"));
        assertEquals(TopicStatus.INVALID_TOPIC, TopicStatus.valueOf("INVALID_TOPIC"));
        assertEquals(TopicStatus.UNAVAILABLE, TopicStatus.valueOf("UNAVAILABLE"));
    }
}