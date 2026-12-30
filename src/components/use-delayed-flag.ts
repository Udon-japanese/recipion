import { useEffect, useState } from "react";

// 読み込み中の表示は、すぐ終わるときに一瞬だけ出ると、ちらついて見える。
// value が true のまま delayMs たったときだけ true にする。
// 一度 true にしたら、value が false に戻っても、出してから minMs たつまでは true のまま（省略は、すぐ戻す）。
export const LOADING_INDICATOR_DELAY_MS = 400;

export function useDelayedFlag(
	value: boolean,
	delayMs: number = LOADING_INDICATOR_DELAY_MS,
	minMs = 0,
): boolean {
	const [shownAt, setShownAt] = useState<number | null>(null);

	useEffect(() => {
		if (value === (shownAt !== null)) return;

		const timer = window.setTimeout(
			() => setShownAt(value ? performance.now() : null),
			value ? delayMs : (shownAt ?? 0) + minMs - performance.now(),
		);

		return () => window.clearTimeout(timer);
	}, [value, shownAt, delayMs, minMs]);

	return shownAt !== null && (value || minMs > 0);
}
