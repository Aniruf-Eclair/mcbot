package mcbot.forge.entity.vision;

import static org.junit.Assert.*;

import com.mojang.blaze3d.pipeline.RenderTarget;
import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.imageio.ImageIO;
import mcbot.aniruf.vision.AnirufVisionQueries;
import mcbot.common.domain.VecCoords;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionCaptureParam;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.Test;

/** Synthetic color, object ID and depth attachments test the actual readback processing without a GPU or a game. */
public class ForgeVisionCaptureTest {
    private static final EntityRef EYE = new EntityRef(UUID.randomUUID(), "minecraft:overworld");
    private static final EntityRef MOB = new EntityRef(UUID.randomUUID(), EYE.dimensionKey());
    private static final VisionCaptureParam REQUEST = new VisionCaptureParam(EYE, 193, 127);
    private static final AABB BOX = new AABB(-0.5, -0.8, -5.5, 0.5, 0.8, -4.5);
    private static final Matrix4f CLIP = new Matrix4f().setPerspective(1.2f, 193f / 127, 0.05f, 512);

    private static ForgeVisionImage frame(float distance) {
        var frame = new ForgeVisionImage(REQUEST, 120, new Vec3(1, 2, 3), 180, 0, CLIP);
        frame.depth = new float[frame.color.length];
        Arrays.fill(frame.depth, (CLIP.transformProject(new Vector3f(0, 0, -distance)).z + 1) / 2);
        frame.color[0] = 0x223344;
        frame.color[126 * 193] = 0x556677;
        return frame;
    }

    @Test
    public void exactSizeOrientationVisibleMarkAndMeasuredArrow() throws Exception {
        var capture = new ForgeVisionCapture(true);
        var result = AnirufVisionQueries.screenshot(capture, REQUEST);
        assertFalse(result.isDone());
        assertTrue(capture.capture(REQUEST).isCompletedExceptionally());
        var renderThread = Thread.currentThread();
        capture.renderNext(param -> {
            assertSame(REQUEST, param);
            var frame = frame(5);
            frame.sample(MOB, "minecraft:sheep", BOX, new Vec3(0.075, 0, 0));
            return () -> {
                assertNotSame(renderThread, Thread.currentThread());
                return frame.encode();
            };
        });
        var screenshot = result.get(5, TimeUnit.SECONDS);
        assertEquals(EYE, screenshot.getObserver());
        assertEquals(new VecCoords(1, 2, 3), screenshot.getEye());
        assertEquals(120, screenshot.getClientGameTime().longValue());
        assertEquals(1, screenshot.getMarks().size());
        var mark = screenshot.getMarks().get(0);
        assertEquals(MOB, mark.getEntity());
        assertNull(mark.getVisiblePixels());
        assertNull(mark.getRenderedOrigin());
        assertNull(mark.getThreat());
        assertNull(screenshot.getThreatGameTime());
        assertEquals(1, mark.getNumber().intValue());
        assertEquals(96, mark.getPixelX().intValue());
        assertEquals(63, mark.getPixelY().intValue());
        assertEquals(new VecCoords(0.075, 0, 0), mark.getVelocity());
        var png = ImageIO.read(new ByteArrayInputStream(screenshot.getPng()));
        assertEquals(193, png.getWidth());
        assertEquals(127, png.getHeight());
        assertEquals(0x223344, png.getRGB(0, 126) & 0xffffff);
        assertEquals(0x556677, png.getRGB(0, 0) & 0xffffff);
        assertEquals(0xffff00, png.getRGB(102, 63) & 0xffffff);
        assertEquals(0, png.getRGB(90, 63) & 0xffffff);
    }

    @Test
    public void occluderBackgroundAndRearHemisphereAreNotMarked() {
        for (float depth : new float[]{2, 10, 5}) {
            var frame = frame(depth);
            frame.sample(MOB, "minecraft:sheep", depth == 5 ? BOX.move(0, 0, 10) : BOX, Vec3.ZERO);
            assertTrue(frame.encode().getMarks().isEmpty());
        }
    }

