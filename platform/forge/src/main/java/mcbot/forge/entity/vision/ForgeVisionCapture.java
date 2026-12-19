package mcbot.forge.entity.vision;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.forge.exception.ForgeException;
import mcbot.platform.api.entity.vision.VisionCapture;
import mcbot.platform.api.entity.vision.domain.VisionCaptureParam;
import mcbot.platform.api.entity.vision.domain.VisionCaptureResult;

/** One in-flight frame per server, including encoding. No client classes on the dedicated side. */
@RequiredArgsConstructor
public final class ForgeVisionCapture implements VisionCapture, AutoCloseable {
    // Color and ID (or depth fallback) readback consume eight bytes per pixel before PNG compression.
    static final int MAX_PIXELS = 4096 * 2160;
    private final boolean localRenderer;
    private final AtomicReference<Request> pending = new AtomicReference<>();
    private final ExecutorService encoder = Executors.newSingleThreadExecutor(task -> {
        var worker = new Thread(task, "mcbot-vision-encoder");
        worker.setDaemon(true);
        return worker;
    });
    private boolean prepared;
    private volatile boolean closed;

    /** Start CPU-only preparation on the first admitted render, while the render thread reads pixels. */
    @InfoMethod({MethodTag.VISION, MethodTag.STATE})
    void prepareEncoder(Runnable preparation) {
        if (prepared || closed) return;
        prepared = true;
        try {
            encoder.execute(preparation);
        } catch (RejectedExecutionException closedDuringRender) {
            // Closing the capture already rejects its outstanding request.
        }
    }

    @Override
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    public CompletableFuture<VisionCaptureResult> capture(@InfoParam(ParamTag.GOAL) VisionCaptureParam param) {
        if (param == null || param.getObserver() == null || param.getWidth() == null || param.getHeight() == null
                || param.getWidth() <= 0 || param.getHeight() <= 0
                || (long) param.getWidth() * param.getHeight() > MAX_PIXELS) {
            return CompletableFuture.failedFuture(ForgeException.invalidArgument(
                    "Expected an observer and positive screenshot dimensions up to " + MAX_PIXELS + " pixels"));
        }
        if (!localRenderer || closed) return CompletableFuture.failedFuture(unavailable());
        Request request = new Request(param);
        if (!pending.compareAndSet(null, request)) {
            return CompletableFuture.failedFuture(ForgeException.busy("Another screenshot is in progress"));
        }
        request.result.whenComplete((value, error) -> {
            if (!request.started) pending.compareAndSet(request, null);
        });
        if (closed) request.result.completeExceptionally(unavailable());
        return request.result.orTimeout(10, TimeUnit.SECONDS);
    }

    /** Called only by the render thread. Copy the pixels there, annotate and encode off-thread. */
    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    void renderNext(Function<VisionCaptureParam, Supplier<VisionCaptureResult>> readback) {
        Request request = pending.get();
        if (request == null || request.started || request.result.isDone()) return;
        request.started = true;
        try {
            Supplier<VisionCaptureResult> encode = readback.apply(request.param);
            CompletableFuture.supplyAsync(encode, encoder).whenComplete((value, error) -> {
                pending.compareAndSet(request, null);
                if (error == null) request.result.complete(value);
                else request.result.completeExceptionally(ForgeException.invalidState("Screenshot encoding failed", error));
            });
        } catch (RuntimeException error) {
            pending.compareAndSet(request, null);
            request.result.completeExceptionally(error instanceof ForgeException ? error
                    : ForgeException.invalidState("Screenshot rendering failed", error));
        }
    }

    @Override
    public void close() {
        closed = true;
        Request request = pending.getAndSet(null);
        if (request != null) request.result.completeExceptionally(unavailable());
        encoder.shutdownNow();
    }

    private static ForgeException unavailable() {
        return ForgeException.invalidState("Screenshot requires an active local game renderer");
    }

    @RequiredArgsConstructor
    private static final class Request {
        @InfoParam(ParamTag.GOAL)
        final VisionCaptureParam param;
        final CompletableFuture<VisionCaptureResult> result = new CompletableFuture<>();
        volatile boolean started;
    }
}
