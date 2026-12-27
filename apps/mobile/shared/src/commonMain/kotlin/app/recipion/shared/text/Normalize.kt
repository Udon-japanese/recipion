package app.recipion.shared.text

internal expect fun normalizeNfkc(text: String): String

// 名前や単位を見比べるときの形：全角半角・大文字小文字・前後の空白の違いをそろえる。
internal fun foldText(text: String): String = normalizeNfkc(text).trim().lowercase()
