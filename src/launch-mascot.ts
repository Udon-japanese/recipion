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

			// 読み込めなかったとき（launch-recovery.ts が data-failed を付ける）は、止まって待つ。
			const animate = () =>
				animateMascot(body, {
					motion: "failed" in launch.dataset ? "still" : "loop",
					scale: body.offsetWidth / MASCOT_BASE_WIDTH,
				});
			let animation = animate();

			new MutationObserver(() => {
				animation.stop();
				animation = animate();
			}).observe(launch, { attributeFilter: ["data-failed"] });

			new MutationObserver((_, observer) => {
				if (launch.isConnected) return;

				observer.disconnect();
				animation.stop();
			}).observe(document.body, { childList: true });
		},
		Math.max(0, PENDING_DELAY_MS - performance.now()),
	);
}
