package app.recipion.shared.api

import app.recipion.shared.config.apiErrorsData
import kotlinx.serialization.SerializationException

internal enum class FailureKind { Offline, Account, Server, Rejected }

// 失敗の分け方（Web の classifyRequestError と同じ）。中断は、呼び出し元が先に投げ直す。
internal fun failureKindOf(error: Throwable): FailureKind = when {
    // 応答を読めない（届いてはいる）。
    error is SerializationException -> FailureKind.Server
    error !is ApiException -> FailureKind.Offline
    error.code == null || error.code in apiErrorsData.serverErrorCodes -> FailureKind.Server
    error.code in apiErrorsData.accountErrorCodes -> FailureKind.Account
    else -> FailureKind.Rejected
}
