import { type DragEvent, type ReactNode, useRef, useState } from "react";
import { Button } from "#/components/button/button";
import { useButtonAction } from "#/components/button/use-button-action";
import { Note } from "#/components/note/note";
import {
	SettingGroup,
	SettingMessage,
	SettingRow,
} from "#/components/setting-list/setting-list";
import { wide } from "#/components/setting-list/setting-list.css";
import { showToast } from "#/components/toast/toast-store";
import { useMediaQuery } from "#/components/use-media-query";
import { describeError } from "#/errors/user-facing-error";
import {
	type BackupExportDependencies,
	type BackupImportDependencies,
	type BackupImportOptions,
	type BackupImportPreview,
	type BackupImportProgress,
	type BackupImportResult,
	collectBackup,
	previewBackupImport,
	runBackupImport,
} from "../application/backup-transfer";
import { formatBackupFileName } from "../domain/backup-file";
import { readAnyBackupFile } from "../domain/read-any-backup-file";
import {
	createShoppingBackupFile,
	formatShoppingBackupFileName,
	type ShoppingBackupData,
	type ShoppingBackupFile,
} from "../domain/shopping-backup-file";
import { AccountRestoreSheet } from "./account-restore-sheet";
import {
	describeShoppingContents,
	formatCount,
	saveFileWithDownload,
} from "./backup-file-helpers";
import * as styles from "./backup-section.css";
import { ShoppingRestoreSheet } from "./shopping-restore-sheet";

type BackupSectionProps = {
	// 在庫とレシピ（ログインしているときだけ渡す）。
	account: {
		exportDependencies: BackupExportDependencies;
		importDependencies: BackupImportDependencies;
	} | null;
	// 在庫とレシピの行の、ログインへの案内（ログインしていないと分かったときだけ渡す）。
	login?: ReactNode;
	// この端末の買い物メモを読む・置き換える（だれのメモか分かるまでは null）。
	shopping: {
		loadData: () => Promise<Parameters<typeof createShoppingBackupFile>[0]>;
		replaceData: (data: ShoppingBackupData) => Promise<void>;
	} | null;
	// 在庫とレシピを戻し終えた・途中で止まった（どちらも、中身が変わっている）。
	onAccountRestored?: () => void;
	// 作ったファイルを、端末に保存する（テストでは差し替える）。
	saveFile?: (fileName: string, contents: string) => void;
	now?: () => Date;
};

type Preview =
	| { kind: "account"; preview: BackupImportPreview }
	| { kind: "shopping"; file: ShoppingBackupFile };

function describeResult(result: BackupImportResult): string {
	const parts: string[] = [];

	if (result.createdRecipes > 0 || result.skippedRecipes > 0) {
		parts.push(
			result.skippedRecipes > 0
				? `レシピを${formatCount(result.createdRecipes)}件入れました（${formatCount(result.skippedRecipes)}件は、もうあったので飛ばしました）。`
				: `レシピを${formatCount(result.createdRecipes)}件入れました。`,
		);
	}

	if (result.createdRecipes > 0) {
		parts.push("入れたレシピは、非公開です。");
	}

	if (result.droppedLinks > 0) {
		parts.push(
			`リンク${formatCount(result.droppedLinks)}件は、相手のレシピが見つからないため、付けませんでした。`,
		);
	}

	if (result.inventory) {
		parts.push(
			`在庫を、ファイルの内容（${formatCount(result.inventory.items)}品目）に置き換えました。`,
		);
	}

	if (result.dictionary) {
		const { created, aliases, skipped } = result.dictionary;

		parts.push(
			`材料を${formatCount(created)}件、呼び名を${formatCount(aliases)}件足しました${skipped > 0 ? `（${formatCount(skipped)}件は、ほかの材料と重なるなどのため、入れませんでした）` : ""}。`,
		);
	}

	return parts.length === 0 ? "入れるものはありませんでした。" : parts.join("");
}

