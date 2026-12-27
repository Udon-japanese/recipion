import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { displayedDate, typeDate } from "#/test/date-field-helpers";
import {
	expectExpiryKind,
	openExpiryDetails,
} from "#/test/expiry-fields-helpers";
import { addDays, toDateString } from "../../domain/inventory-lot";
import { InventoryRegistrationPanel } from "./registration-panel";
import { useInventoryRegistration } from "./use-inventory-registration";

type HarnessProps = Parameters<typeof useInventoryRegistration>[0];

// 登録のパネルを、開いた状態で出す（状態は、開く側が持つ）。
function Harness(props: HarnessProps) {
	const registration = useInventoryRegistration(props);

	return (
		<InventoryRegistrationPanel
			open
			onOpenChange={() => {}}
			registration={registration}
		/>
	);
}

type User = ReturnType<typeof userEvent.setup>;

// 数え方は、保存方法・期限と一緒に、たたんだ行の中にある。
async function chooseTrackingMode(user: User, label: string) {
	await openExpiryDetails(user);
	await user.click(
		within(screen.getByRole("group", { name: "数え方" })).getByRole("button", {
			name: label,
		}),
	);
}

function expectTrackingMode(label: string) {
	expect(
		screen.getByRole("button", { name: /^保存方法・期限・数え方/u }),
	).toHaveTextContent(label);
}

// 入れたもの（続けて追加したときの一覧）。
async function findAddedList() {
	return (await screen.findByText(/入れたもの/u)).closest("output");
}

afterEach(() => {
	// 覚えた期限（過去の入力）が、テストの間で残らないようにする。
	localStorage.clear();
});

