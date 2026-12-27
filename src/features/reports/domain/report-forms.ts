import {
	type CreateReportResult,
	reportDetailMaxLength,
	reportReasonLabels,
	type UserReportReason,
	userReportReasons,
} from "./report";
import {
	type CreateUserNameReportResult,
	type UserNameReportReason,
	userNameReportDetailMaxLength,
	userNameReportReasonLabels,
	userNameReportReasons,
} from "./user-report";

export type ReportFormDefinition<
	Reason extends string,
	Result extends string,
> = {
	title: string;
	legend: string;
	reasons: readonly { value: Reason; label: string }[];
	initialReason: Reason;
	detailMaxLength: number;
	// 結果ごとの文。created だけが、送れたとき。
	resultMessages: Record<Result, string>;
};

export const reportFailedMessage =
	"通報できませんでした。もう一度お試しください";

// 他の人のレシピの通報（権利の侵害・不適切な内容など）。アプリにも渡す。
export const recipeReportForm: ReportFormDefinition<
	UserReportReason,
	CreateReportResult
> = {
	title: "このレシピを通報",
	legend: "通報の理由",
	reasons: userReportReasons.map((value) => ({
		value,
		label: reportReasonLabels[value],
	})),
	initialReason: "inappropriate",
	detailMaxLength: reportDetailMaxLength,
	resultMessages: {
		created: "通報しました。ご連絡ありがとうございます。",
		"not-found": "このレシピは通報できません。",
		"own-recipe": "自分のレシピは通報できません。",
		duplicate: "このレシピは、すでに通報しています。",
		limit: "今日の通報の上限に達しました。明日お試しください。",
	},
};

// 他の人のユーザー名（表示名・ハンドル）の通報（不適切な名前・なりすましなど）。アプリにも渡す。
export const userNameReportForm: ReportFormDefinition<
	UserNameReportReason,
	CreateUserNameReportResult
> = {
	title: "作者の名前を通報",
	legend: "理由",
	reasons: userNameReportReasons.map((value) => ({
		value,
		label: userNameReportReasonLabels[value],
	})),
	initialReason: "inappropriate",
	detailMaxLength: userNameReportDetailMaxLength,
	resultMessages: {
		created: "通報しました。ご連絡ありがとうございます。",
		"not-found": "このユーザーは通報できません。",
		"own-profile": "自分は通報できません。",
		duplicate: "このユーザー名は、すでに通報しています。",
		limit: "今日の通報の上限に達しました。明日お試しください。",
	},
};
