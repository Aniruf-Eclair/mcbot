package mcbot.platform.api.server.event;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.UUID;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.player.PlayerRef;
import org.junit.Test;

public class ServerEventRecordsTest {

    @Test
    public void lifecycleEventsExposeExpectedPayloads() {
        PlayerRef player = new PlayerRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld"));
        assertSame(player, new PlayerJoined(player).player());
        assertSame(player, new PlayerLeft(player).player());
        assertEquals(ServerReady.class, new ServerReady().getClass());
        assertEquals(ServerStopping.class, new ServerStopping().getClass());
    }
}