    @Test
    public void partiallyVisibleStationaryEntityHasNoMotionArrow() throws Exception {
        var frame = frame(5);
        frame.depth[63 * 193 + 96] = 0;
        frame.sample(MOB, "minecraft:sheep", BOX, Vec3.ZERO);
        var screenshot = frame.encode();
        var mark = screenshot.getMarks().get(0);
        assertNotEquals(96, mark.getPixelX().intValue());
        assertEquals(new VecCoords(0, 0, 0), mark.getVelocity());
        var png = ImageIO.read(new ByteArrayInputStream(screenshot.getPng()));
        for (int y = 0; y < png.getHeight(); y++) {
            for (int x = 0; x < png.getWidth(); x++) {
                assertNotEquals(0xffff00, png.getRGB(x, y) & 0xffffff);
            }
        }
    }

    @Test
    public void cameraRotationTransformsVelocityWithoutChangingWorldVector() throws Exception {
        var clip = new Matrix4f(CLIP).rotateY((float) Math.PI);
        var frame = new ForgeVisionImage(REQUEST, 0, Vec3.ZERO, 0, 0, clip);
        frame.depth = new float[frame.color.length];
        Arrays.fill(frame.depth, (clip.transformProject(new Vector3f(0, 0, 5)).z + 1) / 2);
        frame.sample(MOB, "minecraft:sheep", BOX.move(0, 0, 10), new Vec3(1, 0, 0));
        var result = frame.encode();
        assertEquals(new VecCoords(1, 0, 0), result.getMarks().get(0).getVelocity());
        var png = ImageIO.read(new ByteArrayInputStream(result.getPng()));
        assertEquals(0xffff00, png.getRGB(90, 63) & 0xffffff);
        assertEquals(0, png.getRGB(102, 63) & 0xffffff);
    }

    @Test
    public void failedPassUnbindsItsTemporaryTarget() {
        RenderTarget target = new RenderTarget(true) {};
        assertNull(ForgeVisionCamera.target());
        assertThrows(ForgeException.class, () -> ForgeVisionCamera.renderTo(target, () -> {
            assertSame(target, ForgeVisionCamera.target());
            throw ForgeException.invalidState("render failed");
        }));
        assertNull(ForgeVisionCamera.target());
    }

    @Test
    public void rejectsInvalidSizeOrMissingRendererAndReleasesFailedRequests() {
        assertTrue(new ForgeVisionCapture(false).capture(REQUEST).isCompletedExceptionally());
        var capture = new ForgeVisionCapture(true);
        for (var width : new Integer[]{null, 0, -1, Integer.MAX_VALUE}) {
            var result = capture.capture(new VisionCaptureParam(EYE, width, 127));
            assertTrue(result.isCompletedExceptionally());
            var failure = assertThrows(CompletionException.class, result::join);
            assertEquals(ForgeException.INVALID_ARGUMENT, ((ForgeException) failure.getCause()).getCode());
        }
        var missing = capture.capture(REQUEST);
        capture.renderNext(param -> { throw ForgeException.invalidState("not tracked"); });
        assertTrue(missing.isCompletedExceptionally());
        var cancelled = capture.capture(REQUEST);
        assertTrue(cancelled.cancel(false));
        var rendered = new AtomicBoolean();
        capture.renderNext(param -> { rendered.set(true); return () -> null; });
        assertFalse(rendered.get());
        var pending = capture.capture(REQUEST);
        assertFalse(pending.isDone());
        capture.close();
        assertTrue(pending.isCompletedExceptionally());
        assertTrue(capture.capture(REQUEST).isCompletedExceptionally());
    }

    private static void rectangle(ForgeVisionImage frame, int id, int x, int y, int w, int h, int rgb) {
        for (int row = y; row < y + h; row++) {
            int start = (126 - row) * 193 + x;
            Arrays.fill(frame.ids, start, start + w, id == 0 ? 0 : 0xffad0000 | id);
            Arrays.fill(frame.color, start, start + w, rgb);
        }
    }

