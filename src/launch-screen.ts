import type { AnyRouter } from "@tanstack/react-router";
import { routePendingOptions } from "./components/route-pending/route-pending";

// index.html の起動中の表示（#launch）を、最初の画面が描けたときに消す。
// それまでは、ルーターの読み込み中の表示を出さない。出すと、画面の準備ができても
// defaultPendingMinMs の間は消えず、最初の画面が遅れるため。
export function hideLaunchScreenWhenReady(router: AnyRouter) {
	router.update({
		...router.options,
		defaultPendingMs: Number.POSITIVE_INFINITY,
	});

	const unsubscribe = router.subscribe("onResolved", () => {
		unsubscribe();
		router.update({ ...router.options, ...routePendingOptions });
		document.getElementById("launch")?.remove();
	});
}
