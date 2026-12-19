package mcbot.aniruf.navigation;

import static mcbot.aniruf.navigation.traversal.enums.Movement.WALK;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.route.RouteQuery;
import mcbot.aniruf.navigation.route.domain.RouteStep;
import org.junit.Test;

public class RoutePathSimplifyTest {

    @Test public void convexCornerInsetUsesIndependentAxesAndPreservesChain() throws Exception {
        try (var world = new TestTerrain()) {
            var corner = new Vec3d(.5, 64, 2.5);
            var steps = List.of(
                    new RouteStep(new Vec3d(.5, 64, .5), new Vec3d(.5, 64, 1.5), WALK),
                    new RouteStep(new Vec3d(.5, 64, 1.5), corner, WALK),
                    new RouteStep(corner, new Vec3d(2.5, 64, 2.5), WALK));
            var simplified = RouteQuery.simplify(steps, world.snapshot());
            assertTrue(simplified.size() >= 2);
            for (int i = 0; i < simplified.size() - 1; i++) {
                assertEquals(simplified.get(i).getTo(), simplified.get(i + 1).getFrom());
            }
            boolean insetBend = simplified.stream()
                    .flatMap(s -> java.util.stream.Stream.of(s.getFrom(), s.getTo()))
                    .anyMatch(p -> p.x() > corner.x() + 0.05 && p.z() < corner.z() - 0.05);
            assertTrue(insetBend);
            assertFalse(simplified.stream()
                    .flatMap(s -> java.util.stream.Stream.of(s.getFrom(), s.getTo()))
                    .anyMatch(p -> Math.abs(p.x() - 0.42) < 0.02 && Math.abs(p.z() - 0.42) < 0.02));
        }
    }
}