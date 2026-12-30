import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { ToastViewport } from "#/components/toast/toast-viewport";
import {
	buildBackupInventoryItem,
	buildBackupRecipe,
} from "#/test/builders/build-backup";
import { buildShoppingData } from "#/test/builders/build-shopping-backup";
import type {
	BackupExportDependencies,
	BackupImportDependencies,
} from "../application/backup-transfer";
import { createBackupFile } from "../domain/backup-file";
import { createShoppingBackupFile } from "../domain/shopping-backup-file";
import { BackupSection } from "./backup-section";

// 画面の上のお知らせ（showToast）を、見えるようにする。
beforeEach(() => {
	render(<ToastViewport />);
});

const now = new Date("2026-11-01T03:00:00.000Z");

function createDependencies() {
	const exportDependencies: BackupExportDependencies = {
		loadRecipePage: vi.fn(async () => ({
			recipes: [buildBackupRecipe()],
			nextOffset: null,
		})),
		loadInventory: vi.fn(async () => [buildBackupInventoryItem()]),
		loadDictionary: vi.fn(async () => [
			{ name: "マイだし", aliases: ["うちのだし"], unmanaged: false },
		]),
	};
	const importDependencies = {
		inspect: vi.fn(async () => ({
			ownedPublicIds: ["owned"],
			recipeCount: 1,
		})),
		importRecipes: vi.fn<BackupImportDependencies["importRecipes"]>(
			async (recipes) =>
				recipes.map((recipe) => ({
					filePublicId: recipe.publicId,
					publicId: recipe.publicId,
					status: recipe.publicId === "owned" ? "skipped" : "created",
					attachLinks: recipe.publicId !== "owned",
				})),
		),
		importLinks: vi.fn(async () => ({ dropped: 0 })),
		replaceInventory: vi.fn(async () => ({ items: 1, lots: 1 })),
		countPendingPurchases: vi.fn(async () => 0),
		mergeDictionary: vi.fn(async () => ({
			created: 1,
			aliases: 1,
			skipped: 0,
		})),
	} satisfies BackupImportDependencies;

	return { exportDependencies, importDependencies };
}

function createFile(contents: string, name = "backup.json"): File {
	return new File([contents], name, { type: "application/json" });
}

const backupText = JSON.stringify(
	createBackupFile(
		[buildBackupRecipe(), buildBackupRecipe({ publicId: "owned" })],
		[buildBackupInventoryItem()],
		now,
	),
);

const shoppingFile = createShoppingBackupFile(buildShoppingData(), now);

function renderSection({ loggedIn = true } = {}) {
	const { exportDependencies, importDependencies } = createDependencies();
	const replaceData = vi.fn(async () => {});
	const saveFile = vi.fn();
	const onAccountRestored = vi.fn();

	render(
		<BackupSection
			account={loggedIn ? { exportDependencies, importDependencies } : null}
			login={loggedIn ? undefined : <a href="/login">ログイン</a>}
			shopping={{ loadData: async () => buildShoppingData(), replaceData }}
			onAccountRestored={onAccountRestored}
			saveFile={saveFile}
			now={() => now}
		/>,
	);

	return { importDependencies, replaceData, saveFile, onAccountRestored };
}

function choose(contents: string) {
	return userEvent
		.setup()
		.upload(screen.getByLabelText("戻すファイル"), createFile(contents));
}

describe("BackupSection（保存）", () => {
	it("在庫とレシピを、1つの JSON ファイルにして保存する", async () => {
		const { saveFile } = renderSection();

		await userEvent.click(
			screen.getByRole("button", { name: "在庫とレシピを保存" }),
		);

		expect(
			await screen.findByText("保存しました（レシピ1件・在庫1品目）"),
		).toBeInTheDocument();
		const [fileName, contents] = saveFile.mock.calls[0] ?? [];

		expect(fileName).toBe("recipion-backup-2026-11-01.json");
		expect(JSON.parse(contents)).toMatchObject({
			format: "recipion-backup",
			version: 3,
			recipes: [{ publicId: "nikujaga" }],
			inventory: [{ name: "卵" }],
			dictionary: [{ name: "マイだし", aliases: ["うちのだし"] }],
		});
	});

	it("買い物メモは、ログインしていなくても保存でき、購入済みの項目は入れない", async () => {
		const { saveFile } = renderSection({ loggedIn: false });

		expect(screen.getByRole("link", { name: "ログイン" })).toBeInTheDocument();
		await userEvent.click(
			screen.getByRole("button", { name: "買い物メモを保存" }),
		);

		await waitFor(() => expect(saveFile).toHaveBeenCalledTimes(1));
		const [fileName, contents] = saveFile.mock.calls[0] ?? [];

		expect(fileName).toBe("recipion-shopping-2026-11-01.json");
		expect(
			JSON.parse(contents).items.map((item: { id: string }) => item.id),
		).toEqual(["item-egg", "item-mince"]);
	});
});

