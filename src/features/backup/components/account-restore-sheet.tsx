import { useState } from "react";
import { Checkbox } from "#/components/checkbox/checkbox";
import { CornerSheet } from "#/components/corner-sheet/corner-sheet";
import { Note } from "#/components/note/note";
import type {
	BackupImportOptions,
	BackupImportPreview,
	BackupImportProgress,
} from "../application/backup-transfer";
import { formatBackupDate, formatCount } from "./backup-file-helpers";
import * as styles from "./backup-section.css";

type AccountRestoreSheetProps = {
	preview: BackupImportPreview;
	// 戻している途中（まだなら null）。
	progress: BackupImportProgress | null;
	onCancel: () => void;
	onStart: (options: BackupImportOptions) => void;
};

// 在庫とレシピのファイルを戻す前の確認。何がどうなるかを、入れるものごとに選べる。
export function AccountRestoreSheet({
	preview,
	progress,
	onCancel,
	onStart,
}: AccountRestoreSheetProps) {
	const canAddRecipes =
		preview.newRecipeCount > 0 && preview.recipeProblem === null;
	const canReplaceInventory =
		preview.inventoryItemCount > 0 && preview.inventoryProblem === null;
	const [options, setOptions] = useState<BackupImportOptions>({
		recipes: canAddRecipes,
		inventory: canReplaceInventory,
		dictionary: preview.dictionaryCount > 0,
	});
	const isImporting = progress !== null;
	const hasChoice = options.recipes || options.inventory || options.dictionary;

	return (
		<CornerSheet
			open
			role="alertdialog"
			title="このファイルから戻しますか"
			onDismiss={isImporting ? undefined : onCancel}
			left={{
				label: "やめる",
				icon: "close",
				disabled: isImporting,
				onClick: onCancel,
			}}
			right={{
				label: options.inventory ? "置き換えて戻す" : "戻す",
				icon: "check",
				danger: options.inventory,
				disabled: !hasChoice,
				// 失敗しても閉じる（文は、シートの外に出す）ので、見せるのは処理中だけ。
				status: isImporting ? "pending" : "idle",
				onClick: () => onStart(options),
			}}
		>
			<div className={styles.sheetBody}>
				<p className={styles.text}>
					{formatBackupDate(preview.file.exportedAt)} に保存したファイル
				</p>
				<Option
					title={
						preview.newRecipeCount > 0
							? `レシピを${formatCount(preview.newRecipeCount)}件足す`
							: "足すレシピはありません"
					}
					note={[
						preview.skippedRecipeCount > 0
							? `もうある${formatCount(preview.skippedRecipeCount)}件はそのままです。`
							: "",
						preview.newRecipeCount > 0 ? "非公開で入ります。" : "",
					].join("")}
					checked={options.recipes}
					disabled={!canAddRecipes || isImporting}
					onChange={(recipes) => setOptions({ ...options, recipes })}
				/>
				{preview.recipeProblem ? (
					<Note tone="warn">{preview.recipeProblem}</Note>
				) : null}
				<Option
					title={
						preview.inventoryItemCount > 0
							? `在庫を${formatCount(preview.inventoryItemCount)}品目に置き換える`
							: "戻す在庫はありません"
					}
					note={
						preview.inventoryItemCount > 0
							? "いまの在庫と履歴は消えます。取り消せません。"
							: ""
					}
					isDanger
					checked={options.inventory}
					disabled={!canReplaceInventory || isImporting}
					onChange={(inventory) => setOptions({ ...options, inventory })}
				/>
				{preview.inventoryProblem ? (
					<Note tone="warn">{preview.inventoryProblem}</Note>
				) : null}
				<Option
					title={
						preview.dictionaryCount > 0
							? `材料を${formatCount(preview.dictionaryCount)}件足す`
							: "足す材料はありません"
					}
					note={preview.dictionaryCount > 0 ? "いまの材料は消えません。" : ""}
					checked={options.dictionary}
					disabled={preview.dictionaryCount === 0 || isImporting}
					onChange={(dictionary) => setOptions({ ...options, dictionary })}
				/>
				{progress && progress.total > 0 ? (
					<Note tone="info" spinning>
						戻しています（{progress.done}/{progress.total}）
					</Note>
				) : null}
			</div>
		</CornerSheet>
	);
}

function Option({
	title,
	note,
	isDanger = false,
	checked,
	disabled,
	onChange,
}: {
	title: string;
	note: string;
	isDanger?: boolean;
	checked: boolean;
	disabled: boolean;
	onChange: (checked: boolean) => void;
}) {
	return (
		// biome-ignore lint/a11y/noLabelWithoutControl: 中の Checkbox が input を持つ。
		<label className={styles.option}>
			<Checkbox
				label={title}
				checked={checked}
				disabled={disabled}
				onChange={(event) => onChange(event.currentTarget.checked)}
			/>
			<span className={styles.optionText}>
				{title}
				{note ? (
					<span
						className={styles.optionNote}
						data-tone={isDanger ? "danger" : undefined}
					>
						{note}
					</span>
				) : null}
			</span>
		</label>
	);
}
