import { createRouter as createTanStackRouter } from "@tanstack/react-router";
import type {
	StoredOwnRecipeSearch,
	StoredPublicRecipeSearch,
} from "#/features/recipes/domain/recipe-search-history";
import {
	RoutePending,
	routePendingOptions,
} from "./components/route-pending/route-pending";
import { installCloseOnBack } from "./components/sheet/use-close-on-back";
import { NotFoundPage } from "./errors/not-found-page";
import { RouteError } from "./errors/route-error";
import { routeTree } from "./routeTree.gen";

export function getRouter() {
	// 戻る操作でシートなどを閉じる受け手は、ルーターより先に置く（先に popstate を受ける）。
	installCloseOnBack();

	const router = createTanStackRouter({
		routeTree,
		scrollRestoration: true,
		defaultPreload: "intent",
		defaultPreloadStaleTime: 0,
		// 一度開いた画面に戻ったときも、読み直しを待ってから出す（既定の background は、古い値を先に見せる）。
		// 古い値を先に見せると、編集画面が保存前の本文で始まり、保存で上書きしてしまうため。
		defaultStaleReloadMode: "blocking",
		// 待つあいだ、中身の場所（ヘッダー・ナビは残す）に、読み込み中の表示を出す。
		defaultPendingComponent: RoutePending,
		...routePendingOptions,
		// errorComponent のない画面でも、内部のエラー文を出さない。
		defaultErrorComponent: RouteError,
		defaultNotFoundComponent: NotFoundPage,
	});

	return router;
}

declare module "@tanstack/react-router" {
	interface Register {
		router: ReturnType<typeof getRouter>;
	}

	// 履歴（history state）に持つ値。URL に出したくない、その人だけの画面の状態。
	interface HistoryState {
		// 自分のレシピの検索の条件。読むときは readOwnRecipeSearch で確かめる。
		ownRecipeSearch?: StoredOwnRecipeSearch;
		// みんなのレシピで、最後に探した条件（切り替えで戻るとき、URL へ戻す）。読むときは readPublicRecipeSearch で確かめる。
		publicRecipeSearch?: StoredPublicRecipeSearch;
		// 設定の一覧から開いた画面か（戻るとき、一覧を重ねて積まずに、履歴を戻る）。
		openedFromSettingsList?: boolean;
	}
}
