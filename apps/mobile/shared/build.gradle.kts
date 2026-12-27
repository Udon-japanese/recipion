import org.openapitools.generator.gradle.plugin.tasks.GenerateTask
import groovy.json.JsonOutput

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.openapi.generator)
}

val sharedDataDir = rootProject.layout.projectDirectory.dir("../../shared-data")

// shared-data の JSON を、Kotlin の文字列の定数にする（Web と同じファイルを正本にし、どのターゲットでもファイルを読まずに使う）。
fun registerJsonConstants(taskName: String, sourceDir: Directory, constants: Map<String, String>, sourceSet: String) =
    tasks.register(taskName) {
        val files = constants.mapValues { (_, path) -> sourceDir.file(path) }
        val outputDir = layout.buildDirectory.dir("generated/sharedData/$sourceSet")
        inputs.files(files.values)
        outputs.dir(outputDir)

        doLast {
            val body = files.entries.joinToString("\n") { (name, file) ->
                // JVM のクラスファイルの文字列の定数は 65,535 バイトまでなので、分けて書いてつなぐ。
                val chunks = file.asFile.readText().chunked(15_000)
                    .joinToString(",\n    ") { JsonOutput.toJson(it).replace("$", "\\$") }
                "internal val $name: String get() = listOf(\n    $chunks,\n).joinToString(\"\")\n"
            }
            val target = outputDir.get().dir("app/recipion/shared/config").asFile
            target.mkdirs()
            target.resolve("${taskName.removePrefix("generate")}.kt")
                .writeText("package app.recipion.shared.config\n\n$body")
        }
    }

val generateSharedData = registerJsonConstants(
    "generateSharedDataJson",
    sharedDataDir,
    mapOf(
        "API_ERRORS_JSON" to "api-errors.json",
        "AUTH_JSON" to "auth.json",
        "ICONS_JSON" to "generated/icons.json",
        "INGREDIENT_CATALOG_JSON" to "generated/ingredient-catalog.json",
        "INGREDIENT_LINE_JSON" to "generated/ingredient-line.json",
        "INVENTORY_JSON" to "inventory.json",
        "INVENTORY_LIST_JSON" to "generated/inventory-list.json",
        "ITEM_CATEGORY_JSON" to "generated/item-category.json",
        "QUANTITY_JSON" to "quantity.json",
        "RECIPE_JSON" to "generated/recipe.json",
        "REPORT_JSON" to "generated/report.json",
        "SHOPPING_JSON" to "shopping.json",
    ),
    "commonMain",
)

val generateSharedTestData = registerJsonConstants(
    "generateTestCasesJson",
    sharedDataDir,
    mapOf(
        "EMAIL_ADDRESS_CASES_JSON" to "test-cases/email-address.json",
        "INGREDIENT_LINE_CASES_JSON" to "test-cases/ingredient-line.json",
        "INGREDIENT_SEARCH_CASES_JSON" to "test-cases/ingredient-search.json",
        "INVENTORY_CONVERSION_CASES_JSON" to "test-cases/inventory-conversion.json",
        "INVENTORY_LIST_CASES_JSON" to "test-cases/inventory-list.json",
        "INVENTORY_PURCHASE_CASES_JSON" to "test-cases/inventory-purchase.json",
        "INVENTORY_REGISTRATION_CASES_JSON" to "test-cases/inventory-registration.json",
        "LOT_UNIT_CASES_JSON" to "test-cases/lot-units.json",
        "OTP_DIGITS_CASES_JSON" to "test-cases/otp-digits.json",
        "QUANTITY_CASES_JSON" to "test-cases/quantity.json",
        "RECIPE_COMPLETION_CASES_JSON" to "test-cases/recipe-completion.json",
        "RECIPE_COOK_DAYS_CASES_JSON" to "test-cases/recipe-cook-days.json",
        "RECIPE_DATES_CASES_JSON" to "test-cases/recipe-dates.json",
        "RECIPE_DRAFT_EXAMPLE_JSON" to "test-cases/recipe-draft.json",
        "RECIPE_LIST_CASES_JSON" to "test-cases/recipe-list.json",
        "RECIPE_PARENT_CHANGES_EXAMPLE_JSON" to "test-cases/recipe-parent-changes.json",
        "RECIPE_SHARE_CASES_JSON" to "test-cases/recipe-share.json",
        "RECIPE_SCALE_CASES_JSON" to "test-cases/recipe-scale.json",
        "RECIPE_TEXT_CASES_JSON" to "test-cases/recipe-text.json",
        "RECIPE_VIEW_EXAMPLE_JSON" to "test-cases/recipe-view.json",
        "SEND_CODE_REQUEST_HASH_CASES_JSON" to "test-cases/send-code-request-hash.json",
        "SHOPPING_BRANCH_CASES_JSON" to "test-cases/shopping-branch.json",
        "SHOPPING_BULK_ADD_CASES_JSON" to "test-cases/shopping-bulk-add.json",
        "SHOPPING_ITEM_INPUT_CASES_JSON" to "test-cases/shopping-item-input.json",
        "SHOPPING_MEMO_ADOPTION_CASES_JSON" to "test-cases/shopping-memo-adoption.json",
        "SHOPPING_STORE_CASES_JSON" to "test-cases/shopping-store.json",
        "SHOPPING_SYNC_RECORDS_JSON" to "test-cases/shopping-sync-records.json",
        "STOCK_UNIT_CHANGE_CASES_JSON" to "test-cases/stock-unit-change.json",
    ),
    "commonTest",
)

