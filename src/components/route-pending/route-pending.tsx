import { Mascot } from "../mascot/mascot";
import { useDelayedFlag } from "../use-delayed-flag";
import { PENDING_DELAY_MS, PENDING_MIN_MS } from "./pending-timing";
import * as styles from "./route-pending.css";

// ルーターの設定。既定（1000ms）では、待っても何も出ない時間が長すぎるため、短くする。
export const routePendingOptions = {
	defaultPendingMs: PENDING_DELAY_MS,
	defaultPendingMinMs: PENDING_MIN_MS,
} as const;

// 全画面に共通の、読み込み中の表示（ルーターの defaultPendingComponent）。
// アプリを開いて最初の読み込みは、index.html の起動中の表示（#launch）が受け持つ。
export function RoutePending({
	message = "よみこみ中...",
}: {
	message?: string;
}) {
	return (
		<output className={styles.root}>
			<Mascot size={56} motion="loop" />
			{message}
		</output>
	);
}

// 画面の側で待つとき（ログイン状態の確認など）の、読み込み中の表示。すぐ終わるときは、何も出さない。
export function SlowPending() {
	return useDelayedFlag(true, PENDING_DELAY_MS) ? <RoutePending /> : null;
}
