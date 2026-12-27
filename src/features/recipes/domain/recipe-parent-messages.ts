import type { ConflictChoice } from "./merge-recipe-snapshot";

// 「〇〇さんの『△△』」。authorName は、自分のレシピなら null。
export function describeParentRecipe(
	name: string,
	authorName: string | null,
): string {
	return `${authorName ? `${authorName}さんの` : ""}『${name}』`;
}

export function describeForkNotice(
	name: string,
	authorName: string | null,
): string {
	return `${describeParentRecipe(name, authorName)}をもとに作っています。保存すると、もとにしたレシピがレシピの画面に表示されます。`;
}

export const parentMergedNotice =
	"もとのレシピの変更を取り込んだ内容です。確かめて保存すると、取り込みが終わります。";

export function describeParentMergeLead(
	parent: { name: string; authorName: string | null },
	conflictCount: number,
): string {
	const conflicts =
		conflictCount > 0
			? `両方で変わったところが${conflictCount}か所あります。どちらにするかを選んでください。`
			: "";

	return `${describeParentRecipe(parent.name, parent.authorName)}で変わったところを、このレシピに当てます。このレシピで直したところは、残します。${conflicts}`;
}

export const conflictChoiceOptions: readonly {
	value: ConflictChoice;
	label: string;
}[] = [
	{ value: "parent", label: "もとのレシピの行にする" },
	{ value: "mine", label: "このレシピの行のままにする" },
	{ value: "both", label: "両方を残す" },
];

// もとのレシピの変更を取り込む画面の文。アプリにも渡す。
export const parentMergeMessages = {
	title: "もとのレシピの変更を取り込む",
	sources: {
		parent: "もとのレシピの変更",
		mine: "このレシピで直したところ",
	},
	conflict: {
		title: "両方で変わっています",
		parent: "もとのレシピ",
		mine: "このレシピ",
		removed: "（消した）",
		legend: "どちらにしますか",
	},
	openEditor: "エディタで開く",
	dismiss: "今回の変更は取り込まない",
	chooseAll: "両方で変わったところを、すべて選ぶと、エディタで開けます。",
	nothing: "取り込める変更はありません。",
	comparedAgain:
		"もとのレシピが、また変わりました。最新の内容で、比べ直しました。",
	dismissFailed: "うまくいきませんでした。もう一度お試しください",
};
