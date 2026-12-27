// 名前や単位を見比べるときの形：全角半角・大文字小文字・前後の空白の違いをそろえる。
export function foldText(text: string): string {
	return text.normalize("NFKC").trim().toLocaleLowerCase("ja-JP");
}