// 設定の「バックアップ」：在庫とレシピ、買い物メモを、ファイルに保存する・ファイルから戻す。
// 戻すファイルの種類は、中を見て見分ける。買い物メモは、ログインしなくても使える。
export function BackupSection({
	account,
	login,
	shopping,
	onAccountRestored,
	saveFile = saveFileWithDownload,
	now = () => new Date(),
}: BackupSectionProps) {
	const isWide = useMediaQuery(wide);
	const fileInputRef = useRef<HTMLInputElement>(null);
	// ファイルを読む状態。読めたら確認のシートが開くので、見せるのは処理中と失敗だけ。
	const readAction = useButtonAction();
	const [isDragging, setIsDragging] = useState(false);
	const [preview, setPreview] = useState<Preview | null>(null);
	const [progress, setProgress] = useState<BackupImportProgress | null>(null);
	const [isReplacing, setIsReplacing] = useState(false);
	const [error, setError] = useState<string | null>(null);
	const [result, setResult] = useState<string | null>(null);

	async function saveAccount(dependencies: BackupExportDependencies) {
		const file = await collectBackup(dependencies, now());

		saveFile(formatBackupFileName(now()), JSON.stringify(file, null, "\t"));

		return `保存しました（レシピ${formatCount(file.recipes.length)}件・在庫${formatCount(file.inventory.length)}品目）`;
	}

	async function saveShopping(
		loadData: NonNullable<BackupSectionProps["shopping"]>["loadData"],
	) {
		const file = createShoppingBackupFile(await loadData(), now());

		saveFile(
			formatShoppingBackupFileName(now()),
			JSON.stringify(file, null, "\t"),
		);

		return `保存しました（${describeShoppingContents(file)}）`;
	}

	async function readFile(file: File) {
		setError(null);
		setResult(null);

		await readAction.run(async () => {
			try {
				const read = await readAnyBackupFile(file);

				if (read.kind === "shopping") {
					setPreview(read);

					return;
				}

				if (!account) {
					setError(
						"在庫とレシピのファイルです。戻すには、ログインしてください",
					);

					return false;
				}

				setPreview({
					kind: "account",
					preview: await previewBackupImport(
						read.file,
						account.importDependencies,
					),
				});
			} catch (cause) {
				setError(describeError(cause));

				return false;
			}
		});
	}

	async function restoreAccount(
		{ file }: BackupImportPreview,
		options: BackupImportOptions,
	) {
		if (!account) {
			return;
		}

		setProgress({ done: 0, total: 0 });

		try {
			setResult(
				describeResult(
					await runBackupImport(
						file,
						options,
						account.importDependencies,
						setProgress,
					),
				),
			);
		} catch (cause) {
			setError(
				`${describeError(cause)}（入った分は残っています。同じファイルを選び直すと、続きから入れられます）`,
			);
		} finally {
			setProgress(null);
			setPreview(null);
			onAccountRestored?.();
		}
	}

	async function restoreShopping(file: ShoppingBackupFile) {
		if (!shopping) {
			return;
		}

		setIsReplacing(true);

		try {
			await shopping.replaceData(file);
			setResult(
				`買い物メモを、ファイルの内容（${describeShoppingContents(file)}）に置き換えました。`,
			);
		} catch (cause) {
			// 1つのトランザクションなので、失敗したときは、いまのメモのまま。
			setError(`${describeError(cause)}（いまの買い物メモは、そのままです）`);
		} finally {
			setIsReplacing(false);
			setPreview(null);
		}
	}

	const canRead = shopping !== null && !readAction.isPending;

	function handleDrop(event: DragEvent) {
		event.preventDefault();
		setIsDragging(false);

		const file = event.dataTransfer.files[0];

		if (file && canRead) {
			void readFile(file);
		}
	}

	return (
		<>
			<div className={styles.columns}>
				<SettingGroup title="ファイルに保存">
					<SaveRow
						label="在庫とレシピ"
						note={
							login ? "ログインすると保存できます" : "非公開のレシピも入ります"
						}
						save={
							account ? () => saveAccount(account.exportDependencies) : null
						}
						instead={login}
					/>
					<SaveRow
						label="買い物メモ"
						note="まだ買っていないものと、店の設定"
						save={shopping ? () => saveShopping(shopping.loadData) : null}
					/>
				</SettingGroup>

				<section className={styles.column} aria-labelledby="backup-restore">
					<h2 className={styles.columnTitle} id="backup-restore">
						ファイルから戻す
					</h2>
					{/* biome-ignore lint/a11y/noStaticElementInteractions: ドラッグ＆ドロップは、下のボタンと同じことをする近道。 */}
					<div
						className={styles.restoreCard}
						data-droppable={isWide || undefined}
						data-dragging={isDragging || undefined}
						onDragOver={(event) => {
							event.preventDefault();
							setIsDragging(true);
						}}
						onDragLeave={(event) => {
							if (
								!(event.relatedTarget instanceof Node) ||
								!event.currentTarget.contains(event.relatedTarget)
							) {
								setIsDragging(false);
							}
						}}
						onDrop={handleDrop}
					>
						<input
							ref={fileInputRef}
							className={styles.fileInput}
							type="file"
							accept="application/json,.json"
							aria-label="戻すファイル"
							tabIndex={-1}
							onChange={(event) => {
								const file = event.currentTarget.files?.[0];

								// 同じファイルを、続けて選び直せるように、空にしておく。
								event.currentTarget.value = "";

								if (file) {
									void readFile(file);
								}
							}}
						/>
						<Button
							variant="secondary"
							// 読めたら確認のシートが開くので、完了の見た目は出さない（シートの裏で変わって見えるため）。
							status={
								readAction.status === "success" ? "idle" : readAction.status
							}
							pendingLabel="ファイルを読んでいます"
							errorLabel="読めませんでした"
							disabled={shopping === null}
							onClick={() => fileInputRef.current?.click()}
						>
							ファイルを選ぶ
						</Button>
						<p className={styles.text}>
							{isWide ? "ドラッグ＆ドロップでも選べます。" : ""}
							戻す前に、何が変わるかを確かめられます。
						</p>
					</div>
				</section>
			</div>

			{result ? <Note tone="success">{result}</Note> : null}
			{error ? <Note tone="error">{error}</Note> : null}

			<p className={styles.text}>
				ファイルには自分のレシピがそのまま入っています。ほかの人に渡さないでください。
			</p>

			{preview?.kind === "account" ? (
				<AccountRestoreSheet
					preview={preview.preview}
					progress={progress}
					onCancel={() => setPreview(null)}
					onStart={(options) => void restoreAccount(preview.preview, options)}
				/>
			) : null}
			{preview?.kind === "shopping" ? (
				<ShoppingRestoreSheet
					file={preview.file}
					isImporting={isReplacing}
					onCancel={() => setPreview(null)}
					onStart={() => void restoreShopping(preview.file)}
				/>
			) : null}
		</>
	);
}

