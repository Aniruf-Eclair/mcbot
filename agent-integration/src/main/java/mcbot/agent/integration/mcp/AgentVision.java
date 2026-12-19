package mcbot.agent.integration.mcp;

import static mcbot.common.information.enums.ParamTag.*;

import com.google.gson.JsonObject;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import mcbot.agent.integration.mcp.domain.PassiveImage;
import mcbot.agent.provider.domain.ModelImage;
import mcbot.agent.runtime.domain.ToolImage;
import mcbot.aniruf.vision.AnirufVisionQueries;
import mcbot.attention.algorithm.spatial.MotionForecast;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.information.domain.VisualSample;
import mcbot.attention.observation.SightWindow;
import mcbot.attention.observation.domain.PassiveVisualFocus;
import mcbot.attention.observation.enums.PassiveVisualReason;
import mcbot.attention.visual.ForecastOverlay;
import mcbot.attention.visual.VisualCoverage;
import mcbot.attention.visual.encoding.VisualEncoding;
import mcbot.attention.visual.encoding.domain.VisualTarget;
import mcbot.attention.visual.domain.PixelEvidence;
import mcbot.attention.visual.domain.VisualTiming;
import mcbot.common.domain.VecCoords;
import mcbot.common.spatial.Vec3d;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.mcp.wire.ModJson;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.entity.EntityRead;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.vision.VisionCapture;
import mcbot.platform.api.entity.vision.domain.VisionCaptureMark;
import mcbot.platform.api.entity.vision.domain.VisionCaptureParam;
import mcbot.platform.api.entity.vision.domain.VisionCaptureResult;
import org.slf4j.LoggerFactory;

/** One world's optional image source. Only the query worker waits. Neither game thread waits for the other. */
@RequiredArgsConstructor
public final class AgentVision {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(AgentVision.class);
    private static final int WIDTH = 512, HEIGHT = 288;
    private static final int DELIVER_WIDTH = ObservationVisionEncode.ordinaryDeliverWidth();
    private static final int DELIVER_HEIGHT = ObservationVisionEncode.ordinaryDeliverHeight();
    private static final int MAX_AGE = 8;
    private final Executor server;
    private final AnirufSession session;
    private final EntityRead entities;
    private final LongSupplier serverTick;
    private final VisionCapture capture;
    private final IdleVision passive;

  @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public IdleVision idleVision() { return passive; }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    Object sightBinding() { return session == null ? null : session.bound().orElse(null); }

    boolean sessionPresent() { return session != null; }

