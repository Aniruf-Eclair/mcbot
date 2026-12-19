package mcbot.platform.api.world.terrain;

import static org.junit.Assert.assertEquals;

import mcbot.common.domain.Coords;
import mcbot.common.spatial.Box3d;
import mcbot.platform.api.world.terrain.constant.TerrainLimits;
import org.junit.Test;

public class TerrainVolumesTest {
    @Test
    public void cornersAreInclusiveAndCannotOverflowIntoTheBudget() {
        var min = new Coords(-8, -8, -8);
        assertEquals(TerrainLimits.MAX_CELLS, TerrainVolumes.cellCount(min, new Coords(7, 7, 7)));
        assertEquals(0, TerrainVolumes.cellCount(min, new Coords(7, 7, 8)));
        assertEquals(0, TerrainVolumes.cellCount(min, new Coords(-9, 9, -9)));
        int low = Integer.MIN_VALUE, high = Integer.MAX_VALUE;
        var last = new Coords(high, high, high);
        assertEquals(1, TerrainVolumes.cellCount(last, last));
        assertEquals(0, TerrainVolumes.cellCount(new Coords(low, low, low), last));
    }

    @Test
    public void positiveOverlapAndDownwardProbeCountAgainstTheSameBudget() {
        var box = new Box3d(-1.25, -0.5, -1, 0, 1, 0);
        assertEquals(4, TerrainVolumes.cellCount(box, 0.5));
        assertEquals(6, TerrainVolumes.cellCount(box, 0.500001));
        assertEquals(0, TerrainVolumes.cellCount(box, (double) TerrainLimits.MAX_CELLS));
        assertEquals(0, TerrainVolumes.cellCount(box, -0.1));
        assertEquals(0, TerrainVolumes.cellCount(box, Double.NaN));
        assertEquals(0, TerrainVolumes.cellCount(box, null));
        assertEquals(0, TerrainVolumes.cellCount(new Box3d(0, 0, 0, 1, 1, Double.POSITIVE_INFINITY), 0.0));
        assertEquals(0, TerrainVolumes.cellCount(new Box3d(0, 0, 0, 1, 1, 0), 0.0));
    }
}
