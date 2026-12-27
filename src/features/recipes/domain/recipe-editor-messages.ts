import { recipeTagLimits } from "./recipe-tags";

// 保存できない理由。アプリには、サーバーの応答で届く。
export const recipeDraftProblems = {
	nameRequired: "レシピ名を入力してください。",
	emptyGroup:
		"材料のないグループがあります。材料を移すか、グループを削除してください。",
	invalidSourceUrl:
		"引用元のURLは、https:// か http:// で始まるアドレスを入れてください。",
};

// レシピのエディタの文。アプリにも渡す（{…} は、使うときに差し込む）。
export const recipeEditorMessages = {
	saveFailed: "レシピを保存できませんでした",
	headingHint:
		"＜下準備＞＜材料＞＜作り方＞＜メモ＞の見出しで区切ります。見出しがなければ、空行で区切った文章の内容から、材料と作り方を判別します。",
	// 本文の [[@ で、候補がないときの理由。
	otherLinks: {
		searchingUsers: "ユーザーを探しています…",
		noUsers:
			"全体公開のレシピがある人が、見つかりません。自分のレシピは、@ を付けずに [[ だけで選べます。",
		usersFailed: "ユーザーを探せませんでした。",
		loadingRecipes: "レシピを読み込んでいます…",
		noRecipes: "公開されているレシピが、見つかりません。",
		recipesFailed: "レシピを読み込めませんでした。",
	},
	noIngredients: "材料はまだありません。",
	unclassifiedTitle: "分類できなかった文章",
	unclassifiedHint:
		"見出し（＜材料＞＜作り方＞など）を付けると、保存されます。いまは、保存されません。",
	visibilityHints: {
		private: "自分だけが見られます",
		unlisted: "パスフレーズを知っている人が見られます",
		public: "ログインした人なら誰でも見られます",
	},
	sourceUrlBlocksPublishing: "引用元のURLがあるレシピは公開できません。",
	unlistedHint: "保存するとパスフレーズが作られ、レシピの画面で確認できます。",
	stocksWhenMade: {
		label: "作り置き",
		hint: "つくったとき、できあがりを在庫に入れる",
	},
	fixedAmount: {
		label: "この分量で作る",
		hint: "見る人が量を変えられないようにする（他のレシピから使うときも、いつも1回分）",
	},
	publicTagsHint: `公開したとき、みんなのレシピで探せます。${recipeTagLimits.maxPublicTags}つまで選べます。`,
	personalTagsHint: "自分だけに見えます（「昼ご飯」「お弁当」など）。",
	// 公開の注意。Web では、文の後ろに、プロフィールと利用規約へのリンクを付ける。
	publishNotes: {
		ownWords:
			"自分で考えたか、自分の言葉で書いたレシピだけを公開してください。",
		profile: "レシピと一緒に、アバター・表示名・ハンドルも公開されます",
		moderation: "内容は公開の前に自動で確認します",
	},
	publish: {
		title: "{visibility}で保存しますか？",
		confirm: "公開して保存",
	},
	overwrite: {
		title: "ほかの画面で、このレシピが保存されています",
		body: "別のタブや端末で、このレシピを開いたあとに保存されています。この画面の内容で上書きすると、そちらで保存した内容は消えます。やめると、この画面の入力はそのまま残ります（必要なら、本文をコピーしてから開き直してください）。",
		confirm: "上書きして保存",
	},
};
