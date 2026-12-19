package mcbot.aniruf.perception.events;

import static org.junit.Assert.*;

import java.util.UUID;
import mcbot.aniruf.perception.events.enums.SoundKind;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.server.perception.domain.PerceptionFact.Pose;
import mcbot.platform.api.server.perception.domain.PerceptionFact.Sound;
import org.junit.Test;

public class SoundClassificationTest {
    private final Pose pose = new Pose(new AnirufRef(new EntityRef(UUID.randomUUID(), "minecraft:overworld")),
            1L, new VecCoords(0, 0, 0), 0f, 0f);

    @Test
    public void classifiesStepFootstepsAndGameStepFlag() {
        assertEquals(SoundKind.STEP, SoundClassification.kind(new Sound(pose, "step", null, origin(), 16., true, null)));
        assertEquals(SoundKind.STEP, SoundClassification.kind(
                new Sound(pose, "minecraft:entity.player.step", null, origin(), 16., false, "player")));
        assertEquals(SoundKind.STEP, SoundClassification.kind(
                new Sound(pose, "footstep", null, origin(), 16., false, null)));
    }

    @Test
    public void loopCategoriesAndRainWeatherUseSourceCategory() {
        assertEquals(SoundKind.LOOP, SoundClassification.kind(
                new Sound(pose, "minecraft:ambient.cave", null, origin(), 16., false, "ambient")));
        assertEquals(SoundKind.LOOP, SoundClassification.kind(
                new Sound(pose, "minecraft:music.disk.13", null, origin(), 16., false, "record")));
        assertEquals(SoundKind.LOOP, SoundClassification.kind(
                new Sound(pose, "minecraft:weather.rain", null, origin(), 16., false, "weather")));
        assertEquals(SoundKind.TRANSIENT, SoundClassification.kind(
                new Sound(pose, "minecraft:entity.lightning_bolt.thunder", null, origin(), 16., false, "weather")));
    }

    @Test
    public void transientDoorWithoutLoopCategoryScoresAsTransient() {
        assertEquals(SoundKind.TRANSIENT, SoundClassification.kind(new Sound(pose,
                "minecraft:block.wooden_door.open", null, origin(), 16., false, "block")));
    }

    @Test
    public void nullSourceFallsBackToKeyPrefixRules() {
        assertEquals(SoundKind.LOOP, SoundClassification.kind(
                new Sound(pose, "ambient.cave", null, origin(), 16., false, null)));
        assertEquals(SoundKind.TRANSIENT, SoundClassification.kind(
                new Sound(pose, "minecraft:block.wooden_door.open", null, origin(), 16., false, null)));
    }

    private static VecCoords origin() {
        return new VecCoords(0, 0, 0);
    }
}