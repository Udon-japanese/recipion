package app.recipion.shared.recipe

import app.recipion.shared.config.recipeData
import app.recipion.shared.ingredient.foldIngredientSearchText
import app.recipion.shared.shopping.isoTimestampNow
import kotlinx.serialization.Serializable
import kotlin.time.Duration.Companion.hours
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

// 本文に書くレシピへのリンク（[[ラベル]]）を選ぶための決まり。Web の recipe-links.ts・filter-link-targets.ts・link-target-hints.ts・other-recipe-links.ts と同じ。

// 本文に入れたリンク。shownName は、確認の画面に出す名前（保存後の表示と同じ。ほかの人のレシピは、作者の名前が付く）。
data class RecipeLink(val label: String, val publicId: String, val shownName: String)

// リンクできる自分のレシピ。
@Serializable
data class RecipeLinkTarget(val publicId: String, val name: String, val createdAt: String)

// リンクを、下書きに覚える。同じラベルがあれば、置き換える。
fun RecipeDraft.withLink(link: RecipeLink): RecipeDraft =
    copy(linkViews = linkViews.filterNot { it.label == link.label } + RecipeLinkView(link.label, RecipeLinkView.Target(link.publicId, link.shownName)))

// 全体公開のレシピがある、ほかの人。
@Serializable
data class LinkableUser(val handle: String, val name: String)

@Serializable
data class OtherRecipeTarget(
    val publicId: String,
    val name: String,
    val createdAt: String,
    val authorName: String,
    val authorHandle: String,
)

// [[@ のあとに打った文字の意味。
sealed interface OtherLinkQuery {
    data class Users(val query: String) : OtherLinkQuery

    data class Recipes(val handle: String, val query: String) : OtherLinkQuery
}

// @ で始まらなければ null（自分のレシピを探している）。
internal fun parseOtherLinkQuery(typed: String): OtherLinkQuery? {
    if (typed.firstOrNull() !in listOf('@', '＠')) return null

    val rest = typed.drop(1)
    val slash = rest.indexOfAny(charArrayOf('/', '／'))

    return if (slash < 0) OtherLinkQuery.Users(rest) else OtherLinkQuery.Recipes(rest.substring(0, slash), rest.substring(slash + 1))
}

// 名前で絞る。前方一致を先に、部分一致をあとに。空なら、すべて。
internal fun <T> filterByName(items: List<T>, query: String, name: (T) -> String): List<T> {
    val folded = foldIngredientSearchText(query).ifEmpty { return items }
    val (prefix, rest) = items.partition { foldIngredientSearchText(name(it)).startsWith(folded) }

    return prefix + rest.filter { folded in foldIngredientSearchText(name(it)) }
}

internal fun filterLinkableUsers(users: List<LinkableUser>, query: String): List<LinkableUser> {
    val folded = foldIngredientSearchText(query)

    return users.filter { user -> listOf(user.handle, user.name).any { foldIngredientSearchText(it).startsWith(folded) } }
}

private val linkBreaks = Regex("[\\[\\]\\s]+")

private fun String.takeCharacters(count: Int): String {
    val end = indices.filterNot { this[it].isLowSurrogate() }.getOrNull(count) ?: return this

    return substring(0, end)
}

private fun String.characterCount(): Int = count { !it.isLowSurrogate() }

private fun sanitizeLinkLabel(name: String): String =
    name.replace(linkBreaks, " ").trim().takeCharacters(recipeData.link.labelMaxLength).trim().ifEmpty { "レシピ" }

// 本文に書くラベル。別のレシピに使っているラベルなら、番号を付ける。
internal fun resolveLinkLabel(name: String, publicId: String, links: List<RecipeLinkView>): String {
    val base = sanitizeLinkLabel(name)

    return generateSequence(1) { it + 1 }
        .map { number ->
            val suffix = if (number == 1) "" else "（$number）"

            base.takeCharacters(recipeData.link.labelMaxLength - suffix.characterCount()) + suffix
        }
        .first { label -> links.none { it.label == label && it.target != null && it.target.publicId != publicId } }
}

@OptIn(ExperimentalTime::class)
private fun japanDateTime(createdAt: String): Pair<String, String> {
    val text = (Instant.parse(createdAt) + 9.hours).toString()
    val date = "${text.substring(5, 7).toInt()}/${text.substring(8, 10).toInt()}"

    return date to "$date ${text.substring(11, 16)}"
}

// 同じ名前のレシピを見分ける表示（公開 ID → 「10/1 登録」）。名前が重ならないレシピは入らない。
internal fun linkTargetHints(targets: List<RecipeLinkTarget>): Map<String, String> =
    targets.groupBy { it.name.trim() }.values.filter { it.size > 1 }.flatMap { group ->
        val times = group.map { japanDateTime(it.createdAt) }
        val ordered = group.sortedBy { it.createdAt }

        group.zip(times) { target, (date, time) ->
            target.publicId to when {
                times.count { it.first == date } == 1 -> "$date 登録"
                times.count { it.second == time } == 1 -> "$time 登録"
                else -> "$time 登録（${ordered.indexOf(target) + 1}つ目）"
            }
        }
    }.toMap()
