package mcbot.lua.task;

import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import mcbot.task.scheduler.TaskQueueFactory;
import mcbot.task.scheduler.TaskSchedulingPolicy;
import mcbot.task.spec.TaskHandler;

/**
 * Factory helpers for Lua program queues. {@link mcbot.lua.program.LuaPrograms} is expected to delegate here when
 * the program layer is restored.
 */
public final class LuaTaskQueues {
    private LuaTaskQueues() {}

  @InfoMethod({MethodTag.TASK, MethodTag.STATE})
  public static <C> LuaTaskQueue<C> serial(
      Map<String, LuaTaskQueue.HostFunction<C>> functions, Consumer<LuaTaskQueue.Snapshot> onTerminal) {
    return new LuaTaskQueue<>(functions, onTerminal);
  }

  @InfoMethod({MethodTag.TASK, MethodTag.STATE})
  public static <C> LuaTaskQueue<C> serial(
      Map<String, LuaTaskQueue.HostFunction<C>> functions,
      Consumer<LuaTaskQueue.Snapshot> onTerminal,
      LuaProgramRunner<C> runner,
      Function<String, String> modules,
      BiFunction<String, com.google.gson.JsonArray, String> correction) {
    return new LuaTaskQueue<>(functions, onTerminal, runner, modules, correction);
  }

  @InfoMethod({MethodTag.TASK, MethodTag.STATE})
  static TaskQueueFactory serialFactory(TaskHandler<?> handler) {
    return new TaskQueueFactory(List.of(handler), TaskSchedulingPolicy.SERIAL);
  }
}