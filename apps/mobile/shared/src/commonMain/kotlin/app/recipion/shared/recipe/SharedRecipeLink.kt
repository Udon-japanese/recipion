package app.recipion.shared.recipe

import app.recipion.shared.config.recipeData
import io.ktor.http.decodeURLPart
import io.ktor.http.encodeURLParameter

// 共有された文から読んだ、レシピと、限定公開のパスフレーズ（なければ null）。
data class SharedRecipeLink(val publicId: String, val passphrase: String?)

private val recipeUrl = Regex("""/recipes/([A-Za-z0-9_-]+)""")

/**
 * 共有のリンク（文が添えてあってもよい）を読む。レシピのリンクがなければ null。
 * リンクのパスフレーズ（#p=…）がなければ、添えた文（「パスフレーズ：…」）から読む。
 */
fun parseSharedRecipeLink(text: String): SharedRecipeLink? {
    val rules = recipeData.unlistedShare
    val publicId = recipeUrl.find(text)?.groupValues?.get(1) ?: return null
    // エンコードされた文字と、パスフレーズの文字が続くところまで。
    val encoded = Regex("#${rules.passphraseKey}=((?:%[0-9A-Fa-f]{2}|${rules.passphraseCharacterClass})+)").find(text)
    val leading = Regex("^${rules.passphraseCharacterClass}+")

    return SharedRecipeLink(
        publicId,
        passphrase = encoded?.let { leading.find(it.groupValues[1].decodeURLPart())?.value }
            ?: Regex("${rules.passphraseLabel}(${rules.passphraseCharacterClass}+)").find(text)?.groupValues?.get(1),
    )
}

// 限定公開のレシピを共有する文（リンクつき）。webOrigin は Web のアドレス（https://recipion.app）。
fun unlistedShareText(webOrigin: String, publicId: String, recipeName: String, passphrase: String): String {
    val rules = recipeData.unlistedShare
    val text = rules.shareText.replace("{name}", recipeName).replace("{passphrase}", passphrase)

    return "$text\n$webOrigin/recipes/$publicId#${rules.passphraseKey}=${passphrase.encodeURLParameter()}"
}
