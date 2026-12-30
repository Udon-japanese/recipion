import type { AnyRouter } from "@tanstack/react-router";
import { PENDING_MIN_MS } from "./components/route-pending/pending-timing";
import { routePendingOptions } from "./components/route-pending/route-pending";

// ログイン状態の確認を待つ上限。通信が悪いときに、ログインしなくても見られる画面まで隠し続けない。
export const SESSION_WAIT_LIMIT_MS = 2000;

const wait = (ms: number) =>
	new Promise<void>((resolve) => setTimeout(resolve, ms));

// index.html の起動中の表示（#launch）を、最初の画面が描けて、ログイン状態も分かったときに消す
// （先に消すと、中身が空の画面が一瞬見える）。
// それまでは、ルーターの読み込み中の表示を出さない。出すと、画面の準備ができても
// defaultPendingMinMs の間は消えず、最初の画面が遅れるため。
export function hideLaunchScreenWhenReady(
	router: AnyRouter,
	sessionKnown: Promise<void>,
) {
	router.update({
		...router.options,
		defaultPendingMs: Number.POSITIVE_INFINITY,
	});

	const unsubscribe = router.subscribe("onResolved", () => {
		unsubscribe();
		router.update({ ...router.options, ...routePendingOptions });
		void hideAfter(Promise.race([sessionKnown, wait(SESSION_WAIT_LIMIT_MS)]));
	});
}

async function hideAfter(ready: Promise<void>) {
	await ready;

	const launch = document.getElementById("launch");
	const shownAt = launch?.dataset.shownAt;

	// 出したばかりなら、少し見せてから消す（一瞬だけ出て、ちらつかないように）。
	if (shownAt !== undefined) {
		await wait(Number(shownAt) + PENDING_MIN_MS - performance.now());
	}

	launch?.remove();
}
