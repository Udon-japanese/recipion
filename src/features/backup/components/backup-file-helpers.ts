import type { ShoppingBackupData } from "../domain/shopping-backup-file";

// バックアップの画面（在庫とレシピ、買い物メモ）で共通の小さな処理。

// 作ったファイルを、端末に保存する（ダウンロード）。
export function saveFileWithDownload(fileName: string, contents: string): void {
	const url = URL.createObjectURL(
		new Blob([contents], { type: "application/json" }),
	);
	const anchor = document.createElement("a");

	anchor.href = url;
	anchor.download = fileName;
	anchor.click();
	// クリックの処理が終わってから、URL を捨てる。
	setTimeout(() => URL.revokeObjectURL(url), 0);
}

export function formatCount(count: number): string {
	return count.toLocaleString("ja-JP");
}

// 保存した日時（日本時間）。
export function formatBackupDate(value: string): string {
	return new Intl.DateTimeFormat("ja-JP", {
		timeZone: "Asia/Tokyo",
		year: "numeric",
		month: "numeric",
		day: "numeric",
		hour: "numeric",
		minute: "2-digit",
	}).format(new Date(value));
}

export function describeShoppingContents(
	data: Pick<ShoppingBackupData, "items" | "stores" | "branches">,
): string {
	return `項目${formatCount(data.items.length)}件・店${formatCount(data.stores.length)}件・条件つきメモ${formatCount(data.branches.length)}件`;
}
