import { useLocation } from "@tanstack/react-router";
import { ButtonLink } from "#/components/button/button-link";
import { SceneMessage } from "#/features/mascot/components/scene-message";
import type { MascotSceneId } from "#/features/mascot/domain/mascot-scene-id";

export type LoginRequiredFeature =
	"inventory" | "recipes" | "ingredients" | "profile" | "other";

const contents: Record<
	LoginRequiredFeature,
	{ scene: MascotSceneId; title: string; description: string }
> = {
	inventory: {
		scene: "open-fridge",
		title: "うちに、なにがある？",
		description: "買ったものを、買い物メモからそのまま入れられます。",
	},
	recipes: {
		scene: "chef",
		title: "さあ、つくろう。",
		description: "レシピを書いて、足りない材料を買い物メモに入れられます。",
	},
	ingredients: {
		scene: "bowl",
		title: "うちでは、なんて呼ぶ？",
		description:
			"「とりむね」も「鶏むね肉」として扱えるように、呼び名を登録できます。",
	},
	profile: {
		scene: "icons",
		title: "どの顔にする？",
		description: "プロフィールの名前とアイコンを決められます。",
	},
	other: {
		scene: "chef",
		title: "ログインしてください",
		description: "この画面は、ログインすると使えます。",
	},
};

// ログインが必要な画面を、ログインせずに開いたときの、共通の案内。
export function LoginRequired({
	feature,
	fullPage = true,
}: {
	feature: LoginRequiredFeature;
	// 画面の一部に出すときは false。
	fullPage?: boolean;
}) {
	// ログインのあとに、この画面へ戻る（フラグメントは持ち越さない）。
	const location = useLocation();
	const { scene, title, description } = contents[feature];

	return (
		<SceneMessage
			scene={scene}
			title={title}
			fullPage={fullPage}
			description={description}
			action={
				<ButtonLink
					to="/login"
					search={{ redirect: `${location.pathname}${location.searchStr}` }}
					fullWidth
				>
					ログイン
				</ButtonLink>
			}
			note="メールに届くコードだけで使えます"
		/>
	);
}
