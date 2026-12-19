package mcbot.attention.observation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.observation.domain.ObservedContact;
import mcbot.attention.observation.domain.ObservedFrame;
import mcbot.attention.observation.enums.PassiveVisualReason;
import mcbot.common.spatial.Vec3d;
import org.junit.Test;

public class PassiveVisualAttentionTest {
    private final Object binding = new Object();
    private final SubjectKey speaker = subject(1);
    private final SubjectKey other = subject(2);
    private final PassiveVisualAttention attention = new PassiveVisualAttention();

    @Test
    public void confirmedThreatPrecedesSpeakerAndStillEvidenceIsNotRepeated() {
        var frame = frame(4, Map.of(speaker, contact("minecraft:player", 3, false),
                other, contact("minecraft:zombie", 6, true)));
        var ranked = attention.select(List.of(frame), speaker.getIdentity());
        assertEquals(2, ranked.size());
        var threat = ranked.get(0);
        assertEquals(other, threat.getSubject());
        assertEquals(PassiveVisualReason.THREAT, threat.getReason());
        attention.presented(threat);
        var participant = attention.select(List.of(frame), speaker.getIdentity()).get(0);
        assertEquals(speaker, participant.getSubject());
        assertEquals(PassiveVisualReason.SPEAKER, participant.getReason());
        attention.presented(participant);
        assertTrue(attention.select(List.of(frame), speaker.getIdentity()).isEmpty());
    }

    @Test
    public void ordinarySceneRequiresPositiveMovementAndBindingChangeClearsPresentation() {
        var previous = frame(4, Map.of(other, contact("minecraft:sheep", 3, false)));
        var changed = frame(8, Map.of(other, contact("minecraft:sheep", 5, false)));
        assertTrue(attention.select(List.of(previous), speaker.getIdentity()).isEmpty());
        var focus = attention.select(List.of(previous, changed), speaker.getIdentity()).get(0);
        assertEquals(PassiveVisualReason.CHANGED_POSITION, focus.getReason());
        attention.presented(focus);
        assertTrue(attention.select(List.of(previous, changed), speaker.getIdentity()).isEmpty());

        var replacement = new ObservedFrame(new Object(), 8L, 8L, Vec3d.of(0, 0, 0),
                Map.of(other, contact("minecraft:sheep", 5, true)));
        assertEquals(PassiveVisualReason.THREAT, attention.select(List.of(replacement), null).get(0).getReason());
    }

    private ObservedFrame frame(long tick, Map<SubjectKey, ObservedContact> contacts) {
        return new ObservedFrame(binding, tick, tick, Vec3d.of(0, 0, 0), contacts);
    }

    private static SubjectKey subject(int id) {
        return new SubjectKey("world", new UUID(0, id), null);
    }

    private static ObservedContact contact(String type, double distance, boolean threat) {
        return new ObservedContact(type, Vec3d.of(distance, 0, 0), threat);
    }
}
