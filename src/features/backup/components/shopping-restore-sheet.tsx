import { CornerSheet } from "#/components/corner-sheet/corner-sheet";
import { Note } from "#/components/note/note";
import type { ShoppingBackupFile } from "../domain/shopping-backup-file";
import {
	describeShoppingContents,
	formatBackupDate,
	formatCount,
} from "./backup-file-helpers";
import * as styles from "./backup-section.css";

type ShoppingRestoreSheetProps = {
	file: ShoppingBackupFile;
	isImporting: boolean;
	onCancel: () => void;
	onStart: () => void;
};

// 買い物メモのファイルを戻す前の確認（すべて置き換えるので、選ぶものはない）。
export function ShoppingRestoreSheet({
	file,
	isImporting,
	onCancel,
	onStart,
}: ShoppingRestoreSheetProps) {
	return (
		<CornerSheet
			open
			role="alertdialog"
			title="買い物メモを置き換えますか"
			onDismiss={isImporting ? undefined : onCancel}
			left={{
				label: "やめる",
				icon: "close",
				disabled: isImporting,
				onClick: onCancel,
			}}
			right={{
				label: "置き換えて戻す",
				icon: "check",
				danger: true,
				status: isImporting ? "pending" : "idle",
				onClick: onStart,
			}}
		>
			<div className={styles.sheetBody}>
				<p className={styles.text}>
					{formatBackupDate(file.exportedAt)} に保存したファイル
				</p>
				<p className={styles.sheetText}>
					{describeShoppingContents(file)}
					、いつも買う店{formatCount(file.storeDefaults.length)}
					件、在庫への換算
					{formatCount(file.conversionMemories.length)}
					件、いつもの買い方{formatCount(file.itemMemories.length)}件
				</p>
				<Note tone="warn">
					いまの買い物メモ（購入済みの項目も含めて）は消えて、この内容になります。取り消せません。
				</Note>
			</div>
		</CornerSheet>
	);
}
