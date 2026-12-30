import { createFileRoute, useNavigate } from "@tanstack/react-router";
import * as v from "valibot";
import { ButtonLink } from "#/components/button/button-link";
import { Note } from "#/components/note/note";
import { SlowPending } from "#/components/route-pending/route-pending";
import { pageTitle } from "#/config/app";
import { LoginRequired } from "#/features/auth/components/login-required";
import { IngredientDictionaryScope } from "#/features/ingredients/components/ingredient-dictionary-context";
import { useIngredientDictionaryWithActions } from "#/features/ingredients/hooks/use-ingredient-dictionary";
import { useOwnerScope } from "#/features/inventory/hooks/use-owner-scope";
import { SceneMessage } from "#/features/mascot/components/scene-message";
import { RecipeEditor } from "#/features/recipes/components/recipe-editor";
import { createForkDocument } from "#/features/recipes/domain/create-fork-document";
import { collectOwnRecipeTags } from "#/features/recipes/domain/filter-own-recipes";
import { newRecipeYieldText } from "#/features/recipes/domain/household-size";
import * as recipesApi from "#/features/recipes/infrastructure/recipes-api";

type OwnRecipes = Awaited<ReturnType<typeof recipesApi.listRecipes>>;

function toLinkTargets(recipes: OwnRecipes) {
	return recipes.map(({ publicId, name, createdAt }) => ({
		publicId,
		name,
		createdAt,
	}));
}

// リンクできるレシピ（自分のレシピ）。
async function loadLinkTargets() {
	return toLinkTargets(await recipesApi.listRecipes());
}

// 保存前の確認で押したリンクのプレビュー。編集中の内容を失わないよう、「レシピを開く」は、新しいタブで開く。
function loadLinkedRecipe(publicId: string) {
	return recipesApi.getRecipe({ publicId });
}

function loadLinkedRecipes(publicIds: string[]) {
	return recipesApi.getLinkedRecipes({ publicIds });
}

function renderOpenLink(publicId: string) {
	return (
		<ButtonLink
			to="/recipes/$publicId"
			params={{ publicId }}
			target="_blank"
			rel="noreferrer"
			variant="secondary"
			size="sm"
		>
			レシピを開く
		</ButtonLink>
	);
}

// 「このレシピをもとに作る」の親。継承できるのは、自分のレシピと、他の人の全体公開のレシピだけ（サーバーでも確かめる）。
async function loadForkSource(publicId: string | undefined) {
	if (publicId === undefined) {
		return null;
	}

	const parent = await recipesApi.getRecipe({ publicId }).catch(() => null);

	if (!parent || (parent.author && parent.visibility !== "public")) {
		return { status: "unavailable" as const };
	}

	return {
		status: "ready" as const,
		publicId,
		name: parent.name,
		authorName: parent.author?.name ?? null,
		document: createForkDocument(parent),
	};
}

export const Route = createFileRoute("/recipes/new")({
	head: () => ({ meta: [{ title: pageTitle("レシピを登録") }] }),
	// from：もとにするレシピの公開 ID（「このレシピをもとに作る」）。
	validateSearch: v.object({
		from: v.optional(v.pipe(v.string(), v.minLength(1), v.maxLength(100))),
	}),
	loaderDeps: ({ search }) => ({ from: search.from }),
	// リンクできるレシピは、前もって取る（ログインしていなければ、取らない）。
	loader: async ({ deps }) => {
		const [recipes, fork, householdSize] = await Promise.all([
			recipesApi.listRecipes().catch(() => undefined),
			loadForkSource(deps.from),
			// もとにして作るときは、もとのレシピの量を使うので、取らない。
			deps.from === undefined
				? recipesApi.getHouseholdSize().catch(() => null)
				: null,
		]);

		return {
			linkTargets: recipes ? toLinkTargets(recipes) : undefined,
			initialYieldText: newRecipeYieldText(householdSize),
			// タグのシートの候補（自分が使った個人用のタグ）。
			personalTagSuggestions: recipes
				? collectOwnRecipeTags(recipes).personalTags
				: [],
			fork,
		};
	},
	component: NewRecipePage,
});

function NewRecipePage() {
	const ownerScope = useOwnerScope();
	// 自分の食材辞書（本文の材料の補完に、自分の材料も出す）。
	const { dictionary, mergeNames } =
		useIngredientDictionaryWithActions(ownerScope);
	const navigate = useNavigate();
	const { linkTargets, initialYieldText, personalTagSuggestions, fork } =
		Route.useLoaderData();

	if (ownerScope === null) return <SlowPending />;

	if (ownerScope === "guest") {
		return <LoginRequired feature="recipes" />;
	}

	if (fork?.status === "unavailable") {
		return (
			<SceneMessage
				scene="search"
				title="もとにするレシピが見つかりません。"
				fullPage
			/>
		);
	}

	return (
		<IngredientDictionaryScope dictionary={dictionary} mergeNames={mergeNames}>
			{fork ? (
				<Note tone="info">
					{`${fork.authorName ? `${fork.authorName}さんの` : ""}『${fork.name}』をもとに作っています。保存すると、もとにしたレシピがレシピの画面に表示されます。`}
				</Note>
			) : null}
			<RecipeEditor
				key={fork?.publicId ?? "new"}
				initialDocument={fork?.document}
				initialYieldText={initialYieldText}
				forkedFrom={
					fork ? { name: fork.name, authorName: fork.authorName } : undefined
				}
				loadLinkedRecipe={loadLinkedRecipe}
				renderOpenLink={renderOpenLink}
				loadLinkedRecipes={loadLinkedRecipes}
				loadLinkTargets={loadLinkTargets}
				initialLinkTargets={linkTargets}
				personalTagSuggestions={personalTagSuggestions}
				searchLinkableUsers={(query) =>
					recipesApi.searchLinkableUsers({ query })
				}
				loadUserRecipes={(handle) =>
					recipesApi.listUserPublicRecipes({ handle })
				}
				onSave={(document) =>
					fork
						? recipesApi.forkRecipe({ parentPublicId: fork.publicId, document })
						: recipesApi.createRecipe(document)
				}
				onSaved={(recipe) =>
					void navigate({
						to: "/recipes/$publicId",
						params: { publicId: recipe.publicId },
					})
				}
			/>
		</IngredientDictionaryScope>
	);
}
