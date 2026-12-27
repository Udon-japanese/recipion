import { describe, expect, it } from "vitest";
import {
	recipeReportForm,
	reportFailedMessage,
	userNameReportForm,
} from "./report-forms";

// アプリ（Kotlin）が読むデータ。正本は TS。変えたら `nr test -u` で書き出し直す。
describe("アプリと共有する通報のデータ", () => {
	it("書き出した理由と文が、今の TS と合っている", async () => {
		await expect(
			`${JSON.stringify(
				{
					recipe: recipeReportForm,
					userName: userNameReportForm,
					failedMessage: reportFailedMessage,
				},
				null,
				"\t",
			)}\n`,
		).toMatchFileSnapshot("../../../../shared-data/generated/report.json");
	});
});
