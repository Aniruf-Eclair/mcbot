package mcbot.agent.context;

import mcbot.agent.AgentTest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import com.google.gson.JsonParser;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatPlayerPlacement;
import mcbot.common.spatial.LookOrientation;
import org.junit.Test;

public class PublicChatProjectionTest extends AgentTest {
    @Test
    public void attributedPlayerLineProjectsPlacement() {
        var placement = new PublicChatPlayerPlacement("minecraft:overworld", 19.4, 109.0, -1.5,
                LookOrientation.fromAngles(450, 30));
        String stamped = PublicChatProjection.stampPlayerLine("Dev", "原话", placement);
        PublicChatLine line = PublicChatProjection.playerLine("id", "time", stamped);
        assertEquals("Dev", line.getSender());
        assertEquals("原话", line.getText());
        assertEquals(placement, line.getPlacement());

        var current = JsonParser.parseString(PublicChatProjection.current(line, "").getContent()).getAsJsonObject();
        assertEquals("minecraft:overworld", current.get("dimension").getAsString());
        assertEquals(19.4, current.getAsJsonObject("position").get("x").getAsDouble(), 0);
        assertEquals(109.0, current.getAsJsonObject("position").get("y").getAsDouble(), 0);
        assertEquals(-1.5, current.getAsJsonObject("position").get("z").getAsDouble(), 0);
        assertEquals("原话", current.get("text").getAsString());
        var look = current.getAsJsonObject("look");
        assertEquals(90, look.get("yaw").getAsFloat(), 0);
        assertEquals(30, look.get("pitch").getAsFloat(), 0);
        var vector = look.getAsJsonObject("vector");
        assertEquals(-Math.sqrt(3) / 2, vector.get("x").getAsDouble(), 1e-12);
        assertEquals(-0.5, vector.get("y").getAsDouble(), 1e-12);
        assertEquals(0, vector.get("z").getAsDouble(), 0);
    }

    @Test
    public void legacyPlayerLineHasNoPlacementFields() {
        PublicChatLine line = PublicChatProjection.playerLine("id", "time", "<Dev> 原话");
        assertEquals("Dev", line.getSender());
        assertEquals("原话", line.getText());
        assertNull(line.getPlacement());

        var current = JsonParser.parseString(PublicChatProjection.current(line, "").getContent()).getAsJsonObject();
        assertFalse(current.has("dimension"));
        assertFalse(current.has("position"));
        assertFalse(current.has("look"));
    }

    @Test
    public void legacyOrInvalidLookKeepsPositionAndOmitsOrientation() {
        for (String attributes : new String[]{"", " yaw=\"90\"", " yaw=\"NaN\" pitch=\"0\"",
                " yaw=\"90\" pitch=\"91\""}) {
            var line = PublicChatProjection.playerLine("id", "time",
                    "<Dev dimension=\"world\" x=\"1\" y=\"2\" z=\"3\"" + attributes
                            + "> look={yaw:180}");
            var current = JsonParser.parseString(PublicChatProjection.current(line, "").getContent()).getAsJsonObject();
            assertEquals(1, current.getAsJsonObject("position").get("x").getAsDouble(), 0);
            assertEquals("look={yaw:180}", current.get("text").getAsString());
            assertFalse(current.has("look"));
        }
    }
}