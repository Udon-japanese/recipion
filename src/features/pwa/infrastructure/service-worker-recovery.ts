import { storageKeys } from "#/local-storage/keys";
import { defineStorageItem } from "#/local-storage/storage-item";

// サービスワーカーを外しておく期間。過ぎたら、もう一度登録してみる（オフラインでも開けるように戻す）。
const PAUSE_DAYS = 7;
const DAY_MS = 24 * 60 * 60 * 1000;

const pausedUntilStorage = defineStorageItem<number>({
	key: storageKeys.serviceWorkerPausedUntil,
	defaultValue: 0,
	parse: (raw) => {
		const time = Number(raw);

		return Number.isFinite(time) ? time : undefined;
	},
	serialize: String,
});

export function isServiceWorkerPaused(now = Date.now()): boolean {
	return now < pausedUntilStorage.read();
}

export async function unregisterServiceWorkers(): Promise<void> {
	const registrations = await navigator.serviceWorker.getRegistrations();

	await Promise.all(
		registrations.map((registration) => registration.unregister()),
	);
}

// import は失敗したのに、同じファイルを fetch で読めるなら、通信やファイルではなく、サービスワーカーの受け渡しの問題。
// Firefox で、この失敗が続いて画面を開けない人がいた（2026-12-31。ほかのブラウザでは起きず、原因は不明）。
async function isServiceWorkerAtFault(error: Error): Promise<boolean> {
	// 読めなかったファイルの URL は、エラーの文にだけ入っている（Safari の文には入らないので、対象外）。
	const url = /https?:\S+\.js/u.exec(error.message)?.[0];

	if (!url || !navigator.serviceWorker?.controller) {
		return false;
	}

	try {
		const response = await fetch(url);

		return response.ok && (await response.blob()).size > 0;
	} catch {
		return false;
	}
}

// JS を読み込めなかったとき、原因がサービスワーカーなら外す。外したら true。
export async function pauseServiceWorkerIfAtFault(
	error: Error,
	now = Date.now(),
): Promise<boolean> {
	if (!(await isServiceWorkerAtFault(error))) {
		return false;
	}

	pausedUntilStorage.write(now + PAUSE_DAYS * DAY_MS);
	await unregisterServiceWorkers();

	return true;
}

export function recoverFromServiceWorkerFailure() {
	// Vite が、分割した JS を読み込めなかったときに出すイベント。
	window.addEventListener("vite:preloadError", (event) => {
		// 開き直すのは、起動中だけ（使い始めたあとは、入力の途中かもしれない。次に開いたときから直る）。
		const isLaunching = document.getElementById("launch") !== null;

		void pauseServiceWorkerIfAtFault(event.payload).then((isPaused) => {
			if (isPaused && isLaunching) {
				window.location.reload();
			}
		});
	});
}