    @Test
    public void frameIdsResolveOverlappingMeshesAndRedFollowsServerIntentOnly() throws Exception {
        // Same type and identical bounding boxes. Only the ID attachment separates these surfaces.
        var other = new EntityRef(UUID.randomUUID(), EYE.dimensionKey());
        var hidden = new EntityRef(UUID.randomUUID(), EYE.dimensionKey());
        var frame = frame(5);
        Arrays.fill(frame.color, 0x53684d);
        frame.ids = new int[frame.color.length];
        int ordinary = frame.sample(MOB, "minecraft:zombie", BOX, Vec3.ZERO);
        int direct = frame.sample(other, "minecraft:zombie", BOX, new Vec3(0.1, 0, 0));
        frame.sample(hidden, "minecraft:zombie", BOX, Vec3.ZERO);
        rectangle(frame, ordinary, 76, 42, 24, 48, 0x507898);
        rectangle(frame, direct, 88, 42, 16, 48, 0x95745e);
        rectangle(frame, 0, 100, 42, 4, 48, 0x53684d);
        var result = frame.encode(visible -> {
            assertEquals(List.of(MOB, other), visible);
            return new ForgeVisionThreats(121L, Map.of(MOB, false, other, true));
        });
        assertFalse(result.isTruncated());
        assertEquals(Long.valueOf(121), result.getThreatGameTime());
        assertEquals(2, result.getMarks().size());
        var first = result.getMarks().get(0);
        var second = result.getMarks().get(1);
        assertEquals(Integer.valueOf(1), first.getNumber());
        assertEquals(other, first.getEntity());
        assertEquals(Boolean.TRUE, first.getThreat());
        assertEquals(Integer.valueOf(12 * 48), first.getVisiblePixels());
        assertEquals(MOB, second.getEntity());
        assertEquals(Boolean.FALSE, second.getThreat());
        assertEquals(Integer.valueOf(12 * 48), second.getVisiblePixels());
        var image = ImageIO.read(new ByteArrayInputStream(result.getPng()));
        assertEquals(0xff0000, image.getRGB(99, 80) & 0xffffff);
        assertEquals(0x53684d, image.getRGB(100, 80) & 0xffffff);
        assertEquals(0xffffff, image.getRGB(76, 80) & 0xffffff);
        assertEquals(0xff0000, image.getRGB(first.getPixelX() + 4, first.getPixelY()) & 0xffffff);
        int red = 0, black = 0;
        for (int x = 0; x < image.getWidth(); x++) {
            int color = image.getRGB(x, 23) & 0xffffff;
            if (color == 0xc40000) red++;
            if (color == 0) black++;
        }
        assertTrue(red > 10 && black > 10);
    }

    @Test
    public void missingIdDoesNotFallBackToNearbyBoundingBox() {
        var frame = frame(5);
        frame.ids = new int[frame.color.length];
        // The surface has the right depth, but belongs to neither of these entities.
        Arrays.fill(frame.ids, 0xffad00ff);
        frame.sample(MOB, "minecraft:sheep", BOX, Vec3.ZERO);
        assertTrue(frame.encode().getMarks().isEmpty());
    }

    @Test
    public void visibleAnchorCannotLandInAnOccludedGapAndStandingThreatKeepsRedPixels() throws Exception {
        var frame = frame(5);
        frame.ids = new int[frame.color.length];
        int id = frame.sample(MOB, "minecraft:wolf", BOX, Vec3.ZERO);
        rectangle(frame, id, 32, 60, 6, 15, 0x888888);
        rectangle(frame, id, 52, 60, 6, 15, 0x888888);
        var result = frame.encode(visible -> new ForgeVisionThreats(120L, Map.of(MOB, true)));
        var mark = result.getMarks().get(0);
        assertEquals(Integer.valueOf(180), mark.getVisiblePixels());
        assertArrayEquals(CLIP.get(new float[16]), result.getWorldToClip(), 0f);
        assertEquals(new VecCoords(1, 1.2, -2), mark.getRenderedOrigin());
        assertEquals(new VecCoords(1, 2, -2), mark.getRenderedCenter());
        assertTrue(mark.getPixelX() == 37 || mark.getPixelX() == 52);
        var png = ImageIO.read(new ByteArrayInputStream(result.getPng()));
        assertEquals(0xff0000, png.getRGB(32, 64) & 0xffffff);
        assertEquals(0, png.getRGB(44, 64) & 0xffffff);
    }

