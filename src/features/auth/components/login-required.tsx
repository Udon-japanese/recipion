import { useLocation } from "@tanstack/react-router";
import { ButtonLink } from "#/components/button/button-link";
import { MascotScene } from "#/features/mascot/components/mascot-scene";
import type { MascotSceneId } from "#/features/mascot/domain/mascot-scene-id";
import * as styles from "./login-required.css";

export type LoginRequiredFeature =
	"inventory" | "recipes" | "profile" | "other";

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
export function LoginRequired({ feature }: { feature: LoginRequiredFeature }) {
	// ログインのあとに、この画面へ戻る（フラグメントは持ち越さない）。
	const location = useLocation();
	const { scene, title, description } = contents[feature];

	return (
		<section className={styles.root}>
			<MascotScene scene={scene} height={168} />
			<h1 className={styles.title}>{title}</h1>
			<p className={styles.description}>{description}</p>
			<div className={styles.action}>
				<ButtonLink
					to="/login"
					search={{ redirect: `${location.pathname}${location.searchStr}` }}
					fullWidth
				>
					ログイン
				</ButtonLink>
			</div>
			<p className={styles.note}>メールに届くコードだけで使えます</p>
		</section>
	);
}