    /** Live server tick translated into the world clock of the current binding. Not the stored frame. */
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    Long requestWorldTick(@InfoParam(ParamTag.EVIDENCE) IdleVision idle) {
        if (serverTick == null) return null;
        long serverNow = serverTick.getAsLong();
        if (idle == null) return serverNow;
        var frames = session != null ? idle.history.snapshot(sightBinding()) : idle.history.snapshot();
        if (frames.isEmpty()) return serverNow;
        var last = frames.get(frames.size() - 1);
        if (last.getTick() == null || last.getWorldTick() == null) return serverNow;
        return last.getWorldTick() + (serverNow - last.getTick());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    ToolImage render(@InfoParam(ParamTag.EVIDENCE) VisualSample sample, @InfoParam(ParamTag.RESULT) String receipt,
            VisualCoverage coverage) {
        return render(sample, receipt, coverage, null, false, null, null);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    ToolImage render(@InfoParam(ParamTag.EVIDENCE) VisualSample sample, @InfoParam(ParamTag.RESULT) String receipt,
            VisualCoverage coverage, ObservationRequestVision association, boolean structuredFirst,
            ObservationFactProjection.Snapshot structuredFacts, ObservationLoadoutProjection.Snapshot loadout) {
        if (!(sample.getBinding() instanceof AnirufRef self)) return null;
        var overlay = loadout == null ? null : loadout.overlay();
        var snapshot = capture(self, association, structuredFirst, overlay, Set.of());
        if (snapshot == null) return null;
        if (association != null) bindReferenceIfReady(sample, snapshot, association, structuredFacts);
        if (!VisualCoverage.aligned(sample, snapshot.getEye(), snapshot.getYaw(), snapshot.getPitch()))
            return fallback("capture_pose");
        if (structuredFirst) return null;
        var timing = verify("verification", () -> {
            var current = current(self, sample.getTick(), snapshot);
            var view = current == null ? null : current.view().orElse(null);
            if (view == null || !VisualCoverage.aligned(sample, view.eyePosition(), view.yaw(), view.pitch())) return null;
            long age = serverTick.getAsLong() - sample.getTick();
            long now = current.placement().worldGameTime();
            var history = passive.history.snapshot(self);
            if (!history.isEmpty()) {
                var last = history.get(history.size() - 1);
                long elapsed = now - last.getWorldTick();
                if (elapsed < 0 || elapsed > SightWindow.INTERVAL || age > SightWindow.INTERVAL
                        || elapsed != sample.getTick() + age - last.getTick()
                        || Math.abs(now - snapshot.getClientGameTime()) > SightWindow.INTERVAL) history = List.of();
            }
            return new VisualTiming(now - age, history);
        });
        if (timing == null) return null;
        try {
            var paired = pair(sample, snapshot, receipt, timing, coverage);
            return paired == null ? fallback("receipt_alignment") : paired;
        } catch (RuntimeException invalidEvidence) {
            return fallback("receipt_projection");
        }
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    PassiveImage passiveImage(@InfoParam({ParamTag.PARTICIPANT, ParamTag.IDENTITY}) UUID speaker,
            @InfoParam(ParamTag.EVIDENCE) ObservationRequestVision association) {
        var candidates = passive.select(speaker);
        if (candidates.isEmpty()) return null;
        var observed = candidates.get(0).getFrame();
        if (!(observed.getBinding() instanceof AnirufRef self)) return null;
        if (verify("passive_preflight", () -> {
            long age = serverTick.getAsLong() - observed.getTick();
            return session.bound().orElse(null) == self && age >= 0 && age <= SightWindow.INTERVAL + 1
                    ? Boolean.TRUE : null;
        }) == null) return null;
        Set<SubjectKey> focusSubjects = candidates.stream()
                .filter(focus -> focus.getReason() != PassiveVisualReason.THREAT)
                .map(PassiveVisualFocus::getSubject)
                .collect(Collectors.toSet());
        var frame = capture(self, association, false, null, focusSubjects);
        if (frame == null) return null;
        if (frame.getEye() == null || vector(frame.getEye()).distanceTo(observed.getEye()) > 1) {
            LOG.debug("attention_image fallback=passive_pose");
            return null;
        }
        var confirmed = new ArrayList<PassiveVisualFocus>();
        var subjects = new StringJoiner("，");
        for (var focus : candidates) {
            if (!self.dimensionKey().equals(focus.getSubject().getDimension())) continue;
            var mark = passiveMark(focus, frame);
            if (mark == null) continue;
            confirmed.add(focus);
            subjects.add("图内编号" + mark.getNumber() + "是" + switch (focus.getReason()) {
                case THREAT -> "当前确认的直接威胁";
                case SPEAKER -> "本轮发言者";
                case CHANGED_POSITION -> "最近观察到位置明显变化的对象";
            });
        }
        if (confirmed.isEmpty()) {
            LOG.debug("attention_image fallback=passive_subject_not_confirmed");
            return null;
        }
        var validated = verify("verification", () -> {
            var entity = current(self, observed.getTick(), frame);
            var view = entity == null ? null : entity.view().orElse(null);
            if (view == null || !VisualCoverage.aligned(frame.getEye(), frame.getYaw(), frame.getPitch(),
                    view.eyePosition(), view.yaw(), view.pitch())) return null;
            long elapsed = entity.placement().worldGameTime() - observed.getWorldTick();
            return elapsed == serverTick.getAsLong() - observed.getTick() ? Boolean.TRUE : null;
        });
        if (validated == null) return null;
        String caption = "被动观察的伙伴视野，世界刻=" + frame.getClientGameTime() + "。" + subjects
                + "。编号仅用于读图，没有操作引用。" + legend(frame)
                + (frame.isTruncated() || frame.getLabelBounds() != null
                        && frame.getLabelBounds().size() < frame.getMarks().size() ? "标记不全。" : "");
        return new PassiveImage(new ModelImage(frame.getPng(), caption), List.copyOf(confirmed));
    }

    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void presented(@InfoParam(ParamTag.EVIDENCE) List<PassiveVisualFocus> focuses) {
        focuses.forEach(passive::presented);
        LOG.debug("attention_image passive_reasons={}", focuses.stream().map(PassiveVisualFocus::getReason).toList());
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private static VisionCaptureMark passiveMark(@InfoParam(ParamTag.EVIDENCE) PassiveVisualFocus focus,
            @InfoParam(ParamTag.EVIDENCE) VisionCaptureResult frame) {
        var key = focus.getSubject();
        var matches = frame.getMarks().stream()
                .filter(mark -> key.getDimension().equals(mark.getEntity().dimensionKey())
                        && key.getIdentity().equals(mark.getEntity().uuid())).toList();
        if (matches.size() != 1) return null;
        var mark = matches.get(0);
        if (!hasLabelAndPixels(frame, mark)
                || frame.getMarks().stream().filter(row -> mark.getNumber().equals(row.getNumber())).count() != 1
                || focus.getReason() == PassiveVisualReason.THREAT && !Boolean.TRUE.equals(mark.getThreat())
                || !focus.getFrame().getContacts().get(key).getType().equals(mark.getTypeKey())) return null;
        var evidence = new PixelEvidence(key, mark.getTypeKey(), mark.getVisiblePixels(), mark.getThreat(),
                frame.getThreatGameTime(), frame.getClientGameTime(), focus.getFrame().getWorldTick());
        return VisualCoverage.reliable(evidence) ? mark : null;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private VisionCaptureResult capture(@InfoParam(ParamTag.SUBJECT) AnirufRef self) {
        return capture(self, null, false, null, Set.of());
    }

    private VisionCaptureResult capture(@InfoParam(ParamTag.SUBJECT) AnirufRef self,
            ObservationRequestVision association, boolean structuredFirst,
            mcbot.platform.api.entity.vision.domain.VisionInventoryOverlay overlay, Set<SubjectKey> highAttention) {
        CompletableFuture<VisionCaptureResult> pending = null;
        boolean watched = false;
        try {
            var request = headMotionRequest(self, overlay, highAttention == null ? Set.of() : highAttention);
            pending = AnirufVisionQueries.screenshot(capture, request);
            if (association != null) association.noteOrdinaryCaptureStarted(pending, structuredFirst);
            if (association != null && passive != null) {
                passive.watch(association);
                watched = true;
            }
            var frame = association == null ? pending.get(550, TimeUnit.MILLISECONDS)
                    : association.awaitOrdinaryCapture(pending, structuredFirst);
            if (association != null && frame != null) association.noteCaptureCompleted(frame);
            if (frame == null || !self.entity().equals(frame.getObserver()) || frame.getClientGameTime() == null
                    || frame.getClientGameTime() < 0 || !pngMatches(frame) || frame.getMarks() == null
                    || frame.getMarks().stream().anyMatch(mark -> mark == null || mark.getEntity() == null
                            || mark.getNumber() == null || mark.getPixelX() == null || mark.getPixelY() == null)) {
                fallback("capture_evidence");
                return null;
            }
            return frame;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            fallback("capture_interrupted");
        } catch (TimeoutException timeout) {
            fallback("capture_timeout");
        } catch (ExecutionException | RuntimeException unavailable) {
            fallback("capture_unavailable");
        } finally {
            if (watched) passive.unwatch(association);
            if (pending != null && !pending.isDone()) pending.cancel(false);
        }
        return null;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private <T> T verify(String phase, Supplier<T> check) {
        CompletableFuture<T> pending = null;
        try {
            pending = CompletableFuture.supplyAsync(check, server);
            var result = pending.get(150, TimeUnit.MILLISECONDS);
            if (result == null) fallback(phase + "_stale_or_unbound");
            return result;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            fallback(phase + "_interrupted");
        } catch (TimeoutException timeout) {
            fallback(phase + "_timeout");
        } catch (ExecutionException | RuntimeException unavailable) {
            fallback(phase + "_unavailable");
        } finally {
            if (pending != null && !pending.isDone()) pending.cancel(false);
        }
        return null;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private EntitySnapshot current(@InfoParam(ParamTag.SUBJECT) AnirufRef self,
            @InfoParam(ParamTag.SAMPLE_TICK) long observed, @InfoParam(ParamTag.EVIDENCE) VisionCaptureResult frame) {
        if (session.bound().orElse(null) != self) return null;
        long age = serverTick.getAsLong() - observed;
        if (age < 0 || age > MAX_AGE) return null;
        var entity = entities.read(self.entity());
        if (entity == null || !entity.alive() || !self.entity().equals(entity.ref())) return null;
        long now = entity.placement().worldGameTime();
        return now >= age && Math.abs(now - frame.getClientGameTime()) <= MAX_AGE ? entity : null;
    }

    private static ToolImage fallback(String reason) {
        LOG.debug("attention_image fallback={}", reason);
        return null;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static boolean pngMatches(@InfoParam(ParamTag.EVIDENCE) VisionCaptureResult frame) {
        byte[] png = frame.getPng();
        if (png == null || png.length < 24 || frame.getWidth() != DELIVER_WIDTH || frame.getHeight() != DELIVER_HEIGHT)
            return false;
        var header = ByteBuffer.wrap(png);
        return header.getLong() == 0x89504E470D0A1A0AL && header.getInt(16) == DELIVER_WIDTH
                && header.getInt(20) == DELIVER_HEIGHT;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private static VisionCaptureParam headMotionRequest(AnirufRef self,
            mcbot.platform.api.entity.vision.domain.VisionInventoryOverlay overlay, Set<SubjectKey> highAttention) {
        var request = new VisionCaptureParam(self.entity(), WIDTH, HEIGHT);
        request.setDeliverWidth(DELIVER_WIDTH);
        request.setDeliverHeight(DELIVER_HEIGHT);
        request.setReferenceDeliverWidth(ObservationVisionEncode.referenceDeliverWidth());
        request.setReferenceDeliverHeight(ObservationVisionEncode.referenceDeliverHeight());
        request.setInventoryOverlay(overlay);
        Set<SubjectKey> subjects = highAttention == null ? Set.of() : Set.copyOf(highAttention);
        request.setPainter((image, owners, marks, eye, clip, clientTick, yaw, pitch, layout) ->
                ObservationVisionEncode.paintScene(image, owners, clientTick, yaw, pitch, eye, clip, marks, layout,
                        overlay, Set.of(), subjects));
        return request;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    static void bindReferenceIfReady(@InfoParam(ParamTag.EVIDENCE) VisualSample sample,
            @InfoParam(ParamTag.EVIDENCE) VisionCaptureResult frame, ObservationRequestVision association,
            ObservationFactProjection.Snapshot structuredFacts) {
        if (association == null || frame == null || frame.getReferencePng() == null || structuredFacts == null) return;
        if (!ObservationDeliveryDecisions.structuredFirst(structuredFacts)) return;
        if (sample == null || sample.getTick() == null
                || structuredFacts.getObservationTick() == null
                || !structuredFacts.getObservationTick().equals(sample.getTick())) return;
        if (!referenceNumbersMatch(frame, structuredFacts)) return;
        String caption = "reference_only 同帧高威胁参照，世界刻=" + frame.getClientGameTime() + "。" + legend(frame);
        association.bindReference(sample, new ModelImage(frame.getReferencePng(), caption));
    }

    private static boolean referenceNumbersMatch(VisionCaptureResult frame,
            ObservationFactProjection.Snapshot structuredFacts) {
        if (frame.getMarks() == null || structuredFacts.getRows() == null) return false;
        var labeled = frame.getMarks().stream().filter(mark -> hasLabelAndPixels(frame, mark))
                .map(VisionCaptureMark::getNumber).sorted().toList();
        if (labeled.isEmpty()) return false;
        long threats = structuredFacts.getRows().stream()
                .filter(row -> row.getMode() == mcbot.aniruf.perception.threat.enums.ThreatObservationMode.CURRENT_CONFIRMED)
                .count();
        return threats > 0 && labeled.size() >= threats;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    static Map<Integer, Rectangle> paint(@InfoParam(EVIDENCE) BufferedImage image, @InfoParam(VISIBILITY) int[] owners,
            @InfoParam(COLLECTION) List<VisionCaptureMark> marks, @InfoParam(EYE) VecCoords eye,
            @InfoParam(METADATA) float[] clip, int opacity) {
        var targets = marks.stream()
                .filter(mark -> mark.getVisiblePixels() != null && mark.getRenderedCenter() != null)
                .map(mark -> {
                    var center = mark.getRenderedCenter();
                    return new VisualTarget(mark.getNumber(), mark.getPixelX(), mark.getPixelY(), mark.getThreat(),
                            mark.getChineseType(),
                            VecCoords.of(center.x() - eye.x(), center.y() - eye.y(), center.z() - eye.z()),
                            mark.getVelocity());
                }).toList();
        return new VisualEncoding(image, owners, clip, opacity).paint(targets);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private static ToolImage pair(@InfoParam(ParamTag.EVIDENCE) VisualSample sample,
            @InfoParam(ParamTag.VISIBILITY) VisionCaptureResult frame, @InfoParam(ParamTag.RESULT) String receipt,
            @InfoParam(ParamTag.EVIDENCE) VisualTiming timing, VisualCoverage coverage) {
        var root = ModJson.parseObject(receipt);
        var rows = root.getAsJsonArray(ModJson.fieldName(sample.getEntities()));
        var reference = sample.getFields().get(REFERENCE);
        int shortened = 0;
        var kept = new LinkedHashMap<String, Integer>();
        if (rows == null) return null;
        var labels = frame.getLabelBounds();
        var caption = new StringBuilder("历史视野，世界刻=").append(frame.getClientGameTime())
                .append("。").append(legend(frame))
                .append("仅以下编号对应本次 reference_id，操作时用引用。");
        if (frame.isTruncated() || (labels != null && labels.size() < frame.getMarks().size())) caption.append("标记不全。");
        boolean headMotionDelivered = DELIVER_WIDTH == frame.getWidth();
        var overlay = headMotionDelivered ? null : new ForecastOverlay(WIDTH, HEIGHT, frame.getWorldToClip());
        var predicted = new StringJoiner(",");
        var changes = new StringJoiner("，");
        var ids = new HashSet<Integer>();
        var entities = new HashSet<EntityRef>();
        for (var mark : frame.getMarks()) {
            var ref = mark.getEntity();
            if (!frame.getObserver().dimensionKey().equals(ref.dimensionKey()) || frame.getObserver().equals(ref)
                    || mark.getNumber() <= 0 || !ids.add(mark.getNumber()) || !entities.add(ref)) return null;
            if (reference == null || !hasLabelAndPixels(frame, mark)) {
                kept.merge("unlabelled_or_no_pixels", 1, Integer::sum);
                continue;
            }
            var key = new SubjectKey(ref.dimensionKey(), ref.uuid(), null);
            String id = sample.getReferences().get(key);
            if (id == null || !id.matches("[A-Za-z0-9_-]{1,31}")) {
                kept.merge("no_observed_reference", 1, Integer::sum);
                continue;
            }
            // The trusted typed sample supplies identities. The wire receipt may veto an omitted row.
            String field = ModJson.fieldName(reference);
            JsonObject matched = null;
            for (var element : rows) {
                var row = element.getAsJsonObject();
                var token = row.get(field);
                if (token == null || !token.isJsonPrimitive() || !token.getAsJsonPrimitive().isString()
                        || !id.equals(token.getAsString())) continue;
                if (matched != null) return null;
                matched = row;
            }
            if (matched == null) {
                kept.merge("no_matching_receipt_row", 1, Integer::sum);
                continue;
            }
            caption.append(' ').append(mark.getNumber()).append('=').append(id);
            var evidence = new PixelEvidence(key, mark.getTypeKey(), mark.getVisiblePixels(),
                    mark.getThreat(), frame.getThreatGameTime(), frame.getClientGameTime(), timing.getObservationTime());
            boolean reliable = VisualCoverage.reliable(evidence);
            if (!timing.getHistory().isEmpty() && reliable && overlay != null) {
                var trend = MotionForecast.estimate(timing.getHistory(), key, mark.getTypeKey(), frame.getClientGameTime(),
                        vector(mark.getRenderedOrigin()), vector(mark.getVelocity()), mark.getThreat());
                if (trend != null) {
                    if (trend.getDisplacement() != null && mark.getRenderedCenter() != null
                            && overlay.add(mark.getPixelX(), mark.getPixelY(),
                                    vector(mark.getRenderedCenter()).subtract(vector(frame.getEye())),
                                    trend.getDisplacement())) predicted.add(mark.getNumber().toString());
                    if (trend.getChange() != null) {
                        if (coverage.newChange(key, trend.getWorldTick())) changes.add(mark.getNumber() + trend.getChange());
                        kept.merge("measured_change", 1, Integer::sum);
                        continue;
                    }
                }
            }
            if (!reliable) kept.merge("pixel_or_threat_clock", 1, Integer::sum);
            else if (!coverage.covers(sample, evidence)) kept.merge("attention_or_row_change", 1, Integer::sum);
            else if (compact(sample, matched, evidence, mark)) shortened++;
            else kept.merge("additional_receipt_fields", 1, Integer::sum);
        }
        var compact = shortened == 0 ? null : root.toString();
        boolean smaller = compact != null && compact.length() < receipt.length();
        LOG.debug("attention_image rows_reduced={} compact={} kept={} receipt_truncated={} frame_truncated={}",
                shortened, smaller, kept, sample.isTruncated(), frame.isTruncated());
        if (!smaller) compact = null;
        if (changes.length() > 0) {
            var history = timing.getHistory();
            caption.append("。实测变化（世界刻").append(history.get(history.size() - 1).getWorldTick())
                    .append("）").append(changes);
        }
        byte[] png = overlay == null ? frame.getPng()
                : overlay.draw(frame.getPng(), labels == null ? List.of() : labels.values());
        if (overlay != null && png != frame.getPng()) caption.append("。青色虚线圈为编号").append(predicted)
                .append("按当前速度、固定视角推测的 ").append(MotionForecast.HORIZON).append(" 刻后位置。");
        return new ToolImage(new ModelImage(png, caption.toString()), compact);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private static String legend(@InfoParam(ParamTag.EVIDENCE) VisionCaptureResult frame) {
        return (frame.getLabelBounds() == null ? "红色标记为直接威胁。"
                : "红色细轮廓为直接威胁。标签为编号 物种 约距格数（视眼到实体中心）。")
                + "箭头为当时运动方向。";
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private static boolean hasLabelAndPixels(@InfoParam(ParamTag.EVIDENCE) VisionCaptureResult frame,
            @InfoParam(ParamTag.REFERENCE) VisionCaptureMark mark) {
        var labels = frame.getLabelBounds();
        return mark.getNumber() > 0 && (labels == null || labels.containsKey(mark.getNumber()))
                && mark.getVisiblePixels() != null && mark.getVisiblePixels() > 0
                && mark.getVisiblePixels() <= WIDTH * HEIGHT && mark.getPixelX() >= 0 && mark.getPixelX() < WIDTH
                && mark.getPixelY() >= 0 && mark.getPixelY() < HEIGHT;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private static Vec3d vector(@InfoParam(ParamTag.DETAIL) VecCoords value) {
        return value == null ? null : Vec3d.of(value.x(), value.y(), value.z());
    }

    /** Match the complete projected shape. A business append or unknown extra property vetoes reduction. */
    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private static boolean compact(@InfoParam(ParamTag.EVIDENCE) VisualSample sample,
            @InfoParam(ParamTag.RESULT) JsonObject row, @InfoParam(ParamTag.VISIBILITY) PixelEvidence evidence,
            @InfoParam(ParamTag.REFERENCE) VisionCaptureMark mark) {
        var appearance = sample.getOrdinary().get(evidence.getSubject());
        var category = appearance.getCategory();
        var expected = new JsonObject();
        var fields = sample.getFields();
        var distance = ModJson.fieldName(fields.get(DISTANCE));
        expected.addProperty(distance, appearance.getDistance());
        expected.addProperty(ModJson.fieldName(fields.get(REFERENCE)), sample.getReferences().get(evidence.getSubject()));
        expected.addProperty(ModJson.fieldName(fields.get(DIRECTION)), category.getDirection());
        expected.addProperty(ModJson.fieldName(fields.get(VISIBILITY)), category.getVisibility());
        if (category.getType() != null) expected.addProperty(ModJson.fieldName(fields.get(TYPE)), category.getType());
        var removable = List.copyOf(expected.keySet());
        var orientation = fields.get(ORIENTATION);
        if (orientation != null) {
            String name = ModJson.fieldName(orientation);
            var look = row.get(name);
            if (look != null) {
                if (!look.isJsonObject()) return false;
                expected.add(name, look);
            }
        }
        if (!expected.equals(row) || expected.has("mark")) return false;
        // Keep each list position intact so all attention summary indices still identify their original row.
        for (var name : removable) if (!distance.equals(name)) row.remove(name);
        row.addProperty("mark", mark.getNumber());
        return true;
    }
}
