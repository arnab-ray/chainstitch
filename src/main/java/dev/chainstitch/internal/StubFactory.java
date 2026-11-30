package dev.chainstitch.internal;

import dev.chainstitch.api.DuplicateWorkflowException;
import dev.chainstitch.api.WorkflowTimeoutException;
import dev.chainstitch.api.annotation.WorkflowInitMethod;
import dev.chainstitch.api.annotation.OnSignal;
import dev.chainstitch.api.annotation.Query;
import dev.chainstitch.api.annotation.Workflow;
import dev.chainstitch.internal.utils.Either;
import dev.chainstitch.persistence.CheckpointStore;
import dev.chainstitch.persistence.CheckpointStore.WorkflowSnapshot;
import dev.chainstitch.persistence.CreateWorkflowFailure;
import dev.chainstitch.persistence.CreateWorkflowFailure.DuplicateEntity;
import dev.chainstitch.persistence.CreateWorkflowFailure.SqlFailure;
import dev.chainstitch.serde.JsonSerde;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

public final class StubFactory {

    private final WorkflowRegistry registry;
    private final CheckpointStore store;
    private final ImplProxyFactory proxyFactory;
    private final JsonSerde serde = new JsonSerde();

    public StubFactory(WorkflowRegistry registry, CheckpointStore store, ImplProxyFactory proxyFactory) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.store = Objects.requireNonNull(store, "store");
        this.proxyFactory = Objects.requireNonNull(proxyFactory, "proxyFactory");
    }

    @SuppressWarnings("unchecked")
    public <T> T create(Class<T> workflowInterface) {
        return (T) Proxy.newProxyInstance(workflowInterface.getClassLoader(),
                new Class<?>[]{workflowInterface},
                (proxy, method, args) -> invoke(workflowInterface, proxy, method, args));
    }

    private Object invoke(Class<?> workflowInterface, Object proxy, Method method, Object[] args) throws Throwable {
        if (method.getDeclaringClass() == Object.class) {
            return switch (method.getName()) {
                case "toString" -> "DweStub[" + workflowInterface.getName() + "]";
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> throw new UnsupportedOperationException(method.getName());
            };
        }
        if (method.isAnnotationPresent(WorkflowInitMethod.class)) {
            return start(workflowInterface, method, args);
        }
        if (method.isAnnotationPresent(OnSignal.class)) {
            throw new UnsupportedOperationException("Signals are implemented in P5");
        }
        if (method.isAnnotationPresent(Query.class)) {
            throw new UnsupportedOperationException("Queries are implemented in P6");
        }
        throw new UnsupportedOperationException("Unannotated stub method: " + method);
    }

    public void replay(UUID workflowId) {
        CheckpointStore.WorkflowSnapshot snapshot = store.findWorkflow(workflowId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown workflow: " + workflowId));
        try {
            checkDeadline(snapshot.timeoutAt());
            Class<?> workflowInterface = registry.get(snapshot.workflowType()).workflowInterface();
            Method entrypoint = Arrays.stream(workflowInterface.getMethods())
                    .filter(m -> m.isAnnotationPresent(WorkflowInitMethod.class))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("No @WorkflowInitMethod on "
                            + workflowInterface.getName()));
            Object input = serde.fromJson(snapshot.inputJson(), entrypoint.getParameterTypes()[0]);
            Object result = invokeEntrypoint(
                    snapshot.workflowId(), snapshot.workflowType(), entrypoint, input, snapshot.timeoutAt());
            checkDeadline(snapshot.timeoutAt());
            store.completeWorkflow(snapshot.workflowId(), serde.toJson(result), Instant.now(), snapshot.version());
        } catch (WorkflowTimeoutException e) {
            store.failWorkflow(snapshot.workflowId(), e.getMessage(), Instant.now(), snapshot.version());
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException("Replay of workflow " + workflowId + " failed", e);
        }
    }

    private String start(Class<?> workflowInterface, Method method, Object[] args) throws Throwable {
        String workflowType = workflowInterface.getAnnotation(Workflow.class).value();
        WorkflowRegistry.Registration registration = registry.get(workflowType);
        Instant now = Instant.now();
        Instant deadline = now.plus(registration.timeout());
        UUID workflowId = UUID.randomUUID();
        Either<CreateWorkflowFailure, WorkflowSnapshot> creation =
                store.createWorkflow(workflowId, workflowType, serde.toJson(args[0]), now, deadline);
        if (creation.isLeft()) {
            throw switch (creation.getLeft()) {
                case DuplicateEntity duplicate ->
                        new DuplicateWorkflowException(duplicate.workflowId(), duplicate.workflowType());
                case SqlFailure failure -> new IllegalStateException(failure.message(), failure.cause());
            };
        }

        try {
            Object result = invokeEntrypoint(workflowId, workflowType, method, args[0], deadline);
            checkDeadline(deadline);
            store.completeWorkflow(workflowId, serde.toJson(result), Instant.now(), 0);
            return workflowId.toString();
        } catch (WorkflowTimeoutException e) {
            store.failWorkflow(workflowId, e.getMessage(), Instant.now(), 0);
            throw e;
        }
    }

    private Object invokeEntrypoint(UUID workflowId, String workflowType, Method entrypoint, Object input,
                                   Instant timeoutAt) throws Throwable {
        WorkflowRegistry.Registration registration = registry.get(workflowType);
        Object proxy = proxyFactory.create(
                registration.implClass(), registration.factory().get(), workflowId, timeoutAt);
        Method implMethod = registration.implClass().getMethod(entrypoint.getName(), entrypoint.getParameterTypes());
        implMethod.setAccessible(true);
        try {
            return implMethod.invoke(proxy, input);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private static void checkDeadline(Instant deadline) {
        if (!Instant.now().isBefore(deadline)) {
            throw new WorkflowTimeoutException(deadline);
        }
    }
}
