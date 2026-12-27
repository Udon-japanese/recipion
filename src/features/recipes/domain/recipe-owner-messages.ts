// 自分のレシピの操作（削除・限定公開のパスフレーズ）の文。アプリにも渡す。
export const recipeOwnerMessages = {
	delete: {
		title: "このレシピを削除しますか？",
		body: "削除すると、元に戻せません。",
		confirm: "削除する",
		failed: "レシピを削除できませんでした",
	},
	passphrase: {
		note: "ログインしていて、このパスフレーズか、共有したリンクを知っている人だけが見られます。",
		regenerateTitle: "パスフレーズを作り直しますか？",
		regenerateBody:
			"これまでに開けた人も、新しいパスフレーズを入れないと見られなくなります。共有したリンクも使えなくなります。",
		regenerated: "パスフレーズを作り直しました",
		regenerateFailed: "作り直せませんでした。もう一度お試しください",
	},
};