    @Test
    public void noRoomForALabelDoesNotInventAReference() {
        var frame = new ForgeVisionImage(new VisionCaptureParam(EYE, 7, 5), 100, Vec3.ZERO, 0, 0, CLIP);
        frame.ids = new int[35];
        frame.ids[2] = 0xffad0001;
        frame.sample(MOB, "minecraft:sheep", BOX, Vec3.ZERO);
        var shot = frame.encode();
        assertTrue(shot.isTruncated());
        assertTrue(shot.getMarks().isEmpty());
    }

    @Test public void customPainterSeesTopLeftPixelsRenumberedAfterThreatSort() throws Exception {
        var request = new VisionCaptureParam(EYE, 193, 127);
        var other = new EntityRef(UUID.randomUUID(), EYE.dimensionKey());
        request.setPainter((image, owners, marks, eye, matrix, tick, yaw, pitch, layout) -> {
            assertEquals(other, marks.get(0).getEntity());
            assertEquals("尸壳", marks.get(0).getChineseType());
            assertNull(marks.get(1).getChineseType());
            assertEquals(1, owners[22 * 193 + 101]);
            assertEquals(2, owners[32 * 193 + 44]);
            assertEquals(0, owners[22 * 193 + 100]);
            assertEquals(0xff012345, image.getRGB(44, 32));
            image.setRGB(31, 15, 0x56789a);
            return Map.of(1, new java.awt.Rectangle(31, 15, 1, 1));
        });
        var frame = new ForgeVisionImage(request, 120, Vec3.ZERO, 180, 0, CLIP);
        frame.sample(MOB, "minecraft:sheep", BOX, Vec3.ZERO);
        frame.sample(other, "minecraft:husk", BOX, Vec3.ZERO);
        frame.ids = new int[frame.color.length];
        frame.color[(126 - 32) * 193 + 44] = 0x012345;
        frame.ids[(126 - 32) * 193 + 44] = 0xffad0001;
        frame.ids[(126 - 22) * 193 + 101] = 0xffad0002;
        var shot = frame.encode(v -> new ForgeVisionThreats(120L, Map.of(other, true)), Map.of("minecraft:husk", "尸壳"));
        var image = ImageIO.read(new ByteArrayInputStream(shot.getPng()));
        assertEquals(0xff56789a, image.getRGB(31, 15));
        assertEquals(0xff012345, image.getRGB(44, 32));
        assertEquals(2, shot.getMarks().size());
        assertEquals(List.of(1), List.copyOf(shot.getLabelBounds().keySet()));
    }

    @Test
    public void failedPainterDoesNotFallBackToLegacyYellowArrows() throws Exception {
        var request = new VisionCaptureParam(EYE, 193, 127);
        request.setDeliverWidth(96);
        request.setDeliverHeight(64);
        request.setPainter((image, owners, marks, eye, matrix, tick, yaw, pitch, layout) -> {
            throw new IllegalStateException("paint failed");
        });
        var frame = new ForgeVisionImage(request, 120, Vec3.ZERO, 180, 0, CLIP);
        int id = frame.sample(MOB, "minecraft:wolf", BOX, new Vec3(0.2, 0, 0));
        frame.ids = new int[frame.color.length];
        frame.color[(126 - 32) * 193 + 44] = 0x888888;
        frame.ids[(126 - 32) * 193 + 44] = 0xffad0000 + id;
        var shot = frame.encode(v -> new ForgeVisionThreats(120L, Map.of(MOB, true)));
        assertEquals(1, shot.getMarks().size());
        assertTrue(shot.getLabelBounds().isEmpty());
        var image = ImageIO.read(new ByteArrayInputStream(shot.getPng()));
        assertEquals(96, image.getWidth());
        int yellow = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getRGB(x, y) & 0xffffff) == 0xffff00) yellow++;
            }
        }
        assertEquals(0, yellow);
    }
}
