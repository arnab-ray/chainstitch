package dev.chainstitch.internal.utils;

import java.util.Objects;

public sealed interface Either<L, R> permits Either.Left, Either.Right {

    record Left<L, R>(L value) implements Either<L, R> {}
    record Right<L, R>(R value) implements Either<L, R> {}

    static <L, R> Either<L, R> left(L value) {
        return new Left<>(Objects.requireNonNull(value));
    }

    static <L, R> Either<L, R> right(R value) {
        return new Right<>(Objects.requireNonNull(value));
    }

    default boolean isLeft() {
        return this instanceof Left<L, R>;
    }

    default boolean isRight() {
        return this instanceof Right<L, R>;
    }

    @SuppressWarnings("unchecked")
    default L getLeft() {
        if (this instanceof Left<?, ?>(Object value)) {
            return (L) value;
        }
        throw new IllegalStateException("Expected Left but was Right");
    }

    @SuppressWarnings("unchecked")
    default R getRight() {
        if (this instanceof Right<?, ?>(Object value)) {
            return (R) value;
        }
        throw new IllegalStateException("Expected Right but was Left");
    }
}