describe("BackupSection（戻す）", () => {
	it("在庫とレシピのファイルは、何が変わるかを見せ、決めてから戻す", async () => {
		const { importDependencies, onAccountRestored } = renderSection();

		await choose(backupText);

		expect(
			await screen.findByRole("checkbox", { name: "レシピを1件足す" }),
		).toBeChecked();
		expect(screen.getByText(/もうある1件はそのまま/u)).toBeInTheDocument();
		expect(
			screen.getByRole("checkbox", { name: "在庫を1品目に置き換える" }),
		).toBeChecked();
		expect(importDependencies.importRecipes).not.toHaveBeenCalled();

		await userEvent.click(
			screen.getByRole("button", { name: "置き換えて戻す" }),
		);

		expect(
			await screen.findByText(
				/レシピを1件入れました（1件は、もうあったので飛ばしました）/u,
			),
		).toBeInTheDocument();
		expect(importDependencies.replaceInventory).toHaveBeenCalledTimes(1);
		expect(onAccountRestored).toHaveBeenCalledTimes(1);
	});

	it("在庫を外すと、レシピだけを足す", async () => {
		const { importDependencies } = renderSection();

		await choose(backupText);
		await userEvent.click(
			await screen.findByRole("checkbox", { name: /在庫を/u }),
		);
		await userEvent.click(screen.getByRole("button", { name: "戻す" }));

		expect(
			await screen.findByText(/レシピを1件入れました/u),
		).toBeInTheDocument();
		expect(importDependencies.replaceInventory).not.toHaveBeenCalled();
	});

	it("買い物メモのファイルは、中を見て見分け、注意を見せてから置き換える（ログインは要らない）", async () => {
		const { replaceData } = renderSection({ loggedIn: false });

		await choose(JSON.stringify(shoppingFile));

		expect(
			await screen.findByText(
				/いまの買い物メモ（購入済みの項目も含めて）は消えて/u,
			),
		).toBeInTheDocument();
		expect(replaceData).not.toHaveBeenCalled();

		await userEvent.click(
			screen.getByRole("button", { name: "置き換えて戻す" }),
		);

		expect(replaceData).toHaveBeenCalledWith(shoppingFile);
		expect(
			await screen.findByText(/買い物メモを、ファイルの内容（項目2件/u),
		).toBeInTheDocument();
	});

	it("ログインしていないときに、在庫とレシピのファイルを選んだら、ログインが要ると伝える", async () => {
		const { importDependencies } = renderSection({ loggedIn: false });

		await choose(backupText);

		expect(await screen.findByRole("alert")).toHaveTextContent(
			"ログインしてください",
		);
		expect(importDependencies.inspect).not.toHaveBeenCalled();
	});

	it("ドラッグ＆ドロップしたファイルも、同じ確認を出す", async () => {
		renderSection();

		const card = screen
			.getByRole("button", { name: "ファイルを選ぶ" })
			.closest("section")?.lastElementChild;

		if (!card) throw new Error("戻す欄が見つかりません");

		fireEvent.drop(card, {
			dataTransfer: { files: [createFile(JSON.stringify(shoppingFile))] },
		});

		expect(
			await screen.findByRole("alertdialog", {
				name: "買い物メモを置き換えますか",
			}),
		).toBeInTheDocument();
	});

	it.each([
		["ほかのアプリのファイル", JSON.stringify({ format: "other" })],
		["JSON ではないファイル", "こんにちは"],
	])("%sは、理由を出して、何も書き込まない", async (_, contents) => {
		const { importDependencies, replaceData } = renderSection();

		await choose(contents);

		expect(await screen.findByRole("alert")).toHaveTextContent(
			"れしぴょんで保存したファイルではありません",
		);
		expect(importDependencies.inspect).not.toHaveBeenCalled();
		expect(replaceData).not.toHaveBeenCalled();
	});
});