// 保存する1行。押すと、すぐに端末へ保存する（消えるものがないので、確認は挟まない）。
function SaveRow({
	label,
	note,
	save,
	instead,
}: {
	label: string;
	note: string;
	// 保存して、お知らせの文を返す（まだ使えないときは null）。
	save: (() => Promise<string>) | null;
	// ボタンの代わりに置くもの（ログインへの案内）。
	instead?: ReactNode;
}) {
	const action = useButtonAction();
	const [error, setError] = useState<string | null>(null);

	return (
		<>
			<SettingRow label={label} note={note}>
				{instead ?? (
					<Button
						variant="secondary"
						size="sm"
						aria-label={`${label}を保存`}
						status={action.status}
						pendingLabel="保存しています"
						errorLabel="失敗"
						successLabel="保存済み"
						disabled={save === null}
						onClick={() => {
							if (!save) {
								return;
							}

							setError(null);
							void action.run(async () => {
								try {
									showToast({ message: await save(), icon: "check" });
								} catch (cause) {
									setError(describeError(cause));

									return false;
								}
							});
						}}
					>
						保存
					</Button>
				)}
			</SettingRow>
			{error ? (
				<SettingMessage>
					<Note tone="error">{error}</Note>
				</SettingMessage>
			) : null}
		</>
	);
}
