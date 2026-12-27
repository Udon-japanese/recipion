package app.recipion.shared.text

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

internal actual fun normalizeNfkc(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFKC)

// Collator は、スレッドをまたいで使えない。
internal actual fun compareJapanese(a: String, b: String): Int =
    Collator.getInstance(Locale.JAPANESE).compare(a, b)
