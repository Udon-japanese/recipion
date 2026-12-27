import { useState } from "react";
import { Modal } from "#/components/dialog/modal";
import { Menu, type MenuItem } from "#/components/menu/menu";
import type { CreateReportResult, UserReportReason } from "../domain/report";
import { recipeReportForm, userNameReportForm } from "../domain/report-forms";
import type {
	CreateUserNameReportResult,
	UserNameReportReason,
} from "../domain/user-report";
import { ReportRecipeForm } from "./report-recipe-form";
import { ReportUserForm } from "./report-user-form";

type ReportMenuProps = {
	onReportRecipe: (input: {
		reason: UserReportReason;
		detail: string;
	}) => Promise<CreateReportResult>;
	onReportUser: (input: {
		reason: UserNameReportReason;
		detail: string;
	}) => Promise<CreateUserNameReportResult>;
	// 通報の前に並べる、ほかの操作（「このレシピをもとに作る」など）。
	extraItems?: readonly MenuItem[];
};

type Opened = "recipe" | "user" | null;

// 他の人のレシピの「その他」。通報を選ぶと、ダイアログでフォームを開く。
export function ReportMenu({
	onReportRecipe,
	onReportUser,
	extraItems = [],
}: ReportMenuProps) {
	const [opened, setOpened] = useState<Opened>(null);
	const close = () => setOpened(null);

	return (
		<>
			<Menu
				label="その他"
				icon="more-horizontal"
				items={[
					...extraItems,
					{
						label: recipeReportForm.title,
						icon: "alert-triangle",
						onSelect: () => setOpened("recipe"),
					},
					{
						label: userNameReportForm.title,
						icon: "alert-triangle",
						onSelect: () => setOpened("user"),
					},
				]}
			/>
			<Modal
				open={opened !== null}
				onOpenChange={(open) => {
					if (!open) close();
				}}
				title={
					opened === "user" ? userNameReportForm.title : recipeReportForm.title
				}
				narrow
			>
				{opened === "recipe" ? (
					<ReportRecipeForm onReport={onReportRecipe} onClose={close} />
				) : null}
				{opened === "user" ? (
					<ReportUserForm onReport={onReportUser} onClose={close} />
				) : null}
			</Modal>
		</>
	);
}
