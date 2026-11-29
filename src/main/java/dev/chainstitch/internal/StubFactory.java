package dev.chainstitch.internal;

import dev.chainstitch.api.annotation.WorkflowInitMethod;
import dev.chainstitch.api.annotation.OnSignal;
import dev.chainstitch.api.annotation.Query;
import dev.chainstitch.api.annotation.WorkflowDefinition;
import dev.chainstitch.persistence.CheckpointStore;
import dev.chainstitch.serde.JsonSerde;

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
        try {
            CheckpointStore.WorkflowSnapshot snapshot = store.findWorkflow(workflowId)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown workflow: " + workflowId));
            Class<?> workflowInterface = registry.get(snapshot.workflowType()).workflowInterface();
            Method entrypoint = Arrays.stream(workflowInterface.getMethods())
                    .filter(m -> m.isAnnotationPresent(WorkflowInitMethod.class))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("No @Entrypoint on " + workflowInterface.getName()));
            Object input = serde.fromJson(snapshot.inputJson(), entrypoint.getParameterTypes()[0]);
            Object result = invokeEntrypoint(workflowId, snapshot.workflowType(), entrypoint, input);
            store.completeWorkflow(workflowId, serde.toJson(result), Instant.now());
        } catch (Throwable e) {
            throw new IllegalStateException("Replay of workflow " + workflowId + " failed", e);
        }
    }

    private String start(Class<?> workflowInterface, Method method, Object[] args) throws Throwable {
        String workflowType = workflowInterface.getAnnotation(WorkflowDefinition.class).value();
        UUID workflowId = UUID.randomUUID();
        store.createWorkflow(workflowId, workflowType, serde.toJson(args[0]), Instant.now());
        Object result = invokeEntrypoint(workflowId, workflowType, method, args[0]);
        store.completeWorkflow(workflowId, serde.toJson(result), Instant.now());
        return workflowId.toString();
    }

    private Object invokeEntrypoint(UUID workflowId, String workflowType, Method entrypoint, Object input)
            throws Throwable {
        WorkflowRegistry.Registration registration = registry.get(workflowType);
        Object proxy = proxyFactory.create(
                registration.implClass(), registration.factory().get(), workflowId);
        Method implMethod = registration.implClass().getMethod(entrypoint.getName(), entrypoint.getParameterTypes());
        implMethod.setAccessible(true);
        return implMethod.invoke(proxy, input);
    }
}
