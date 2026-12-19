package mcbot.platform.api.interact.event;

import static org.junit.Assert.assertEquals;

import java.util.UUID;
import mcbot.platform.api.entity.EntityRef;
import org.junit.Test;

public class InteractEventRecordsTest {

    @Test
    public void menuLifecycleEventsExposeActor() {
        EntityRef actor = new EntityRef(UUID.randomUUID(), "minecraft:overworld");
        MenuOpened opened = new MenuOpened(actor, "minecraft:generic_9x3", 2);
        MenuClosed closed = new MenuClosed(actor, "minecraft:generic_9x3", 2);
        assertEquals(actor, opened.actor());
        assertEquals(actor, closed.actor());
        assertEquals("minecraft:generic_9x3", opened.menuTypeKey());
        assertEquals(2, closed.containerId());
    }
}