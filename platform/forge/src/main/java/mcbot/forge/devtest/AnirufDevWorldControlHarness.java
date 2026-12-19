package mcbot.forge.devtest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import mcbot.forge.entity.ForgeEntityRefs;
import mcbot.forge.entity.ForgePlatformContext;
import mcbot.aniruf.motion.actuate.MotionActuation;
import mcbot.aniruf.motion.actuate.domain.MotionLocomotionIntent;
import mcbot.aniruf.motion.actuate.domain.MotionLookIntent;
import mcbot.aniruf.motion.locomotion.IdentityMotionLocomotionShaper;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.aniruf.activity.constant.AnirufActivityPhase;
import mcbot.platform.api.aniruf.activity.domain.AnirufActivityStateResult;
import mcbot.platform.api.aniruf.activity.domain.AnirufDigActivityParam;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import mcbot.platform.api.aniruf.driver.AnirufTickSink;
import mcbot.platform.api.aniruf.embodiment.constant.AnirufEmbodimentIdentity;
import mcbot.platform.api.aniruf.motion.domain.AnirufBodyTurnParam;
import mcbot.platform.api.block.BlockRef;
import mcbot.common.domain.Coords;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Opt-in integrated-server harness: exercises aniruf tick sink → movement bridge → companion physics.
 * Activated only when {@link #ENABLED}; registered from {@link mcbot.MCBot} constructor.
 */
public final class AnirufDevWorldControlHarness {

    public static final boolean ENABLED = Boolean.getBoolean("mcbot.devWorldControlTest");
    /** When true (CI / unattended Gradle), exit the Minecraft client after writing the result file. */
    public static final boolean AUTO_HALT = Boolean.getBoolean("mcbot.devWorldControlTest.autoHalt");
    private static final Logger LOG = LoggerFactory.getLogger(AnirufDevWorldControlHarness.class);

    private static final Path RESULT_PATH =
            Path.of("logs", "aniruf-dev-world-control.result");
    private static final int WARMUP_SERVER_TICKS = 120;
    private static final int LOCOMOTION_WINDOW_TICKS = 60;
    private static final int RETURN_TURN_TICKS = 6;
    private static final int DIG_WINDOW_TICKS = 20;
    private static final long DIG_REQUEST_ID = 42_001L;
    private static final double MIN_RUNWAY_DISPLACEMENT = 0.5;
    private static final double RUNWAY_Z_TOLERANCE = 1.0;

    private enum Stage {
        WARMUP,
        LOCOMOTION_OUT,
        LOCOMOTION_RETURN,
        DIG,
        FINISHED
    }

    private Stage stage = Stage.WARMUP;
    private int serverTickCounter;
    private int stageTickCounter;
    private double startX;
    private double startZ;
    private boolean sawNonZeroMovementInput;
    private boolean digPassed;
    private boolean sawDigActive;
    /** {@code null} = not attempted; {@code true} / {@code false} = arena bootstrap outcome */
    private Boolean arenaSetupDone;
    private AnirufTickDriver activeDriver = AnirufTickDrivers.noOp();
    private volatile boolean haltScheduled;

    public static void registerIfEnabled() {
        if (!ENABLED) {
            return;
        }
        LOG.info(
                "Registering Aniruf dev-world control harness "
                        + "(mcbot.devWorldControlTest=true, autoHalt={})",
                AUTO_HALT);
        MinecraftForge.EVENT_BUS.register(new AnirufDevWorldControlHarness());
    }

    @SubscribeEvent
    void onServerStarted(ServerStartedEvent event) {
        stage = Stage.WARMUP;
        serverTickCounter = 0;
        stageTickCounter = 0;
        digPassed = false;
        sawDigActive = false;
        sawNonZeroMovementInput = false;
        arenaSetupDone = null;
        haltScheduled = false;
        activeDriver = AnirufTickDrivers.noOp();
    }

    @SubscribeEvent
    void onServerTickStart(TickEvent.ServerTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.START) {
            return;
        }
        MinecraftServer server = event.getServer();
        ForgePlatformContext ctx = ForgePlatformContext.getOrNull();
        if (ctx == null) {
            return;
        }
        serverTickCounter++;
        stageTickCounter++;

        switch (stage) {
            case WARMUP -> {
                tryArenaSetup(server, ctx);
                maybeBeginLocomotion(server, ctx);
            }
            case LOCOMOTION_OUT, LOCOMOTION_RETURN -> {
                if (stageTickCounter == 1) {
                    beginLocomotionLeg(server, ctx);
                }
            }
            case DIG -> {
                if (stageTickCounter == 1) {
                    beginDigWindow(server, ctx);
                }
            }
            case FINISHED -> { /* wait for halt on END */ }
            default -> { /* no-op */ }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    void onServerTickEnd(TickEvent.ServerTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        ForgePlatformContext ctx = ForgePlatformContext.getOrNull();
        if (ctx == null) {
            return;
        }

        if (stage == Stage.LOCOMOTION_OUT || stage == Stage.LOCOMOTION_RETURN) {
            if (stageTickCounter > 0) {
                sampleLocomotionLeg(server, ctx);
            }
        } else if (stage == Stage.DIG) {
            noteDigActivityPhase(ctx);
            if (stageTickCounter >= DIG_WINDOW_TICKS) {
                finishDig(server, ctx);
            }
        }
    }

    private void tryArenaSetup(MinecraftServer server, ForgePlatformContext ctx) {
        if (arenaSetupDone != null) {
            return;
        }
        if (!hasMainPlayerOnline(server)) {
            return;
        }
        Optional<AnirufRef> bound = ctx.anirufSession().bound();
        if (bound.isEmpty()) {
            return;
        }
        ServerPlayer companion =
                server.getPlayerList().getPlayer(AnirufEmbodimentIdentity.EMBODIMENT_UUID);
        if (companion == null || !companion.isAlive()) {
            return;
        }
        boolean ok = DevWorldControlArenaSetup.run(server, ctx);
        arenaSetupDone = ok;
        if (!ok) {
            failAndHalt(server, "arena_setup_failed");
        }
    }

    private void maybeBeginLocomotion(MinecraftServer server, ForgePlatformContext ctx) {
        if (serverTickCounter < WARMUP_SERVER_TICKS) {
            return;
        }
        if (!Boolean.TRUE.equals(arenaSetupDone)) {
            return;
        }
        if (!hasMainPlayerOnline(server)) {
            return;
        }
        Optional<AnirufRef> bound = ctx.anirufSession().bound();
        if (bound.isEmpty()) {
            return;
        }
        ServerPlayer companion =
                server.getPlayerList().getPlayer(AnirufEmbodimentIdentity.EMBODIMENT_UUID);
        if (companion == null || !companion.isAlive()) {
            return;
        }
        stage = Stage.LOCOMOTION_OUT;
        stageTickCounter = 0;
    }

    private void beginLocomotionLeg(MinecraftServer server, ForgePlatformContext ctx) {
        boolean returning = stage == Stage.LOCOMOTION_RETURN;
        String legLabel = returning ? "return" : "out";
        int turnTicks = returning ? RETURN_TURN_TICKS : 0;
        ServerPlayer companion =
                server.getPlayerList().getPlayer(AnirufEmbodimentIdentity.EMBODIMENT_UUID);
        if (companion == null) {
            failAndHalt(server, "companion_missing_at_locomotion_" + legLabel + "_start");
            return;
        }
        startX = companion.getX();
        startZ = companion.getZ();
        sawNonZeroMovementInput = false;
        activeDriver = locomotionDriver(turnTicks);
        ctx.anirufSession().setTickDriver(activeDriver);
        LOG.info(
                "Aniruf dev-world control: locomotion {} window {} sprint ticks from ({}, {}), turnTicks={}, forward=1.0",
                legLabel,
                LOCOMOTION_WINDOW_TICKS,
                startX,
                startZ,
                turnTicks);
    }

    private void sampleLocomotionLeg(MinecraftServer server, ForgePlatformContext ctx) {
        boolean returning = stage == Stage.LOCOMOTION_RETURN;
        String legLabel = returning ? "return" : "out";
        ServerPlayer companion =
                server.getPlayerList().getPlayer(AnirufEmbodimentIdentity.EMBODIMENT_UUID);
        if (companion == null) {
            ctx.anirufSession().setTickDriver(AnirufTickDrivers.noOp());
            failAndHalt(server, "companion_missing_during_locomotion_" + legLabel);
            return;
        }
        double dx = companion.getX() - startX;
        double dz = companion.getZ() - startZ;
        if (companion.getBlockX() < DevWorldControlArenaLayout.RUNWAY_MIN_X
                || companion.getBlockX() > DevWorldControlArenaLayout.RUNWAY_MAX_X
                || Math.abs(companion.getZ() - DevWorldControlArenaLayout.COMPANION_Z) >= RUNWAY_Z_TOLERANCE
                || Math.abs(dz) >= RUNWAY_Z_TOLERANCE) {
            ctx.anirufSession().setTickDriver(AnirufTickDrivers.noOp());
            failAndHalt(
                    server,
                    "off_runway_" + legLabel + ":tick=" + stageTickCounter
                            + ",x=" + companion.getX() + ",z=" + companion.getZ() + ",dz=" + dz);
            return;
        }
        if (returning && stageTickCounter == RETURN_TURN_TICKS
                && Mth.degreesDifferenceAbs(companion.getYRot(), DevWorldControlArenaLayout.COMPANION_RETURN_YAW)
                        > 1.0f) {
            ctx.anirufSession().setTickDriver(AnirufTickDrivers.noOp());
            failAndHalt(server, "return_turn_incomplete:yaw=" + companion.getYRot());
            return;
        }
        noteMovementInput(companion);
        int totalTicks = LOCOMOTION_WINDOW_TICKS + (returning ? RETURN_TURN_TICKS : 0);
        if (stageTickCounter < totalTicks) {
            return;
        }
        ctx.anirufSession().setTickDriver(AnirufTickDrivers.noOp());
        double directionalDisplacement = returning ? -dx : dx;
        if (directionalDisplacement < MIN_RUNWAY_DISPLACEMENT) {
            failAndHalt(
                    server,
                    "no_locomotion_" + legLabel + ":dx=" + dx + ",dz=" + dz + ",sawInput=" + sawNonZeroMovementInput);
            return;
        }
        LOG.info(
                "Aniruf dev-world control: locomotion {} ok (dx={}, dz={}, sawInput={})",
                legLabel,
                dx,
                dz,
                sawNonZeroMovementInput);
        stage = returning ? Stage.DIG : Stage.LOCOMOTION_RETURN;
        stageTickCounter = 0;
    }

    private void beginDigWindow(MinecraftServer server, ForgePlatformContext ctx) {
        ServerPlayer companion =
                server.getPlayerList().getPlayer(AnirufEmbodimentIdentity.EMBODIMENT_UUID);
        if (companion == null) {
            failAndHalt(server, "companion_missing_at_dig_start");
            return;
        }
        BlockRef digTarget = firstSolidBelow(companion);
        activeDriver = singleDigDriver(digTarget, DIG_WINDOW_TICKS);
        ctx.anirufSession().setTickDriver(activeDriver);
        LOG.info("Aniruf dev-world control: dig activity on {}", digTarget);
    }

    private void finishDig(MinecraftServer server, ForgePlatformContext ctx) {
        ctx.anirufSession().setTickDriver(AnirufTickDrivers.noOp());
        AnirufSession session = ctx.anirufSession();
        Optional<AnirufActivityStateResult> state = session.activities().state(DIG_REQUEST_ID);
        AnirufActivityPhase phase = state.map(AnirufActivityStateResult::getPhase).orElse(null);
        if (phase == AnirufActivityPhase.ACTIVE) {
            sawDigActive = true;
        }
        digPassed = sawDigActive || phase == AnirufActivityPhase.SUCCEEDED;
        if (!digPassed) {
            String phaseLabel = phase != null ? phase.name() : "absent";
            failAndHalt(
                    server,
                    "dig_not_ok:phase=" + phaseLabel + ",sawActive=" + sawDigActive);
            return;
        }
        LOG.info(
                "Aniruf dev-world control: dig ok (phase={}, sawActive={})",
                phase,
                sawDigActive);
        passAndHalt(server);
    }

    private void noteDigActivityPhase(ForgePlatformContext ctx) {
        ctx.anirufSession()
                .activities()
                .state(DIG_REQUEST_ID)
                .map(AnirufActivityStateResult::getPhase)
                .filter(p -> p == AnirufActivityPhase.ACTIVE)
                .ifPresent(ignored -> sawDigActive = true);
    }

    private void noteMovementInput(ServerPlayer companion) {
        if (Math.abs(companion.zza) > 1.0e-3f || Math.abs(companion.xxa) > 1.0e-3f) {
            sawNonZeroMovementInput = true;
        }
    }

    private static boolean hasMainPlayerOnline(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!AnirufEmbodimentIdentity.EMBODIMENT_UUID.equals(player.getUUID())) {
                return true;
            }
        }
        return false;
    }

    private static BlockRef firstSolidBelow(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        String dimensionKey = ForgeEntityRefs.dimensionKey(level);
        BlockPos origin = BlockPos.containing(player.getX(), player.getY() - 0.2, player.getZ());
        for (int y = origin.getY(); y >= level.getMinBuildHeight(); y--) {
            BlockPos pos = new BlockPos(origin.getX(), y, origin.getZ());
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && state.getFluidState().isEmpty()) {
                return new BlockRef(dimensionKey, new Coords(pos.getX(), pos.getY(), pos.getZ()));
            }
        }
        return new BlockRef(
                dimensionKey,
                new Coords(origin.getX(), origin.getY(), origin.getZ()));
    }

    private static AnirufTickDriver locomotionDriver(int turnTicks) {
        return new AnirufTickDriver() {
            private int elapsed;

            @Override
            public void tick(AnirufRef ref, long worldTime, AnirufTickSink sink) {
                if (elapsed >= turnTicks + LOCOMOTION_WINDOW_TICKS) {
                    return;
                }
                elapsed++;
                // Turn with neutral control so locomotion posture cannot overwrite the turn pulses.
                if (elapsed <= turnTicks) {
                    float yaw = Mth.lerp(
                            (float) elapsed / turnTicks,
                            DevWorldControlArenaLayout.COMPANION_YAW,
                            DevWorldControlArenaLayout.COMPANION_RETURN_YAW);
                    MotionLookIntent look = new MotionLookIntent();
                    look.setYaw(yaw);
                    look.setPitch(0f);
                    MotionActuation.applyLook(sink, look);
                    AnirufBodyTurnParam body = new AnirufBodyTurnParam();
                    body.setBodyYaw(yaw);
                    MotionActuation.applyBodyTurn(sink, body);
                    return;
                }
                MotionLocomotionIntent intent = new MotionLocomotionIntent();
                intent.setForward(1.0);
                intent.setStrafe(0.0);
                intent.setSprint(true);
                MotionActuation.applyLocomotion(
                        sink, "dev-world-control", 0, intent, IdentityMotionLocomotionShaper.INSTANCE);
            }
        };
    }

    private static AnirufTickDriver singleDigDriver(BlockRef block, int maxTicks) {
        return new AnirufTickDriver() {
            private boolean submitted;
            private int remaining = maxTicks;

            @Override
            public void tick(AnirufRef ref, long worldTime, AnirufTickSink sink) {
                if (remaining <= 0) {
                    return;
                }
                remaining--;
                if (!submitted) {
                    submitted = true;
                    AnirufDigActivityParam dig = new AnirufDigActivityParam();
                    dig.setRequestId(DIG_REQUEST_ID);
                    dig.setBlock(block);
                    sink.activity().dig(dig);
                }
                MotionLocomotionIntent intent = new MotionLocomotionIntent();
                intent.setForward(0.0);
                MotionActuation.applyLocomotion(
                        sink, "dev-world-control-idle", 0, intent, IdentityMotionLocomotionShaper.INSTANCE);
            }
        };
    }

    private void passAndHalt(MinecraftServer server) {
        if (haltScheduled) {
            return;
        }
        haltScheduled = true;
        stage = Stage.FINISHED;
        LOG.info("Aniruf dev-world control PASS");
        writeResult("PASS");
        scheduleClientExitIfEnabled(server);
    }

    private void failAndHalt(MinecraftServer server, String reason) {
        if (haltScheduled) {
            return;
        }
        haltScheduled = true;
        stage = Stage.FINISHED;
        LOG.warn("Aniruf dev-world control FAIL: {}", reason);
        writeResult("FAIL:" + reason);
        scheduleClientExitIfEnabled(server);
    }

    private static void writeResult(String line) {
        try {
            Files.createDirectories(RESULT_PATH.getParent());
            Files.writeString(RESULT_PATH, line + "\n", StandardCharsets.UTF_8);
        } catch (IOException ex) {
            LOG.error("Could not write {}", RESULT_PATH, ex);
        }
    }

    private void scheduleClientExitIfEnabled(MinecraftServer server) {
        if (!AUTO_HALT) {
            LOG.info(
                    "Aniruf dev-world control: keep-alive after result "
                            + "(mcbot.devWorldControlTest.autoHalt=false); integrated client stays open; result at {}",
                    RESULT_PATH.toAbsolutePath());
            return;
        }
        LOG.info("Aniruf dev-world control: autoHalt=true; will request Minecraft client exit after result");
        Runnable requestClientExit =
                () ->
                        DistExecutor.unsafeRunWhenOn(
                                Dist.CLIENT,
                                () ->
                                        () -> {
                                            Minecraft mc = Minecraft.getInstance();
                                            if (mc == null) {
                                                LOG.error(
                                                        "Aniruf dev-world control: no Minecraft client to stop");
                                                return;
                                            }
                                            mc.execute(
                                                    () -> {
                                                        LOG.info(
                                                                "Aniruf dev-world control: stopping Minecraft client"
                                                                        + " (autoHalt=true)");
                                                        mc.stop();
                                                    });
                                        });
        if (server != null) {
            server.execute(requestClientExit);
        } else {
            requestClientExit.run();
        }
    }
}
