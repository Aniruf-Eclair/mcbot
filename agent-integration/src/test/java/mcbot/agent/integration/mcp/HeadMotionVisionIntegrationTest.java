package mcbot.agent.integration.mcp;
import static org.junit.Assert.*;
import mcbot.attention.information.domain.VisualSample;
import org.junit.Test;
public class HeadMotionVisionIntegrationTest {
    @Test public void nullRendererRenderDoesNotThrow() {
        var vision = new AgentVision(Runnable::run, null, null, () -> 0L, null, null);
        assertNull(vision.render(new VisualSample(null, 1L, null, null, null, false, null, null, null, null), "{}", null,
                null, false, null, null));
    }
}
