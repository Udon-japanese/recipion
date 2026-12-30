import type { MascotSceneId } from "#/features/mascot/domain/mascot-scene-id";

// 画面の枠（ヘッダー・ナビ）を、パスに応じて決める。純粋関数。

export type ShellLayout = {
	// false なら、枠なし（ログイン画面など、自分で画面全体を作るもの）。
	frame: boolean;
	// スマホの下部ナビを出すか（買い物メモ・在庫・レシピの中だけ）。
	bottomNav: boolean;
	// ロゴの絵（いる場所の目印になるよう、機能ごとに変える）。
	logoScene: MascotSceneId;
};

const sections: readonly { prefix: string; logoScene: MascotSceneId }[] = [
	{ prefix: "/shopping", logoScene: "bag" },
	{ prefix: "/inventory", logoScene: "fridge" },
	{ prefix: "/recipes", logoScene: "bowl" },
];
const barePrefixes = ["/login", "/account-deleted", "/dev"] as const;

function startsWithSegment(pathname: string, prefix: string): boolean {
	return pathname === prefix || pathname.startsWith(`${prefix}/`);
}

export function getShellLayout(pathname: string): ShellLayout {
	if (barePrefixes.some((prefix) => startsWithSegment(pathname, prefix))) {
		return { frame: false, bottomNav: false, logoScene: "chef" };
	}

	const section = sections.find(({ prefix }) =>
		startsWithSegment(pathname, prefix),
	);

	return {
		frame: true,
		bottomNav: section !== undefined,
		logoScene: section?.logoScene ?? "chef",
	};
}
