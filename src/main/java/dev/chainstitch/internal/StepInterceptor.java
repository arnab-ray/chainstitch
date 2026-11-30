package dev.chainstitch.internal;

import dev.chainstitch.api.annotation.Step;
import net.bytebuddy.implementation.bind.annotation.AllArguments;
import net.bytebuddy.implementation.bind.annotation.BindingPriority;
import net.bytebuddy.implementation.bind.annotation.Origin;
import net.bytebuddy.implementation.bind.annotation.RuntimeType;

import java.lang.reflect.Method;

public final class StepInterceptor {

    private final StepInvoker invoker;
    private final Object original;

    public StepInterceptor(StepInvoker invoker, Object original) {
        this.invoker = invoker;
        this.original = original;
    }

    @RuntimeType
    @BindingPriority(1)
    @SuppressWarnings("unchecked")
    public Object intercept(@Origin Method method, @AllArguments Object[] args) throws Throwable {
        Step step = method.getAnnotation(Step.class);
        return invoker.execute(step.value(), (Class<Object>) method.getReturnType(), () -> {
            method.setAccessible(true);
            return method.invoke(original, args);
        });
    }
}
