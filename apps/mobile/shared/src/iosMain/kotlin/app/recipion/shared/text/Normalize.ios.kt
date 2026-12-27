package app.recipion.shared.text

import kotlinx.cinterop.BetaInteropApi
import platform.Foundation.NSString
import platform.Foundation.create
import platform.Foundation.precomposedStringWithCanonicalMapping
import platform.Foundation.precomposedStringWithCompatibilityMapping

// Apple の互換の合成は、半角カナの濁点を結合しない（ｶﾞ → カ＋濁点）。標準の合成をもう一度かけて、ほかの環境の NFKC とそろえる。
internal actual fun normalizeNfkc(text: String): String =
    text.nsString().precomposedStringWithCompatibilityMapping.nsString().precomposedStringWithCanonicalMapping

@OptIn(BetaInteropApi::class)
private fun String.nsString(): NSString = NSString.create(string = this)
