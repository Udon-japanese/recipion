import { animateMascot } from "./components/mascot/animate-mascot";
import { MASCOT_BASE_WIDTH } from "./components/mascot/mascot-physics";
import { PENDING_DELAY_MS } from "./components/route-pending/pending-timing";

// 起動中の表示（index.html の #launch）を動かす。アプリ本体の JS を待たずに動かすため、
// ビルドで index.html に埋め込む（vite.config.ts の inlineLaunchScripts）。React などを読まないこと。
const launch = document.getElementById("launch");
const body = launch?.querySelector("i");

if (launch && body) {
	// ページを開いた時点から数える。HTML が届くまでに時間がかかったときは、すぐ出す。
	setTimeout(
		() => {
			if (!launch.isConnected) return;

			launch.dataset.shownAt = String(performance.now());

			const { stop } = animateMascot(body, {
				motion: "loop",
				scale: body.offsetWidth / MASCOT_BASE_WIDTH,
			});

			new MutationObserver((_, observer) => {
				if (launch.isConnected) return;

				observer.disconnect();
				stop();
			}).observe(document.body, { childList: true });
		},
		Math.max(0, PENDING_DELAY_MS - performance.now()),
	);
}
