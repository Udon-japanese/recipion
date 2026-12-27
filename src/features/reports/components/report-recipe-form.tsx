import type { CreateReportResult, UserReportReason } from "../domain/report";
import { recipeReportForm } from "../domain/report-forms";
import { ReportForm } from "./report-form";

type ReportRecipeFormProps = {
	onReport: (input: {
		reason: UserReportReason;
		detail: string;
	}) => Promise<CreateReportResult>;
	onClose: () => void;
};

// 他の人のレシピの通報。
export function ReportRecipeForm({ onReport, onClose }: ReportRecipeFormProps) {
	return (
		<ReportForm
			form={recipeReportForm}
			name="report-reason"
			onReport={onReport}
			onClose={onClose}
		/>
	);
}
