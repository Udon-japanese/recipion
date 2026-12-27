import { userNameReportForm } from "../domain/report-forms";
import type {
	CreateUserNameReportResult,
	UserNameReportReason,
} from "../domain/user-report";
import { ReportForm } from "./report-form";

type ReportUserFormProps = {
	onReport: (input: {
		reason: UserNameReportReason;
		detail: string;
	}) => Promise<CreateUserNameReportResult>;
	onClose: () => void;
};

// 他の人のユーザー名（表示名・ハンドル）の通報。
export function ReportUserForm({ onReport, onClose }: ReportUserFormProps) {
	return (
		<ReportForm
			form={userNameReportForm}
			name="report-user-reason"
			onReport={onReport}
			onClose={onClose}
		/>
	);
}
