// 限定公開のレシピを共有するリンク。パスフレーズは、URL のフラグメント（#p=…）に入れる。
// フラグメントは、サーバーへのリクエストにも、Referer にも入らない（アクセスのログに残らない）。
// 開いた側は、読んだらすぐに URL から消す（shared-passphrase-storage.ts）。

import { passphraseCharacterClass } from "./passphrase-words";

const passphraseKey = "p";
const passphraseLabel = "パスフレーズ：";

// 共有された文から、パスフレーズを読むための決まり（アプリにも渡す）。
export const unlistedShareRules = {
	passphraseKey,
	passphraseLabel,
	passphraseCharacterClass,
	// リンクに添える文（リンクが開けないときのために、パスフレーズも書く）。
	shareText: `レシピ「{name}」（限定公開）\n${passphraseLabel}{passphrase}`,
};

// レシピが見つからないときに、限定公開のパスフレーズを聞く画面の文（アプリにも渡す）。
export const recipeUnlockMessages = {
	title: "レシピが見つかりません",
	hint: "限定公開のレシピは、作者から教えてもらったパスフレーズを入力すると、見られます。",
	empty: "パスフレーズを入力してください",
	wrong: "パスフレーズが違うか、レシピが見つかりません。",
	locked:
		"間違いが続いたため、しばらく試せません。1時間ほど待ってから、お試しください。",
	failed: "確認できませんでした。もう一度お試しください",
};

export function buildUnlistedShareUrl(
	origin: string,
	publicId: string,
	passphrase: string,
): string {
	const fragment = new URLSearchParams({ [passphraseKey]: passphrase });

	return `${origin}/recipes/${encodeURIComponent(publicId)}#${fragment.toString()}`;
}

export function buildUnlistedShareText(
	recipeName: string,
	passphrase: string,
): string {
	return unlistedShareRules.shareText
		.replace("{name}", () => recipeName)
		.replace("{passphrase}", () => passphrase);
}

// パスフレーズの部分（先頭から、語に使う文字が続くところまで）。
const leadingPassphrasePattern = new RegExp(
	`^${passphraseCharacterClass}+`,
	"u",
);

// location.hash（「#p=…」）から、パスフレーズを読む。なければ null。
// 先頭から、ひらがなが続くところまでだけを使う。リンクと、添えた文をまとめてアドレスバーに貼ると、
// Chrome は改行を詰めて、文をフラグメントの続きにする（「…さけレシピ「…」」。Mac の Chrome で確認）。
export function readPassphraseFromHash(hash: string): string | null {
	const value = new URLSearchParams(hash.replace(/^#/u, ""))
		.get(passphraseKey)
		?.trim()
		.match(leadingPassphrasePattern)?.[0];

	return value ?? null;
}
