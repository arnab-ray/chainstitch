package dev.chainstitch.internal;

import dev.chainstitch.api.annotation.WorkflowInitMethod;
import dev.chainstitch.api.annotation.OnSignal;
import dev.chainstitch.api.annotation.Query;
import dev.chainstitch.api.annotation.Step;
import dev.chainstitch.api.annotation.Workflow;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkflowRegistryTest {

    @Workflow("valid")
    interface ValidWorkflow {
        @WorkflowInitMethod
        String run(String input);

        @OnSignal("cancel")
        void cancel(String reason);

        @Query("progress")
        String progress();
    }

    static class ValidImpl implements ValidWorkflow {
        @Step("first")
        String first(String in) { return in + "-1"; }

        @Step("second")
        String second(String in) { return in + "-2"; }

        public String run(String in) { return second(first(in)); }

        public void cancel(String reason) {}

        public String progress() { return "ok"; }
    }

    @Workflow(value = "override", timeoutSeconds = 7)
    interface OverrideWorkflow {
        @WorkflowInitMethod
        String run(String input);
    }

    static class OverrideImpl implements OverrideWorkflow {
        public String run(String input) { return input; }
    }

    @Workflow("bad-final")
    interface BadFinalWorkflow {
        @WorkflowInitMethod
        String run(String input);
    }

    static class BadFinalImpl implements BadFinalWorkflow {
        @Step("s")
        public final String s(String input) { return input; }

        public String run(String input) { return s(input); }
    }

    @Workflow("bad-dupe")
    interface BadDuplicateWorkflow {
        @WorkflowInitMethod
        String run(String input);
    }

    static class BadDuplicateImpl implements BadDuplicateWorkflow {
        @Step("same")
        String a(String input) { return input; }

        @Step("same")
        String b(String input) { return input; }

        public String run(String input) { return a(input) + b(input); }
    }

    @Test
    void registersValidWorkflow() {
        WorkflowRegistry registry = new WorkflowRegistry();
        registry.register(ValidWorkflow.class, ValidImpl::new, Duration.ofSeconds(5));

        WorkflowRegistry.Registration registration = registry.get("valid");
        assertThat(registration.workflowInterface()).isEqualTo(ValidWorkflow.class);
        assertThat(registration.implClass()).isEqualTo(ValidImpl.class);
        assertThat(registration.timeout()).isEqualTo(Duration.ofSeconds(5));
    }

    @Test
    void usesAnnotationTimeoutOverride() {
        WorkflowRegistry registry = new WorkflowRegistry();
        registry.register(OverrideWorkflow.class, OverrideImpl::new, Duration.ofSeconds(5));

        assertThat(registry.get("override").timeout()).isEqualTo(Duration.ofSeconds(7));
    }

    @Test
    void rejectsFinalStepMethod() {
        assertThatThrownBy(() -> new WorkflowRegistry().register(
                BadFinalWorkflow.class, BadFinalImpl::new, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must not be private, final, or static");
    }

    @Test
    void rejectsDuplicateStepIds() {
        assertThatThrownBy(() -> new WorkflowRegistry().register(
                BadDuplicateWorkflow.class, BadDuplicateImpl::new, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Duplicate or blank @Step id");
    }
}
