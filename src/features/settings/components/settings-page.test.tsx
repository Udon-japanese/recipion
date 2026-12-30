import { cleanup, render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState } from "react";
import { afterEach, describe, expect, it } from "vitest";
import { readExpiryEstimateLevel } from "#/features/inventory/infrastructure/expiry-estimate-level-storage";
import { standInModeItem } from "#/features/recipes/infrastructure/stand-in-mode-storage";
import { SettingsPage, type SettingsTab } from "./settings-page";

function setWide(isWide: boolean) {
	Object.defineProperty(window, "matchMedia", {
		configurable: true,
		value: (query: string) => ({
			matches: isWide && query.includes("min-width"),
			addEventListener: () => {},
			removeEventListener: () => {},
		}),
	});
}

afterEach(() => {
	cleanup();
	localStorage.clear();
	Reflect.deleteProperty(window, "matchMedia");
});

function TestSettingsPage({
	initialTab,
	loggedIn = false,
	count,
}: {
	initialTab?: SettingsTab;
	loggedIn?: boolean;
	count?: number;
}) {
	const [tab, setTab] = useState(initialTab);

	return (
		<SettingsPage
			tab={tab}
			onOpenTab={setTab}
			onBack={() => setTab(undefined)}
			accountEntry={<p>アカウントの行</p>}
			householdSize={loggedIn ? <p>人数の行</p> : undefined}
			ingredientSummary={loggedIn ? { count } : undefined}
			ingredients={<p>材料の欄</p>}
			data={<p>バックアップの欄</p>}
			account={loggedIn ? <p>アカウントの欄</p> : undefined}
		/>
	);
}

describe("SettingsPage（狭い画面）", () => {
	it("一覧でいまの値が分かり、行を押したシートで選ぶと、保存して閉じる", async () => {
		const user = userEvent.setup();

		render(<TestSettingsPage />);

		const row = screen.getByRole("button", { name: /期限の目安/u });

		expect(row).toHaveTextContent("確実なものだけ");

		await user.click(row);
		await user.click(
			within(screen.getByRole("dialog")).getByRole("radio", {
				name: /すべて/u,
			}),
		);

		expect(screen.queryByRole("dialog")).toBeNull();
		expect(row).toHaveTextContent("すべて");
		expect(readExpiryEstimateLevel(localStorage)).toBe("all");
	});

	it("矢印キーで選び直している間は、シートを閉じない", async () => {
		const user = userEvent.setup();

		render(<TestSettingsPage />);
		await user.click(screen.getByRole("button", { name: /冷凍野菜で代用/u }));
		screen.getByRole("radio", { name: /自動/u }).focus();
		await user.keyboard("{ArrowDown}");

		expect(screen.getByRole("dialog")).toBeInTheDocument();
		expect(standInModeItem.read(localStorage)).toBe("ask");
	});

	it("材料の数は、分かるまで「0件」と見せない。押すと別の画面が開き、戻れる", async () => {
		const user = userEvent.setup();
		const { rerender } = render(<TestSettingsPage loggedIn />);
		const row = screen.getByRole("button", { name: /材料と呼び名/u });

		expect(row).not.toHaveTextContent("件");

		rerender(<TestSettingsPage loggedIn count={24} />);
		expect(row).toHaveTextContent("24件");

		await user.click(row);
		expect(screen.getByText("材料の欄")).toBeInTheDocument();
		expect(screen.queryByText("アカウントの行")).toBeNull();

		await user.click(screen.getByRole("button", { name: "設定の一覧に戻る" }));
		expect(screen.getByText("アカウントの行")).toBeInTheDocument();
	});

	it("ログインしていないときに、アカウントを開こうとすると、一覧を出す", () => {
		render(<TestSettingsPage initialTab="account" />);

		expect(screen.getByText("アカウントの行")).toBeInTheDocument();
	});
});

describe("SettingsPage（広い画面）", () => {
	it("選択肢をその場で切り替え、説明は選んだものに変わる", async () => {
		setWide(true);
		const user = userEvent.setup();

		render(<TestSettingsPage />);
		await user.click(screen.getByRole("button", { name: "毎回選ぶ" }));

		expect(standInModeItem.read(localStorage)).toBe("ask");
		expect(screen.getByText(/使うかどうかを毎回選びます/u)).toBeInTheDocument();
		expect(screen.queryByRole("dialog")).toBeNull();
	});

	it("分類を、押す・矢印キー・Home/End で切り替える", async () => {
		setWide(true);
		const user = userEvent.setup();

		render(<TestSettingsPage loggedIn />);
		await user.click(screen.getByRole("tab", { name: "バックアップ" }));
		expect(screen.getByRole("tabpanel")).toHaveTextContent("バックアップの欄");

		await user.keyboard("{ArrowDown}");
		expect(screen.getByRole("tab", { name: "アカウント" })).toHaveFocus();
		expect(screen.getByRole("tabpanel")).toHaveTextContent("アカウントの欄");

		await user.keyboard("{Home}");
		expect(screen.getByRole("tab", { name: "料理と在庫" })).toHaveFocus();
		expect(screen.getByRole("tabpanel")).toHaveTextContent("人数の行");
	});

	it("ログインしていないときは、アカウントを出さない", () => {
		setWide(true);
		render(<TestSettingsPage initialTab="account" />);

		expect(screen.queryByRole("tab", { name: "アカウント" })).toBeNull();
		expect(screen.getByRole("tab", { name: "料理と在庫" })).toHaveAttribute(
			"aria-selected",
			"true",
		);
	});
});
