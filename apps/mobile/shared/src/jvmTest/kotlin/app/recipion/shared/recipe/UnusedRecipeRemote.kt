package app.recipion.shared.recipe

import app.recipion.shared.shopping.OwnerScope

// 呼ばれたら失敗する。テストで使う操作だけを上書きする。
open class UnusedRecipeRemote : RecipeRemote {
    override suspend fun fetchList(ownerScope: OwnerScope.User): String = error("使わない")

    override suspend fun fetchHouseholdSize(ownerScope: OwnerScope.User): String = error("使わない")

    override suspend fun fetchView(ownerScope: OwnerScope.User, publicId: String): String = error("使わない")

    override suspend fun fetchLinked(ownerScope: OwnerScope.User, publicIds: List<String>): String = error("使わない")

    override suspend fun planShopping(ownerScope: OwnerScope.User, request: RecipeShoppingRequest): String = error("使わない")

    override suspend fun planCook(ownerScope: OwnerScope.User, request: RecipeCookRequest): String = error("使わない")

    override suspend fun recordCook(record: RecipeCookRecord): String = error("使わない")

    override suspend fun cancelCook(recipePublicId: String, sourceId: String): String = error("使わない")

    override suspend fun openDraft(ownerScope: OwnerScope.User, publicId: String): String = error("使わない")

    override suspend fun checkDraft(ownerScope: OwnerScope.User, request: RecipeDraftCheckRequest): String = error("使わない")

    override suspend fun openForkDraft(ownerScope: OwnerScope.User, publicId: String): String = error("使わない")

    override suspend fun fetchParentChanges(ownerScope: OwnerScope.User, publicId: String): String = error("使わない")

    override suspend fun applyParentChanges(ownerScope: OwnerScope.User, request: ApplyParentChangesRequest): String = error("使わない")

    override suspend fun dismissParentChanges(ownerScope: OwnerScope.User, publicId: String, compared: String): Boolean = error("使わない")

    override suspend fun saveDraft(ownerScope: OwnerScope.User, request: RecipeDraftSaveRequest): String = error("使わない")

    override suspend fun fetchPassphrase(publicId: String): String? = error("使わない")

    override suspend fun regeneratePassphrase(publicId: String): String? = error("使わない")

    override suspend fun delete(publicId: String): Unit = error("使わない")

    override suspend fun searchPublic(query: String, tagIds: List<String>, cursor: String?): String = error("使わない")

    override suspend fun searchLinkableUsers(query: String): String = error("使わない")

    override suspend fun fetchUserRecipes(handle: String): String = error("使わない")

    override suspend fun unlock(publicId: String, passphrase: String): String = error("使わない")

    override suspend fun fetchCooks(ownerScope: OwnerScope.User, cursor: String?): String = error("使わない")

    override suspend fun fetchMakeable(ownerScope: OwnerScope.User): String = error("使わない")

    override suspend fun fetchCookStats(ownerScope: OwnerScope.User, publicId: String): String = error("使わない")

    override suspend fun markUnmanaged(ownerScope: OwnerScope.User, ingredientName: String): Unit = error("使わない")
}
