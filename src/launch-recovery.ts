import { pauseServiceWorkerIfAtFault } from "./features/pwa/infrastructure/service-worker-recovery";

// アプリ本体の JS（index.html の module）を読み込めなかったとき、起動中の表示のまま止まらないようにする。
// 本体が動かなくても働くよう、ビルドで index.html に埋め込む（vite.config.ts の inlineLaunchScripts）。React などを読まないこと。
window.addEventListener(
	"error",
	(event) => {
		const { target } = event;

		if (target instanceof HTMLScriptElement && target.type === "module") {
			void recover(target.src);
		}
	},
	// 読み込みの失敗は、親へ伝わらない（bubble しない）ので、capture で受ける。
	true,
);

async function recover(url: string) {
	const isPaused = await pauseServiceWorkerIfAtFault(url).catch(() => false);

	if (isPaused) {
		window.location.reload();

		return;
	}

	if (document.readyState === "loading") {
		document.addEventListener("DOMContentLoaded", showFailure, { once: true });
	} else {
		showFailure();
	}
}

function showFailure() {
	const launch = document.getElementById("launch");
	const message = launch?.querySelector("span");

	if (!launch || !message) return;

	const button = document.createElement("button");

	button.type = "button";
	button.textContent = "もう一度読み込む";
	button.addEventListener("click", () => {
		// 次の画面が届くまで、読み込み中の表示に戻す。
		button.remove();
		message.textContent = loadingMessage;
		delete launch.dataset.failed;
		window.location.reload();
	});

	const loadingMessage = message.textContent;

	message.textContent = "アプリを読み込めませんでした。";
	launch.dataset.failed = "";
	launch.insertAdjacentElement("beforeend", button);
	launch.dataset.shownAt ??= String(performance.now());
}
