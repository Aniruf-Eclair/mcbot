package mcbot.platform.api.aniruf.embodiment.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.UUID;
import mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentFailureCode;
import mcbot.platform.api.entity.EntityRef;
import org.junit.Test;

public class AnirufEmbodimentResultTest {
    @Test
    public void okCarriesBody() {
        var body = new EntityRef(UUID.randomUUID(), "minecraft:overworld");
        var result = AnirufEmbodimentResult.ok(body);
        assertTrue(result.isSuccess());
        assertEquals(body, result.getBody());
        assertNull(result.getFailureCode());
    }

    @Test
    public void failCarriesCodeAndMessage() {
        var result = AnirufEmbodimentResult.fail(AnirufEmbodimentFailureCode.SPAWN_FAILED, "boom");
        assertFalse(result.isSuccess());
        assertEquals(AnirufEmbodimentFailureCode.SPAWN_FAILED, result.getFailureCode());
        assertEquals("boom", result.getMessage());
        assertNull(result.getBody());
    }
}