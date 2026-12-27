package app.recipion.shared.api

import kotlin.coroutines.cancellation.CancellationException

data class Loaded<T>(
    val value: T,
    // サーバーから取れず、端末の控えを使ったとき、控えた日時。
    val cachedAt: String? = null,
    val isOffline: Boolean = false,
)

// サーバーから読む。読めなければ、控えを使う（控えもなければ、例外）。
internal suspend fun <T> loadOrCached(cached: suspend () -> Loaded<T>?, load: suspend () -> T): Loaded<T> =
    try {
        Loaded(load())
    } catch (error: Throwable) {
        if (error is CancellationException) throw error

        val kind = failureKindOf(error)

        // ログインの状態が違うときは、この人の控えも出さない。
        if (kind == FailureKind.Account) throw error

        cached()?.copy(isOffline = kind == FailureKind.Offline) ?: throw error
    }
