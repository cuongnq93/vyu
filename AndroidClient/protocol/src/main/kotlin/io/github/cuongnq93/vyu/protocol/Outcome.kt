package io.github.cuongnq93.vyu.protocol

/** A result with a typed error, as Swift's Result<T, E>. */
sealed interface Outcome<out T, out E> {
    data class Ok<T>(val value: T) : Outcome<T, Nothing>
    data class Err<E>(val error: E) : Outcome<Nothing, E>
}
