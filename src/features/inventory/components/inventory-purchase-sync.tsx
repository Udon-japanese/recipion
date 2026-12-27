import { useCallback, useEffect, useRef, useState } from "react";
import { Button } from "#/components/button/button";
import { ConfirmDialog } from "#/components/dialog/confirm-dialog";
import { Note } from "#/components/note/note";
import {
	dismissPendingToast,
	dismissToast,
	showToast,
} from "#/components/toast/toast-store";
import inventoryData from "../../../../shared-data/inventory.json";
import type { InventoryPurchaseOwnerScope } from "../application/inventory-purchase-outbox";
import type {
	InventoryPurchaseFailure,
	SyncInventoryPurchaseOutboxResult,
} from "../application/sync-inventory-purchase-outbox";

type SyncPurchases = (
	ownerScope: InventoryPurchaseOwnerScope,
) => Promise<SyncInventoryPurchaseOutboxResult>;

type InventoryPurchaseSyncProps = {
	ownerScope: InventoryPurchaseOwnerScope | null;
	syncPurchases: SyncPurchases;
	// 内容で断られた購入を、在庫に入れずに、端末から消す。
	discardPurchase?: (entryId: string) => Promise<void>;
	// 送る購入の数。0 なら、送らず、「同期しています」も出さない（画面に戻るたびに、Note が一瞬出ないように）。
	countPending?: (ownerScope: InventoryPurchaseOwnerScope) => Promise<number>;
};

const messages = inventoryData.purchaseSyncMessages;

const syncToastId = "inventory-purchase-sync";

type SyncState =
	| { status: "idle" }
	| { status: "syncing" }
	| { status: "done"; result: SyncInventoryPurchaseOutboxResult }
	// 同期そのものが失敗した（端末の DB が読めない、など）。
	| { status: "error" };

// 端末に貯めた購入を、在庫へ送る。開いたとき・通信が戻ったとき・画面に戻ったとき（スリープからの復帰も）に送り直す。
export function InventoryPurchaseSync({
	ownerScope,
	syncPurchases,
	discardPurchase,
	countPending,
}: InventoryPurchaseSyncProps) {
	const [state, setState] = useState<SyncState>({ status: "idle" });
	const [discarding, setDiscarding] = useState<InventoryPurchaseFailure | null>(
		null,
	);
	// いまの所有者（送っている間に、ログアウト・別の人に変わったら、古い結果を出さない）。
	const currentScope = useRef(ownerScope);

	useEffect(() => {
		currentScope.current = ownerScope;
		setState({ status: "idle" });
	}, [ownerScope]);

	const runSync = useCallback(async () => {
		if (!ownerScope || ownerScope === "guest") {
			return;
		}

		if (countPending) {
			const pendingCount = await countPending(ownerScope).catch(() => null);

			if (pendingCount === 0) {
				if (currentScope.current === ownerScope) {
					setState({ status: "idle" });
				}

				return;
			}
		}

		setState({ status: "syncing" });

		let next: SyncState;

		try {
			next = { status: "done", result: await syncPurchases(ownerScope) };
		} catch {
			next = { status: "error" };
		}

		if (currentScope.current === ownerScope) {
			setState(next);
		}
	}, [ownerScope, syncPurchases, countPending]);

	useEffect(() => {
		void runSync();
	}, [runSync]);

	// 送っている間と、反映した件数は、画面の上のお知らせで伝える（送れなかったものは、この場の Note に残す）。
	useEffect(() => {
		if (state.status === "syncing") {
			showToast({
				id: syncToastId,
				message: "在庫を同期しています…",
				spinning: true,
				duration: null,
			});
		} else if (state.status === "done" && state.result.syncedCount > 0) {
			showToast({
				id: syncToastId,
				message: `${state.result.syncedCount}件の在庫を反映しました`,
				icon: "check",
			});
		} else {
			dismissToast(syncToastId);
		}
	}, [state]);

	// 画面を離れたら、同期中のお知らせは消す（反映したお知らせは、時間で消える）。
	useEffect(() => () => dismissPendingToast(syncToastId), []);

	useEffect(() => {
		function handleOnline() {
			void runSync();
		}

		function handleVisibilityChange() {
			if (document.visibilityState === "visible") {
				void runSync();
			}
		}

		window.addEventListener("online", handleOnline);
		document.addEventListener("visibilitychange", handleVisibilityChange);

		return () => {
			window.removeEventListener("online", handleOnline);
			document.removeEventListener("visibilitychange", handleVisibilityChange);
		};
	}, [runSync]);

	async function confirmDiscard() {
		const failure = discarding;

		setDiscarding(null);

		if (!failure || !discardPurchase) {
			return;
		}

		await discardPurchase(failure.entryId);
		await runSync();
	}

	if (
		!ownerScope ||
		ownerScope === "guest" ||
		state.status === "idle" ||
		state.status === "syncing"
	) {
		return null;
	}

	const retry = (
		<Button variant="secondary" size="sm" onClick={() => void runSync()}>
			在庫同期を再試行
		</Button>
	);

	if (state.status === "error") {
		return (
			<Note tone="warn" action={retry}>
				未反映の在庫があります
			</Note>
		);
	}

	const { result } = state;
	const rejected = result.failures.filter(
		(failure) => failure.kind === "rejected",
	);
	const serverFailureCount = result.failures.length - rejected.length;

	return (
		<>
			{result.stoppedBy === "offline" ? (
				<Note tone="neutral" icon="wifi-off" action={retry}>
					{messages.offline}
				</Note>
			) : null}

			{result.stoppedBy === "account" ? (
				<Note tone="warn">{messages.account}</Note>
			) : null}

			{serverFailureCount > 0 ? (
				<Note tone="warn" action={retry}>
					{messages.server.replace("{count}", String(serverFailureCount))}
				</Note>
			) : null}

			{rejected.map((failure) => (
				<Note
					key={failure.entryId}
					tone="error"
					action={
						discardPurchase ? (
							<Button
								variant="secondary"
								size="sm"
								onClick={() => setDiscarding(failure)}
							>
								在庫に入れない
							</Button>
						) : undefined
					}
				>
					{messages.rejected
						.replace("{name}", () => failure.ingredientName)
						.replace("{reason}", () => failure.message)}
				</Note>
			))}

			<ConfirmDialog
				open={discarding !== null}
				title={`${discarding?.ingredientName ?? ""}を在庫に入れずに消しますか`}
				cancelLabel="やめる"
				confirmLabel="消す"
				danger
				onCancel={() => setDiscarding(null)}
				onConfirm={() => void confirmDiscard()}
			>
				買い物メモの購入はそのままで、在庫には入りません。必要なら、在庫の画面から追加してください。
			</ConfirmDialog>
		</>
	);
}
