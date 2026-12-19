package mcbot.mcp.task;

import java.lang.reflect.Method;

import org.junit.Test;

import mcbot.mcp.domain.TaskSubmitOptions;
import mcbot.task.scheduler.TaskOrigin;
import mcbot.task.scheduler.TaskQueue;
import mcbot.task.scheduler.TaskTierDefaults;

import static org.junit.Assert.*;

public class McpTaskSubmitSupportTest {
    @Test
    public void optionalOptionsReadsNestedBeanField() {
        var param = new ToolParamBean();
        var task = new TaskSubmitOptions();
        task.setUrgency(42);
        task.setPreempt(true);
        param.setTask(task);

        TaskSubmitOptions read = McpTaskSubmitSupport.optionalOptions(param, "task");
        assertEquals(42, read.getUrgency().intValue());
        assertTrue(read.getPreempt());
    }

    @Test
    public void missingTaskFieldYieldsEmptyOptions() {
        var param = new ToolParamBean();
        TaskSubmitOptions read = McpTaskSubmitSupport.optionalOptions(param, "task");
        assertNull(read.getUrgency());
        assertNull(read.getPreempt());
        assertEquals(0, McpTaskSubmitSupport.toUrgency(read));
        assertEquals(TaskQueue.Priority.NORMAL, McpTaskSubmitSupport.toPriority(read));
    }

    @Test
    public void optionalOptionsFromMethodParameters() throws Exception {
        Method method =
                TaskMethodFixture.class.getDeclaredMethod("submit", String.class, TaskSubmitOptions.class);
        var task = new TaskSubmitOptions();
        task.setUrgency(7);
        TaskSubmitOptions read = McpTaskSubmitSupport.optionalOptions(method, new Object[] {"ignored", task}, "task");
        assertEquals(7, read.getUrgency().intValue());
    }

    @Test
    public void enqueueAttributesMergesOriginAndUrgency() {
        var task = new TaskSubmitOptions();
        task.setUrgency(60);
        var attrs = McpTaskSubmitSupport.enqueueAttributes(TaskOrigin.BEHAVIOR, task);
        assertEquals(TaskOrigin.BEHAVIOR, attrs.origin());
        assertEquals(60, attrs.urgency());
        assertEquals(TaskTierDefaults.BEHAVIOR + 60, attrs.effectivePriority());
    }

    private static final class ToolParamBean {
        private TaskSubmitOptions task;

        public TaskSubmitOptions getTask() {
            return task;
        }

        public void setTask(TaskSubmitOptions task) {
            this.task = task;
        }
    }

    private static final class TaskMethodFixture {
        void submit(String action, TaskSubmitOptions task) {}
    }
}