// サーバーの API の契約（openapi/。サーバーのテストが書き出す）から、通信の形の型を作る。
// 作るのは、ふつうの object だけ。union（同期の行・push の結果）は、生成器が正しく作れないので手で書く（ShoppingSyncRecord.kt）。
// models は、Gradle のプラグインではカンマ区切り（CLI のコロン区切りは効かない）。
fun registerOpenApiModels(taskName: String, spec: String, packageName: String, models: List<String>) =
    tasks.register<GenerateTask>(taskName) {
        val output = layout.buildDirectory.dir("generated/$taskName")
        generatorName.set("kotlin")
        library.set("multiplatform")
        inputSpec.set(rootProject.layout.projectDirectory.file("../../openapi/$spec").asFile.path)
        outputDir.set(output)
        this.packageName.set(packageName)
        modelPackage.set(packageName)
        globalProperties.set(
            mapOf("models" to models.joinToString(","), "modelDocs" to "false", "modelTests" to "false"),
        )
        configOptions.set(
            mapOf(
                "dateLibrary" to "string",
                "enumPropertyNaming" to "UPPERCASE",
                "sourceFolder" to "src/commonMain/kotlin",
            ),
        )
    }

val generateApiModels = registerOpenApiModels(
    "generateApiModels",
    "recipion-api.json",
    "app.recipion.shared.api.gen",
    listOf(
        "ItemCategoryId",
        "InventoryTrackingMode",
        "InventoryConversion",
        "InventoryStorage",
        "InventoryExpiryKind",
        "InventoryLotPurchaseUnit",
        "InventoryLot",
        "InventoryListItem",
        "DishPlacement",
        "RecipeSummary",
        "RecipeCookDeduction",
        "RecipeCookRow",
        "RecipeCookOption",
        "RecipeCookChoice",
        "RecipeCookSkipped",
        "RecipeCookPlan",
        "RecipeCookStats",
        "RecipeAuthor",
        "RecipeCookEntry",
        "RecipeCookPage",
        "MakeableRecipe",
        "IngredientPreview",
        "PublicRecipeSummary",
        "PublicRecipePage",
        "RecipeShoppingNote",
        "RecipeShoppingChoice",
        "RecipeShoppingPlanRow",
        "RecipeShoppingPlan",
        "ShoppingItem",
        "ShoppingStore",
        "ShoppingBranch",
        "ShoppingStoreDefault",
        "ShoppingConversionMemory",
        "ShoppingItemMemory",
        "Profile",
    ),
)

// Better Auth の入口（コードの送信・ログイン・セッション）。名前は、Better Auth の operationId から生成器が付ける。
// 入口ごとの形（SendEmailVerificationOTPRequest など）は名前で絞れないので、全部作る（空の一覧は全部）。
val generateAuthModels = registerOpenApiModels(
    "generateAuthModels",
    "better-auth.json",
    "app.recipion.shared.api.gen.auth",
    emptyList(),
)

fun generatedSources(task: TaskProvider<GenerateTask>) =
    files(layout.buildDirectory.dir("generated/${task.name}/src/commonMain/kotlin")).builtBy(task)

kotlin {
    // Room の生成する expect/actual の object（LocalDatabaseConstructor）に要る。
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    android {
        namespace = "app.recipion.shared"
        compileSdk = 37
        minSdk = 26

        withHostTest {}
    }

    jvm()
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain {
            kotlin.srcDir(generateSharedData)
            kotlin.srcDir(generatedSources(generateApiModels))
            kotlin.srcDir(generatedSources(generateAuthModels))

            dependencies {
                implementation(libs.coroutines.core)
                implementation(libs.serialization.json)
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.content.negotiation)
                implementation(libs.ktor.serialization.json)
                api(libs.lifecycle.viewmodel)
                implementation(libs.room.runtime)
                implementation(libs.sqlite.bundled)
            }
        }
        commonTest {
            kotlin.srcDir(generateSharedTestData)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.ktor.client.mock)
            implementation(libs.coroutines.test)
        }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    listOf("kspAndroid", "kspJvm", "kspIosArm64", "kspIosSimulatorArm64").forEach { add(it, libs.room.compiler) }
}
