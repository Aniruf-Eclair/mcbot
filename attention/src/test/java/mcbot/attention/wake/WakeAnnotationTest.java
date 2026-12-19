package mcbot.attention.wake;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import mcbot.attention.exception.AttentionException;
import mcbot.attention.wake.domain.WakeSourceMetadata;
import mcbot.attention.wake.enums.WakePriority;
import org.junit.Test;

public class WakeAnnotationTest {
    @Test
    public void scansControllerClassesAndCachesMetadata() {
        WakeSourceRegistry registry = WakeSourceRegistry.scan(
                WakeTestSources.BasicController.class, WakeTestSources.ZeroLimitsController.class);
        assertEquals(3, registry.size());
        assertTrue(registry.contains("test.default"));
        assertTrue(registry.contains("test.gaze"));
        assertTrue(registry.contains("test.zero"));
        assertFalse(registry.contains("test.missing"));
        assertFalse(registry.contains(null));

        WakeSourceMetadata gaze = registry.metadata("test.gaze").orElseThrow();
        assertEquals("test.gaze", gaze.getSourceId());
        assertEquals(WakePriority.HIGH, gaze.getPriority());
        assertEquals(5, gaze.getCooldownTicks());
        assertEquals(12, gaze.getTtlTicks());

        WakeSourceMetadata defaults = registry.metadata("test.default").orElseThrow();
        assertEquals(WakePriority.NORMAL, defaults.getPriority());
        assertEquals(0, defaults.getCooldownTicks());
        assertEquals(0, defaults.getTtlTicks());

        WakeSourceMetadata zero = registry.metadata("test.zero").orElseThrow();
        assertEquals(WakePriority.URGENT, zero.getPriority());
        assertEquals(0, zero.getCooldownTicks());
        assertEquals(0, zero.getTtlTicks());
        assertTrue(registry.metadata("test.missing").isEmpty());
        assertTrue(registry.metadata(null).isEmpty());
    }

    @Test
    public void exposesUnmodifiableMetadataView() {
        WakeSourceRegistry registry = new WakeSourceRegistry(List.of(WakeTestSources.BasicController.class));
        Map<String, WakeSourceMetadata> metadata = registry.metadata();
        assertThrows(UnsupportedOperationException.class,
                () -> metadata.put("test.other", new WakeSourceMetadata()));
    }

    @Test
    public void rejectsDuplicateSourceIdEagerly() {
        AttentionException sameClass = assertThrows(AttentionException.class,
                () -> new WakeSourceRegistry(List.of(WakeTestSources.DuplicateInClassController.class)));
        assertEquals("attention.wake.duplicate_id", sameClass.getCode());
        AttentionException acrossClasses = assertThrows(AttentionException.class,
                () -> new WakeSourceRegistry(List.of(
                        WakeTestSources.BasicController.class, WakeTestSources.DuplicateOtherController.class)));
        assertEquals("attention.wake.duplicate_id", acrossClasses.getCode());
    }

    @Test
    public void rejectsBlankIdEagerly() {
        AttentionException failure = assertThrows(AttentionException.class,
                () -> new WakeSourceRegistry(List.of(WakeTestSources.BlankIdController.class)));
        assertEquals("attention.wake.blank_id", failure.getCode());
    }

    @Test
    public void rejectsNegativeCooldownAndTtlEagerly() {
        AttentionException cooldown = assertThrows(AttentionException.class,
                () -> new WakeSourceRegistry(List.of(WakeTestSources.NegativeCooldownController.class)));
        assertEquals("attention.wake.invalid_cooldown", cooldown.getCode());

        AttentionException ttl = assertThrows(AttentionException.class,
                () -> new WakeSourceRegistry(List.of(WakeTestSources.NegativeTtlController.class)));
        assertEquals("attention.wake.invalid_ttl", ttl.getCode());
    }

    @Test
    public void scansInheritedDeclarationsAndIgnoresUnannotatedControllers() {
        WakeSourceRegistry inherited = new WakeSourceRegistry(List.of(WakeTestSources.InheritedController.class));
        assertEquals(2, inherited.size());
        assertTrue(inherited.contains("test.inherited"));
        assertTrue(inherited.contains("test.child"));

        WakeSourceRegistry plain = new WakeSourceRegistry(List.of(WakeTestSources.PlainController.class));
        assertEquals(0, plain.size());
    }

    @Test
    public void rejectsNullRegistryInputsEagerly() {
        AttentionException nullList = assertThrows(AttentionException.class, () -> new WakeSourceRegistry(null));
        assertEquals("attention.wake.invalid_registry", nullList.getCode());

        java.util.ArrayList<Class<?>> withNull = new java.util.ArrayList<>();
        withNull.add(WakeTestSources.BasicController.class);
        withNull.add(null);
        AttentionException nullClass = assertThrows(AttentionException.class, () -> new WakeSourceRegistry(withNull));
        assertEquals("attention.wake.invalid_controller", nullClass.getCode());
    }
}
