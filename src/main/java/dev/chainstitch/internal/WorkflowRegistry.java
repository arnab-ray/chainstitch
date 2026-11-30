package dev.chainstitch.internal;

import dev.chainstitch.api.annotation.WorkflowInitMethod;
import dev.chainstitch.api.annotation.OnSignal;
import dev.chainstitch.api.annotation.Query;
import dev.chainstitch.api.annotation.Step;
import dev.chainstitch.api.annotation.Workflow;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

public final class WorkflowRegistry {

    public record Registration(Class<?> workflowInterface, Class<?> implClass, Supplier<?> factory,
                              Duration timeout) {}

    private final Map<String, Registration> registrations = new ConcurrentHashMap<>();

    public void register(Class<?> workflowInterface, Supplier<?> factory, Duration defaultTimeout) {
        Objects.requireNonNull(workflowInterface, "workflowInterface");
        Objects.requireNonNull(factory, "factory");
        Objects.requireNonNull(defaultTimeout, "defaultTimeout");

        Workflow definition = workflowInterface.getAnnotation(Workflow.class);
        if (definition == null || definition.value().isBlank()) {
            throw new IllegalArgumentException("Workflow " + workflowInterface.getName()
                    + " must be annotated @WorkflowDefinition with a stable, non-blank name");
        }
        Duration timeout = resolveTimeout(workflowInterface, defaultTimeout);
        if (!workflowInterface.isInterface()) {
            throw new IllegalArgumentException("@WorkflowDefinition type " + workflowInterface.getName()
                    + " must be an interface");
        }
        List<Method> entryPoints = Arrays.stream(workflowInterface.getMethods())
                .filter(m -> m.isAnnotationPresent(WorkflowInitMethod.class))
                .toList();
        if (entryPoints.size() != 1) {
            throw new IllegalArgumentException("Workflow " + workflowInterface.getName()
                    + " must declare exactly one @Entrypoint method (found " + entryPoints.size() + ")");
        }
        Method entrypoint = entryPoints.getFirst();
        if (entrypoint.getReturnType() != String.class || entrypoint.getParameterCount() != 1) {
            throw new IllegalArgumentException("@Entrypoint method " + workflowInterface.getName() + "."
                    + entrypoint.getName() + " must take one input and return a String workflow id");
        }
        validateMessageNames(workflowInterface);

        Class<?> implClass = factory.get().getClass();
        if (!workflowInterface.isAssignableFrom(implClass)) {
            throw new IllegalArgumentException(implClass.getName() + " must implement " + workflowInterface.getName());
        }
        if (Modifier.isFinal(implClass.getModifiers())) {
            throw new IllegalArgumentException("Impl class " + implClass.getName()
                    + " must not be final (ByteBuddy proxying constraint)");
        }
        validateSteps(implClass);

        registrations.put(definition.value(), new Registration(workflowInterface, implClass, factory, timeout));
    }

    private static Duration resolveTimeout(Class<?> workflowInterface, Duration defaultTimeout) {
        int seconds = workflowInterface.getAnnotation(Workflow.class).timeoutSeconds();
        if (seconds == -1) {
            return defaultTimeout;
        }
        if (seconds <= 0) {
            throw new IllegalArgumentException("@Workflow timeoutSeconds on " + workflowInterface.getName()
                    + " must be -1 or a positive number of seconds");
        }
        return Duration.ofSeconds(seconds);
    }

    public Registration get(String workflowType) {
        Registration registration = registrations.get(workflowType);
        if (registration == null) {
            throw new IllegalArgumentException("Unknown workflow type '" + workflowType
                    + "'; registered: " + registrations.keySet());
        }
        return registration;
    }

    private static void validateMessageNames(Class<?> workflowInterface) {
        Set<String> names = new HashSet<>();
        for (Method method : workflowInterface.getMethods()) {
            OnSignal signal = method.getAnnotation(OnSignal.class);
            Query query = method.getAnnotation(Query.class);
            if (signal == null && query == null) {
                continue;
            }
            String name = signal != null ? signal.value() : query.value();
            if (name.isBlank()) {
                name = method.getName();
            }
            if (!names.add(name)) {
                throw new IllegalArgumentException("Duplicate signal/query name '" + name
                        + "' on " + workflowInterface.getName());
            }
        }
    }

    private static void validateSteps(Class<?> implClass) {
        Set<String> ids = new HashSet<>();
        for (Class<?> type = implClass; type != null && type != Object.class; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                Step step = method.getAnnotation(Step.class);
                if (step == null) {
                    continue;
                }
                int modifiers = method.getModifiers();
                if (Modifier.isPrivate(modifiers) || Modifier.isFinal(modifiers) || Modifier.isStatic(modifiers)) {
                    throw new IllegalArgumentException("Step method " + type.getName() + "." + method.getName()
                            + " must not be private, final, or static (ByteBuddy proxying constraint)");
                }
                if (step.value().isBlank() || !ids.add(step.value())) {
                    throw new IllegalArgumentException("Duplicate or blank @Step id '" + step.value()
                            + "' in " + implClass.getName());
                }
            }
        }
    }
}