describe("InventoryRegistrationPanel", () => {
	it("カタログにある食材は、単位と管理方法を自動で入れ、数量つきで登録する", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});
		const onRegistered = vi.fn();

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={onRegistered}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "卵");

		// 卵は、「個」で、正確に管理
		expect(screen.getByRole("combobox", { name: "在庫の単位" })).toHaveValue(
			"count:個",
		);
		expectTrackingMode("正確");

		await user.type(screen.getByLabelText(/^数量/u), "6");
		await user.click(screen.getByRole("button", { name: "追加" }));

		await waitFor(() =>
			expect(registerInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({
					ingredientName: "卵",
					stockUnitCode: "count",
					stockUnitLabel: "個",
					trackingMode: "exact",
					categoryId: "eggs",
					initialQuantity: 6,
					transactionId: expect.any(String),
				}),
			),
		);
		expect(onRegistered).toHaveBeenCalledTimes(1);
		expect(await findAddedList()).toHaveTextContent("卵 6個");
		expect(screen.getByLabelText("食材名")).toHaveValue("");
	});

	it("カテゴリは名前から推定し、選び直した日用品で登録する。登録したら、選んだカテゴリは推定に戻る", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={vi.fn()}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "トイレットペーパー");
		expect(screen.getByLabelText("カテゴリ")).toHaveValue("household");

		await user.selectOptions(screen.getByLabelText("カテゴリ"), "other");
		await user.selectOptions(screen.getByLabelText("カテゴリ"), "household");
		await user.click(screen.getByRole("button", { name: "追加" }));

		await waitFor(() =>
			expect(registerInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({
					ingredientName: "トイレットペーパー",
					categoryId: "household",
				}),
			),
		);

		await user.type(screen.getByLabelText("食材名"), "卵");
		expect(screen.getByLabelText("カテゴリ")).toHaveValue("eggs");
	});

	it("在庫にある食材は、カテゴリの欄を出さず、在庫のカテゴリのまま送る", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={vi.fn()}
				findExistingItem={() => ({
					stockUnitCode: "count",
					stockUnitLabel: "個",
					categoryId: "other",
					purchaseUnits: [],
				})}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "卵");
		expect(screen.queryByLabelText("カテゴリ")).not.toBeInTheDocument();

		await user.type(screen.getByLabelText(/^数量/u), "2");
		await user.click(screen.getByRole("button", { name: "追加" }));

		await waitFor(() =>
			expect(registerInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({ categoryId: "other" }),
			),
		);
	});

	it("個数の食材は、換算の行（1個＝110g）を決めて登録でき、候補から選べ、買い物メモの記憶にも覚える", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});
		const remember = vi.fn().mockResolvedValue(undefined);

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={() => {}}
				purchaseUnitMemory={{ candidates: () => [], remember }}
				findExistingItem={() => ({
					stockUnitCode: "count",
					stockUnitLabel: "個",
					categoryId: null,
					purchaseUnits: [
						{ label: "個", quantity: 200, quantityUnitLabel: "g" },
						{ label: "パック", quantity: 3, quantityUnitLabel: "個" },
					],
				})}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "冷凍うどん");
		await user.type(screen.getByLabelText(/^数量/u), "6");
		await user.click(screen.getByRole("button", { name: /^換算/u }));

		// 候補は、在庫の単位（個）と同じ呼び名のものだけ。
		expect(screen.getByRole("button", { name: "1個＝200g" })).toBeVisible();
		expect(screen.queryByRole("button", { name: "1パック＝3個" })).toBeNull();

		await user.type(
			screen.getByLabelText("冷凍うどんの換算の、1つあたりの量"),
			"110",
		);
		await user.click(screen.getByRole("button", { name: "追加" }));

		await waitFor(() =>
			expect(registerInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({
					initialQuantity: 6,
					// 冷凍うどんは、期限の目安（冷凍）も入る。
					lot: expect.objectContaining({
						purchaseUnit: {
							label: "個",
							quantity: 110,
							quantityUnitLabel: "g",
						},
					}),
				}),
			),
		);
		expect(remember).toHaveBeenCalledWith(
			"冷凍うどん",
			{ label: "個", quantity: 110, quantityUnitLabel: "g" },
			expect.any(String),
		);
	});

	it("在庫が袋なら、換算の右の「その他」で「1袋＝6枚」を決めて登録できる", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={() => {}}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "米粉パン");
		await user.selectOptions(
			screen.getByRole("combobox", { name: "在庫の単位" }),
			"袋",
		);
		await user.type(screen.getByLabelText(/^数量/u), "1");
		await user.click(screen.getByRole("button", { name: /^換算/u }));
		await user.type(
			screen.getByLabelText("米粉パンの換算の、1つあたりの量"),
			"6",
		);
		await user.selectOptions(
			screen.getByLabelText("米粉パンの換算の、1つあたりの単位"),
			"その他",
		);
		await user.type(
			screen.getByLabelText("米粉パンの換算の、1つあたりの単位の呼び名"),
			"枚",
		);

		// たたんだ行の要約も、保存されるとおりに見せる。
		expect(
			screen.getByRole("button", { name: /^換算1袋＝6枚/u }),
		).toBeVisible();

		await user.click(screen.getByRole("button", { name: "追加" }));

		await waitFor(() =>
			expect(registerInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({
					stockUnitLabel: "袋",
					initialQuantity: 1,
					lot: expect.objectContaining({
						purchaseUnit: { label: "袋", quantity: 6, quantityUnitLabel: "枚" },
					}),
				}),
			),
		);
	});

	it("在庫にある食材は、在庫の単位をその単位に固定する（違う単位の数を、その単位の数として足さない）", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={() => {}}
				findExistingItem={(name) =>
					name === "米粉パン"
						? {
								stockUnitCode: "count",
								stockUnitLabel: "袋",
								categoryId: null,
								purchaseUnits: [],
							}
						: null
				}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "米粉パン");

		const unit = screen.getByRole("combobox", { name: "在庫の単位" });

		expect(unit).toHaveValue("count:袋");
		expect(
			within(unit)
				.getAllByRole("option")
				.map((option) => option.textContent),
		).toEqual(["袋"]);
		expect(unit).toHaveAccessibleDescription(/在庫にあるので、単位は袋/u);

		await user.type(screen.getByLabelText(/^数量/u), "1");
		await user.click(screen.getByRole("button", { name: "追加" }));

		await waitFor(() =>
			expect(registerInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({
					stockUnitCode: "count",
					stockUnitLabel: "袋",
					initialQuantity: 1,
				}),
			),
		);
	});

	it("換算を決めないときは、ロットに換算を付けない。有無だけで管理する食材には、換算の行を出さない", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={() => {}}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "卵");
		await user.click(screen.getByRole("button", { name: "追加" }));
		await waitFor(() => expect(registerInventoryItem).toHaveBeenCalled());
		expect(registerInventoryItem.mock.calls[0]?.[0].lot).toEqual({});

		await user.type(screen.getByLabelText("食材名"), "塩");

		expect(screen.queryByRole("button", { name: /^換算/u })).toBeNull();
	});

	it("重さの食材（在庫の単位が g）も、呼び名を入れて換算（1パック＝300g）を決めて登録できる。候補は呼び名で絞らない", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={() => {}}
				findExistingItem={() => ({
					stockUnitCode: "g",
					stockUnitLabel: "g",
					categoryId: null,
					purchaseUnits: [
						{ label: "枚", quantity: 250, quantityUnitLabel: "g" },
					],
				})}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "鶏もも肉");
		await user.type(screen.getByLabelText(/^数量/u), "600");
		await user.click(screen.getByRole("button", { name: /^換算/u }));

		expect(screen.getByRole("button", { name: "1枚＝250g" })).toBeVisible();

		const label = screen.getByLabelText("鶏もも肉の換算の、買った単位");

		await user.clear(label);
		await user.type(label, "パック");
		await user.type(
			screen.getByLabelText("鶏もも肉の換算の、1つあたりの量"),
			"300",
		);
		await user.click(screen.getByRole("button", { name: "追加" }));

		await waitFor(() =>
			expect(registerInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({
					stockUnitCode: "g",
					initialQuantity: 600,
					lot: expect.objectContaining({
						purchaseUnit: {
							label: "パック",
							quantity: 300,
							quantityUnitLabel: "g",
						},
					}),
				}),
			),
		);
	});

	// 1文字ずつ打つと、途中でカタログの食材（塩・卵・牛乳）を通る。その単位・管理方法を、カタログにない名前に残さない。
	it.each([
		{ name: "塩こうじ", passes: "塩（数えない）" },
		{ name: "醤油麹", passes: "醤油（ml・数えない）" },
		{ name: "卵豆腐", passes: "卵（個）" },
		{ name: "牛乳パン", passes: "牛乳（ml）" },
	])(
		"カタログにない「$name」は、$passes を通っても、g・だいたいに戻り、換算の呼び名と単位を自由に選べる",
		async ({ name }) => {
			const user = userEvent.setup();

			render(
				<Harness registerInventoryItem={vi.fn()} onRegistered={() => {}} />,
			);

			await user.type(screen.getByLabelText("食材名"), name);

			expect(screen.getByRole("combobox", { name: "在庫の単位" })).toHaveValue(
				"g:g",
			);
			expectTrackingMode("だいたい");

			await user.click(screen.getByRole("button", { name: /^換算/u }));

			expect(
				screen.getByLabelText(`${name}の換算の、買った単位`),
			).toBeEnabled();
			expect(
				within(screen.getByLabelText(`${name}の換算の、1つあたりの単位`))
					.getAllByRole("option")
					.map((option) => option.textContent),
			).toEqual(["g", "kg", "ml", "L", "その他"]);
		},
	);

	it("自分で選んだ単位・管理方法は、カタログにない名前に直しても残す", async () => {
		const user = userEvent.setup();

		render(<Harness registerInventoryItem={vi.fn()} onRegistered={() => {}} />);

		await user.type(screen.getByLabelText("食材名"), "ズッキーニ");
		await user.selectOptions(
			screen.getByRole("combobox", { name: "在庫の単位" }),
			"本",
		);
		await chooseTrackingMode(user, "正確");
		await user.type(screen.getByLabelText("食材名"), "（黄）");

		expect(screen.getByRole("combobox", { name: "在庫の単位" })).toHaveValue(
			"count:本",
		);
		expectTrackingMode("正確");
	});

	it("数量が空欄なら、食材だけを登録する（初期数量0）", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={() => {}}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "醤油");
		await user.click(screen.getByRole("button", { name: "追加" }));

		await waitFor(() =>
			expect(registerInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({
					ingredientName: "醤油",
					stockUnitCode: "ml",
					initialQuantity: 0,
				}),
			),
		);
	});

	it("数量が負なら、送信せずに理由を表示する", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn();

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={() => {}}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "薄力粉");
		await user.type(screen.getByLabelText(/^数量/u), "-5");
		await user.click(screen.getByRole("button", { name: "追加" }));

		expect((await screen.findByRole("alert")).textContent).toContain(
			"数量を確認してください",
		);
		expect(registerInventoryItem).not.toHaveBeenCalled();
	});

	it("食材名が空なら、送信せずに理由を表示する", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn();

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={() => {}}
			/>,
		);

		await user.click(screen.getByRole("button", { name: "追加" }));

		expect((await screen.findByRole("alert")).textContent).toContain(
			"食材名を入力してください",
		);
		expect(registerInventoryItem).not.toHaveBeenCalled();
	});

	it("続けて追加すると、入れたものを順に並べる（数量のないものは、名前だけ）", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={() => {}}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "卵");
		await user.type(screen.getByLabelText(/^数量/u), "6");
		await user.click(screen.getByRole("button", { name: "追加" }));
		await waitFor(() => expect(registerInventoryItem).toHaveBeenCalledTimes(1));

		await user.type(screen.getByLabelText("食材名"), "塩");
		await user.click(screen.getByRole("button", { name: "追加" }));
		await waitFor(() => expect(registerInventoryItem).toHaveBeenCalledTimes(2));

		expect(await findAddedList()).toHaveTextContent("卵 6個、塩");
	});

	it("登録に失敗したら、入力を残して、失敗を表示する", async () => {
		const user = userEvent.setup();
		const onRegistered = vi.fn();

		render(
			<Harness
				registerInventoryItem={vi.fn().mockRejectedValue(new Error("network"))}
				onRegistered={onRegistered}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "塩");
		await user.click(screen.getByRole("button", { name: "追加" }));

		expect((await screen.findByRole("alert")).textContent).toContain(
			"在庫に追加できませんでした",
		);
		expect(screen.getByLabelText("食材名")).toHaveValue("塩");
		expect(onRegistered).not.toHaveBeenCalled();
	});

	it("数え方を「数えない」にして登録すると、数量を入れず、有無だけで登録する", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});
		const onRegistered = vi.fn();

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={onRegistered}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "薄力粉");
		await chooseTrackingMode(user, "数えない");
		await user.click(screen.getByRole("button", { name: "追加" }));

		await waitFor(() =>
			expect(registerInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({
					ingredientName: "薄力粉",
					stockUnitCode: "g",
					initialQuantity: 0,
					markAsAvailable: true,
				}),
			),
		);
		expect(onRegistered).toHaveBeenCalledTimes(1);
		expect(await findAddedList()).toHaveTextContent("薄力粉");
	});

	it("調味料は、最初から「有無だけ」になり、数量の欄がない。小麦粉は、量を追う", async () => {
		const user = userEvent.setup();

		render(<Harness registerInventoryItem={vi.fn()} onRegistered={() => {}} />);

		await user.type(screen.getByLabelText("食材名"), "塩");

		expectTrackingMode("数えない");
		expect(screen.queryByLabelText(/^数量/u)).toBeNull();

		await user.clear(screen.getByLabelText("食材名"));
		await user.type(screen.getByLabelText("食材名"), "薄力粉");

		expectTrackingMode("だいたい");
		expect(screen.getByLabelText(/^数量/u)).toBeInTheDocument();
	});

	it("「数えない」にすると、数量の欄を隠し、登録は「ある」になる", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={() => {}}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "薄力粉");
		await chooseTrackingMode(user, "数えない");

		expect(screen.queryByLabelText(/^数量/u)).toBeNull();

		await user.click(screen.getByRole("button", { name: "追加" }));

		await waitFor(() =>
			expect(registerInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({
					ingredientName: "薄力粉",
					trackingMode: "presence",
					initialQuantity: 0,
					markAsAvailable: true,
				}),
			),
		);
	});

	it("在庫の単位は、マスタにある単位だけが選べる（にんにくは g・kg と片・かけ。ml や個は出ない）", async () => {
		const user = userEvent.setup();

		render(<Harness registerInventoryItem={vi.fn()} onRegistered={() => {}} />);

		await user.type(screen.getByLabelText("食材名"), "にんにく");

		const unitSelect = screen.getByRole("combobox", { name: "在庫の単位" });

		expect(
			within(unitSelect)
				.getAllByRole("option")
				.map((option) => option.textContent),
		).toEqual(["g", "kg", "片", "かけ"]);
		expect(unitSelect).toHaveValue("g:g");
	});

	it("よく使う数量のある食材は、サーバーが受ける単位だけを選べ、kg のときは kg の数を入れる", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={() => {}}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "鶏もも肉");

		const unitSelect = screen.getByRole("combobox", { name: "在庫の単位" });

		expect(
			within(unitSelect)
				.getAllByRole("option")
				.map((option) => option.textContent),
		).toEqual(["g", "kg"]);

		await user.selectOptions(unitSelect, "kg");
		await user.click(screen.getByRole("button", { name: "300gパック" }));
		expect(screen.getByLabelText(/^数量/u)).toHaveValue("0.3");

		await user.click(screen.getByRole("button", { name: "追加" }));
		await waitFor(() =>
			expect(registerInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({ stockUnitCode: "g", initialQuantity: 300 }),
			),
		);
	});

	it("在庫の単位と違う「よく使う数量」は、出さない（在庫が枚のとき、300g を 300枚にしない）", async () => {
		const user = userEvent.setup();

		render(
			<Harness
				registerInventoryItem={vi.fn()}
				onRegistered={() => {}}
				findExistingItem={() => ({
					stockUnitCode: "count",
					stockUnitLabel: "枚",
					categoryId: null,
					purchaseUnits: [],
				})}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "鶏もも肉");

		expect(
			screen.queryByRole("button", { name: "300gパック" }),
		).not.toBeInTheDocument();
	});

	it("マスタにない食材は、よく使う数え方（袋など）を一覧から選んで登録できる", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={() => {}}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "謎の缶詰");

		const unit = screen.getByRole("combobox", { name: "在庫の単位" });

		expect(
			within(unit)
				.getAllByRole("option")
				.map((option) => option.textContent),
		).toEqual(
			expect.arrayContaining([
				"個",
				"本",
				"枚",
				"袋",
				"パック",
				"束",
				"玉",
				"缶",
				"瓶",
			]),
		);

		await user.selectOptions(unit, "count:袋");
		await user.type(screen.getByLabelText(/^数量/u), "2");
		await user.click(screen.getByRole("button", { name: "追加" }));

		await waitFor(() =>
			expect(registerInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({
					ingredientName: "謎の缶詰",
					stockUnitCode: "count",
					stockUnitLabel: "袋",
					initialQuantity: 2,
				}),
			),
		);
	});

	it("マスタにない食材は、一覧にない呼び名を、自分で入力して登録できる", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={() => {}}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "謎の缶詰");
		await user.selectOptions(
			screen.getByRole("combobox", { name: "在庫の単位" }),
			"custom",
		);
		await user.type(screen.getByLabelText("単位の呼び名"), "房");
		await user.type(screen.getByLabelText(/^数量/u), "2");
		await user.click(screen.getByRole("button", { name: "追加" }));

		await waitFor(() =>
			expect(registerInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({
					ingredientName: "謎の缶詰",
					stockUnitCode: "count",
					stockUnitLabel: "房",
					initialQuantity: 2,
				}),
			),
		);
	});

	it("kg を選ぶと、kg で打った量を g で登録し、次に同じ食材を登録するときは kg から始める", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={() => {}}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "鶏もも肉");
		await user.selectOptions(
			screen.getByRole("combobox", { name: "在庫の単位" }),
			"g:kg",
		);
		await user.type(screen.getByLabelText(/^数量/u), "1.5");
		await user.click(screen.getByRole("button", { name: "追加" }));

		await waitFor(() =>
			expect(registerInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({
					ingredientName: "鶏もも肉",
					stockUnitCode: "g",
					stockUnitLabel: "g",
					initialQuantity: 1500,
				}),
			),
		);

		await waitFor(() =>
			expect(screen.getByLabelText("食材名")).toHaveValue(""),
		);
		await user.type(screen.getByLabelText("食材名"), "鶏もも肉");

		expect(screen.getByRole("combobox", { name: "在庫の単位" })).toHaveValue(
			"g:kg",
		);
	});

	it("食材名の候補から選ぶと、単位が入る", async () => {
		const user = userEvent.setup();

		render(<Harness registerInventoryItem={vi.fn()} onRegistered={() => {}} />);

		await user.type(screen.getByLabelText("食材名"), "はくり");
		await user.click(await screen.findByRole("option", { name: "薄力粉" }));

		expect(screen.getByLabelText("食材名")).toHaveValue("薄力粉");
		expect(screen.getByRole("combobox", { name: "在庫の単位" })).toHaveValue(
			"g:g",
		);
	});

	describe("期限の目安", () => {
		const today = toDateString(new Date());

		it("目安を付けられる食材は、日付を自動で入れ、「約」の注意を出し、出所を目安として送る", async () => {
			const user = userEvent.setup();
			const registerInventoryItem = vi.fn().mockResolvedValue({});

			render(
				<Harness
					registerInventoryItem={registerInventoryItem}
					onRegistered={() => {}}
				/>,
			);

			await user.type(screen.getByLabelText("食材名"), "冷凍ブロッコリー");

			// 冷凍野菜：90日（短め）
			expect(screen.getByLabelText("期限")).toHaveValue(
				displayedDate(addDays(today, 90)),
			);
			expectExpiryKind("賞味期限");
			expect(screen.getByText(/目安（約）の日付です/u)).toBeInTheDocument();

			await user.click(screen.getByRole("button", { name: "追加" }));

			await waitFor(() =>
				expect(registerInventoryItem).toHaveBeenCalledWith(
					expect.objectContaining({
						lot: {
							expiresOn: addDays(today, 90),
							expirySource: "estimated",
							expiryKind: "best-before",
							// 名前から推定したカテゴリ（冷凍食品）で、冷凍として入れる。
							storage: "freezer",
						},
					}),
				),
			);
		});

		it("日付を直すと、目安ではなく、入力として送る", async () => {
			const user = userEvent.setup();
			const registerInventoryItem = vi.fn().mockResolvedValue({});

			render(
				<Harness
					registerInventoryItem={registerInventoryItem}
					onRegistered={() => {}}
				/>,
			);

			await user.type(screen.getByLabelText("食材名"), "冷凍ブロッコリー");
			await typeDate(user, "期限", addDays(today, 1));

			expect(screen.queryByText(/目安（約）の日付です/u)).toBeNull();

			await user.click(screen.getByRole("button", { name: "追加" }));

			await waitFor(() =>
				expect(registerInventoryItem).toHaveBeenCalledWith(
					expect.objectContaining({
						lot: expect.objectContaining({
							expiresOn: addDays(today, 1),
							expirySource: "entered",
						}),
					}),
				),
			);
		});

		it("「オフ」では、日付を自動で入れない（期限の種類の初期値は入れる）", async () => {
			const user = userEvent.setup();

			render(
				<Harness
					registerInventoryItem={vi.fn()}
					onRegistered={() => {}}
					expiryEstimateLevel="off"
				/>,
			);

			await user.type(screen.getByLabelText("食材名"), "冷凍ブロッコリー");

			expect(screen.getByLabelText("期限")).toHaveValue("");
			expectExpiryKind("賞味期限");
		});

		it("傷みやすい食材は、「確実なものだけ」では日付を入れない。入力した日数は、次回の目安に使う", async () => {
			const user = userEvent.setup();
			const registerInventoryItem = vi.fn().mockResolvedValue({});

			render(
				<Harness
					registerInventoryItem={registerInventoryItem}
					onRegistered={() => {}}
				/>,
			);

			await user.type(screen.getByLabelText("食材名"), "鶏もも肉");

			expect(screen.getByLabelText("期限")).toHaveValue("");
			expectExpiryKind("消費期限");

			// 買ってから3日後の期限を入力して、登録する
			await typeDate(user, "期限", addDays(today, 3));
			await user.click(screen.getByRole("button", { name: "追加" }));
			await waitFor(() => expect(registerInventoryItem).toHaveBeenCalled());

			// もう一度、同じ食材：覚えた3日で、目安が入る
			await user.type(screen.getByLabelText("食材名"), "鶏もも肉");

			await waitFor(() =>
				expect(screen.getByLabelText("期限")).toHaveValue(
					displayedDate(addDays(today, 3)),
				),
			);
			expect(screen.getByText(/目安（約）の日付です/u)).toBeInTheDocument();
		});

		it("ユーザーが期限の欄を触ったら、食材名を変えても、上書きしない", async () => {
			const user = userEvent.setup();

			render(
				<Harness registerInventoryItem={vi.fn()} onRegistered={() => {}} />,
			);

			await user.type(screen.getByLabelText("食材名"), "冷凍ブロッコリー");
			await typeDate(user, "期限", addDays(today, 1));
			await user.clear(screen.getByLabelText("食材名"));
			await user.type(screen.getByLabelText("食材名"), "冷凍コーン");

			expect(screen.getByLabelText("期限")).toHaveValue(
				displayedDate(addDays(today, 1)),
			);
		});

		it("ユーザーが決めた期限の種類を、初期値にする", async () => {
			const user = userEvent.setup();

			render(
				<Harness
					registerInventoryItem={vi.fn()}
					onRegistered={() => {}}
					lookupIngredientDefaults={() => ({
						expiryKind: "best-before",
						storage: null,
					})}
				/>,
			);

			await user.type(screen.getByLabelText("食材名"), "鶏もも肉");

			expectExpiryKind("賞味期限");
		});
	});

	it("1つ入れたら、カードの「閉じる」が「完了」になる", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi.fn().mockResolvedValue({});

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={() => {}}
			/>,
		);

		const dialog = screen.getByRole("dialog", { name: "在庫に追加" });

		expect(
			within(dialog).getByRole("button", { name: "閉じる" }),
		).toBeVisible();

		await user.type(screen.getByLabelText("食材名"), "卵");
		await user.click(within(dialog).getByRole("button", { name: "追加" }));

		expect(
			await within(dialog).findByRole("button", { name: "完了" }),
		).toBeVisible();
		expect(await findAddedList()).toHaveTextContent("卵");
	});

	it("追加できたら「追加しました」、できなければ失敗を、ボタンで伝える", async () => {
		const user = userEvent.setup();
		const registerInventoryItem = vi
			.fn()
			.mockResolvedValueOnce({})
			.mockRejectedValueOnce(new Error("network"));

		render(
			<Harness
				registerInventoryItem={registerInventoryItem}
				onRegistered={vi.fn()}
			/>,
		);

		await user.type(screen.getByLabelText("食材名"), "塩");
		await user.click(screen.getByRole("button", { name: /^追加/u }));
		expect(
			await screen.findByText("追加しました", { selector: "output" }),
		).toBeInTheDocument();

		await user.type(screen.getByLabelText("食材名"), "砂糖");
		await user.click(screen.getByRole("button", { name: /^追加/u }));
		expect(
			await screen.findByText("失敗しました", { selector: "output" }),
		).toBeInTheDocument();
	});

	it("知らない名前には「もしかして」を出し、［〇〇にする］で名前を置き換える", async () => {
		const user = userEvent.setup();

		render(<Harness registerInventoryItem={vi.fn()} onRegistered={vi.fn()} />);

		await user.type(screen.getByLabelText("食材名"), "鶏むね");
		await user.click(screen.getByRole("button", { name: "鶏むね肉にする" }));

		expect(screen.getByLabelText("食材名")).toHaveValue("鶏むね肉");
	});
});
