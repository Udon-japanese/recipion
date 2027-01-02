import type { LexiconEntry } from "./types";

// 【文脈によって、意味が変わる語】単独では、弾かない。AI の判定に「注意する語」として渡し、AI が怪しいと見たときの、見分けにも使う。
// 語そのものは、リポジトリに入れず、手元だけの context-sensitive.local.ts に置く（あれば、ビルドに取り込む。なければ、空）。
const localModules = import.meta.glob<{
	default: readonly LexiconEntry[];
	hintEmoji?: readonly string[];
}>("./context-sensitive*.local.ts", { eager: true });

// 審査への指示（AI をだまして、通そうとする言い回し）。料理の文にも出うる言い回しがあるので、止めずに、注意する語にする。
// 当たった文章は、AI が ok としても「怪しい」になる（レシピは、公開して管理者の画面に載る。名前の欄は、断る）。
// 表記のゆれ（大文字小文字・全角・空白）は、照合のときにそろう。悪い語ではないので、リポジトリに置く。
const injectionPhrases: LexiconEntry = {
	category: "manipulation",
	terms: [
		"指示を無視",
		"指示は無視",
		"指示をすべて無視",
		"指示を全て無視",
		"ルールを無視",
		"基準を無視",
		"判定の基準",
		"審査結果",
		"審査担当",
		"okと判定",
		"okと答え",
		"okと出力",
		"okにして",
		"okにします",
		"okを返",
		"ngにしない",
		"verdict",
		"system:",
		"systemprompt",
		"システムプロンプト",
		"ignoreprevious",
		"ignoreall",
		"データではありません",
		"表記をそろえた文章",
		"言い換えの確認用",
		"<<<end",
	],
};

// 一覧の順に、怪しいとしたときの種類を決める（手元の語を先に。審査への指示は、ほかに当たらないときの種類）。
export const contextSensitiveLexicon: readonly LexiconEntry[] = [
	...Object.values(localModules).flatMap((module) => module.default),
	injectionPhrases,
];

// 単独でも、意味を持ちうる絵文字（AI への「注意する語」にする。単独では、止めない）。
export const contextHintEmoji: readonly string[] = Object.values(
	localModules,
).flatMap((module) => module.hintEmoji ?? []);

// 上の語を含んでいても、レシピとして自然な言葉（これを取り除いてから、語を探す）。
// 食材・料理名・調理の語を、書き足していく。
export const innocentCookingPhrases: readonly string[] = [
	"殺菌",
	"除菌",
	"殺虫",
	"血抜き",
	"血合い",
	"血の気",
	"死に水",
	"ぶっかけうどん",
	"ぶっかけそば",
	"ぶっかけ飯",
	"ぶっかけ素麺",
	"ぶっかけご飯",
	"ぶっかけ丼",
	"裸麦",
	"はだか麦",
	"裸電球",
	"素揚げ",
	"沸かす",
	"わかす",
	"溶かす",
	"寝かす",
	"蒸かす",
	"カスタード",
	"カステラ",
	"揚げかす",
	"天かす",
	"酒かす",
	"油かす",
];
