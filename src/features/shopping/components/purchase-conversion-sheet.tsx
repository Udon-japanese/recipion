import { useEffect, useRef } from "react";
import { Button } from "#/components/button/button";
import { Modal } from "#/components/dialog/modal";
import { Sheet } from "#/components/sheet/sheet";
import { useMediaQuery } from "#/components/use-media-query";
import shoppingData from "../../../../shared-data/shopping.json";
import type { AmountDraft } from "../domain/amount-draft";
import type { ShoppingItem } from "../domain/shopping-item";
import * as styles from "./purchase-conversion-sheet.css";
import { PurchaseRowQuantity } from "./purchase-row-quantity";

type PurchaseConversionSheetProps = {
	// false のあいだは、閉じる動きを見せている途中（呼び出し側が useExitPresence で描いたままにする）。
	open?: boolean;
	// 在庫換算が足りない、チェック済みの商品。
	items: readonly ShoppingItem[];
	drafts: Record<string, AmountDraft>;
	errors: Record<string, string>;
	// 在庫に残っている食材の、在庫の単位（商品の ID ごと）。
	stockUnitLabels?: Record<string, string>;
	onChangeDraft: (itemId: string, draft: AmountDraft) => void;
	isConfirming: boolean;
	onConfirm: () => void;
	onCancel: () => void;
};

// 購入確定の前に、「買ったものが、在庫でいくつになるか」を聞く（換算が足りない商品だけ）。
// 期限・保存方法は、ここでは聞かない（自動の目安が入る。直すのは、在庫の画面）。
export function PurchaseConversionSheet({
	open = true,
	items: liveItems,
	drafts: liveDrafts,
	errors: liveErrors,
	stockUnitLabels = {},
	onChangeDraft,
	isConfirming,
	onConfirm,
	onCancel,
}: PurchaseConversionSheetProps) {
	const isWide = useMediaQuery("(min-width: 768px)");
	// 閉じると、呼び出し側は一覧を空にする。閉じる動きのあいだは、開いていたときの内容を見せる。
	const lastOpen = useRef({
		items: liveItems,
		drafts: liveDrafts,
		errors: liveErrors,
	});

	useEffect(() => {
		if (open) {
			lastOpen.current = {
				items: liveItems,
				drafts: liveDrafts,
				errors: liveErrors,
			};
		}
	});

	const { items, drafts, errors } = open
		? { items: liveItems, drafts: liveDrafts, errors: liveErrors }
		: lastOpen.current;

	const footer = (
		<div className={styles.actions}>
			<Button
				variant="secondary"
				size="lg"
				disabled={isConfirming}
				onClick={onCancel}
			>
				キャンセル
			</Button>

			<Button size="lg" disabled={isConfirming} onClick={onConfirm}>
				{isConfirming ? "購入確定中…" : "購入確定"}
			</Button>
		</div>
	);

	const body = (
		<div className={styles.container}>
			<p className={styles.hint}>
				買ったものが在庫でいくつになるかを教えてください。パッケージの内容量を見て、数と単位を入れてください。
			</p>

			<ul className={styles.list}>
				{items.map((item) => {
					const draft = drafts[item.id];

					return (
						<li className={styles.item} key={item.id}>
							<div className={styles.itemHead}>
								<h3 className={styles.itemName}>{item.name}</h3>
								<span className={styles.bought}>
									買った数 {draft?.preset?.quantity ?? item.quantity}
									{(draft?.preset?.unitLabel ?? item.unitLabel)?.trim() ?? ""}
								</span>
							</div>

							{stockUnitLabels[item.id] ? (
								<p className={styles.hint}>
									{shoppingData.purchaseAmount.stockUnitHint.replace(
										"{unit}",
										stockUnitLabels[item.id] ?? "",
									)}
								</p>
							) : null}

							<PurchaseRowQuantity
								item={item}
								draft={draft}
								onChange={(next) => onChangeDraft(item.id, next)}
								error={errors[item.id]}
								disabled={isConfirming}
							/>
						</li>
					);
				})}
			</ul>
		</div>
	);

	const title = "在庫に入れる量を教えてください";

	if (isWide) {
		return (
			<Modal
				narrow
				open={open}
				onOpenChange={(next) => {
					if (!next && !isConfirming) {
						onCancel();
					}
				}}
				title={title}
				footer={footer}
			>
				{body}
			</Modal>
		);
	}

	return (
		<Sheet
			open={open}
			onOpenChange={(next) => {
				if (!next && !isConfirming) {
					onCancel();
				}
			}}
			title={title}
			dismissible={!isConfirming}
			footer={footer}
		>
			{body}
		</Sheet>
	);
}
