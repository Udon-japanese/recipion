package app.recipion.shared.text

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSLocale
import platform.Foundation.NSMakeRange
import platform.Foundation.NSString
import platform.Foundation.compare
import platform.Foundation.create
import platform.Foundation.precomposedStringWithCanonicalMapping
import platform.Foundation.precomposedStringWithCompatibilityMapping

// Apple の互換の合成は、半角カナの濁点を結合しない（ｶﾞ → カ＋濁点）。標準の合成をもう一度かけて、ほかの環境の NFKC とそろえる。
internal actual fun normalizeNfkc(text: String): String =
    text.nsString().precomposedStringWithCompatibilityMapping.nsString().precomposedStringWithCanonicalMapping

@OptIn(ExperimentalForeignApi::class)
internal actual fun compareJapanese(a: String, b: String): Int =
    a.nsString().compare(b, options = 0u, range = NSMakeRange(0u, a.length.toULong()), locale = NSLocale("ja_JP")).toInt()

@OptIn(BetaInteropApi::class)
private fun String.nsString(): NSString = NSString.create(string = this)
