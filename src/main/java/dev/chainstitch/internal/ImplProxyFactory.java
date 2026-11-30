package dev.chainstitch.internal;

import dev.chainstitch.api.annotation.Step;
import dev.chainstitch.persistence.CheckpointStore;
import dev.chainstitch.serde.JsonSerde;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.dynamic.loading.ClassLoadingStrategy;
import net.bytebuddy.implementation.MethodDelegation;
import net.bytebuddy.matcher.ElementMatchers;
import org.objenesis.Objenesis;
import org.objenesis.ObjenesisStd;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.time.Instant;
import java.lang.reflect.Modifier;
import java.util.Objects;
import java.util.UUID;

public final class ImplProxyFactory {

    private final CheckpointStore store;
    private final JsonSerde serde = new JsonSerde();
    private final Objenesis objenesis = new ObjenesisStd();

    public ImplProxyFactory(CheckpointStore store) {
        this.store = Objects.requireNonNull(store, "store");
    }

    public <T> T create(Class<T> implClass, Object original, UUID workflowId, Instant timeoutAt) {
        StepInvoker invoker = new StepInvoker(store, serde, workflowId, timeoutAt);

        MethodHandles.Lookup lookup;
        try {
            lookup = MethodHandles.privateLookupIn(implClass, MethodHandles.lookup());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Cannot open package of " + implClass.getName() + " for proxying", e);
        }

        Class<? extends T> proxyClass = new ByteBuddy()
                .subclass(implClass)
                .method(ElementMatchers.isAnnotatedWith(Step.class))
                .intercept(MethodDelegation.to(new StepInterceptor(invoker, original)))
                .make()
                .load(implClass.getClassLoader(), ClassLoadingStrategy.UsingLookup.of(lookup))
                .getLoaded();

        T proxy = objenesis.newInstance(proxyClass);
        copyFields(original, proxy);
        return proxy;
    }

    private static void copyFields(Object from, Object to) {
        for (Class<?> type = from.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    field.set(to, field.get(from));
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException("Cannot copy field '" + field.getName() + "' into impl proxy", e);
                }
            }
        }
    }
}
