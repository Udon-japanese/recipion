import {
	fireEvent,
	render,
	screen,
	waitFor,
	within,
} from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import type { ComponentProps } from "react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { ToastViewport } from "#/components/toast/toast-viewport";
import { findDishPart } from "#/features/dish-art/domain/dish-part";
import { dishPartCategories } from "#/features/dish-art/domain/dish-part-category";
import { resetStorageItemsForTest } from "#/local-storage/storage-item";
import { buildInventoryListItem } from "#/test/builders/build-inventory-list-item";
import { typeDate } from "#/test/date-field-helpers";
import {
	chooseExpiryKind,
	chooseExpiryStorage,
} from "#/test/expiry-fields-helpers";
import type { InventoryAdjustmentRepositoryResult } from "../application/inventory-adjustment-repository";
import type { InventoryListItem } from "../application/inventory-query-repository";
import {
	addDays,
	type InventoryLot,
	toDateString,
} from "../domain/inventory-lot";
import { rememberAmount } from "../infrastructure/amount-memory-storage";
import {
	inventoryGroupByStorage,
	inventoryHideEmptyStorage,
	inventoryPetStorage,
	inventoryViewStorage,
} from "../infrastructure/inventory-view-storage";
import { InventoryList } from "./inventory-list";

beforeEach(() => {
	localStorage.clear();
	resetStorageItemsForTest();
});

function createLot(
	overrides: Partial<InventoryLot> & { id: string; quantity: number },
): InventoryLot {
	return {
		acquiredOn: "2026-10-01",
		storage: null,
		expiresOn: null,
		expiryKind: null,
		expirySource: null,
		purchaseUnit: null,
		createdAt: "2026-10-01T00:00:00.000Z",
		...overrides,
	};
}

function createNetworkResult(items: InventoryListItem[]) {
	return {
		items,
		source: "network" as const,
		cacheReason: null,
		cachedAt: "2026-09-23T00:00:00.000Z",
	};
}

type ListProps = Partial<ComponentProps<typeof InventoryList>>;

function renderList(items: InventoryListItem[], props: ListProps = {}) {
	return render(
		<InventoryList
			ownerScope="user:user-id"
			loadInventoryItems={async () => createNetworkResult(items)}
			{...props}
		/>,
	);
}

// 冷蔵庫のタイルを押して、食材のパネルを開く。
async function openPanel(
	user: ReturnType<typeof userEvent.setup>,
	name: string,
) {
	await user.click(
		await screen.findByRole("button", { name: new RegExp(`^${name}、`, "u") }),
	);

	return screen.findByRole("dialog");
}

// パネルの見出しの「…」から、めったに使わない操作を選ぶ。
async function chooseFromMenu(
	user: ReturnType<typeof userEvent.setup>,
	dialog: HTMLElement,
	itemName: string,
	label: string,
) {
	await user.click(
		within(dialog).getByRole("button", { name: `${itemName}のその他` }),
	);
	await user.click(await screen.findByRole("menuitem", { name: label }));
}

// 数量に合う1つのロットを持つ食材（在庫の数量は、ロットの合計で決まる）。
function stocked(overrides: Partial<InventoryListItem> = {}) {
	const quantity = overrides.quantity ?? 6;

	return buildInventoryListItem({
		quantity,
		lots: [
			createLot({ id: `lot-${overrides.inventoryItemId ?? "x"}`, quantity }),
		],
		...overrides,
	});
}

const lotA = "6b1d4f0e-0a0e-4c85-9a3f-111111111111";
const lotB = "6b1d4f0e-0a0e-4c85-9a3f-222222222222";

const eggItem = buildInventoryListItem({
	inventoryItemId: "1fc94e80-a9cf-4458-b0e6-3d72550cce06",
	name: "卵",
	quantity: 5,
	lots: [
		createLot({ id: lotA, quantity: 2, acquiredOn: "2026-10-01" }),
		createLot({ id: lotB, quantity: 3, acquiredOn: "2026-10-03" }),
	],
});

describe("InventoryList", () => {
	it("ログインユーザーの在庫を、行にして表示し、場所の見出しに件数を出す", async () => {
		renderList([
			stocked({ name: "卵", quantity: 6 }),
			stocked({
				inventoryItemId: "milk",
				name: "牛乳",
				quantity: 800,
				stockUnitCode: "ml",
				stockUnitLabel: "ml",
				trackingMode: "estimated",
			}),
			buildInventoryListItem({
				inventoryItemId: "shoyu",
				name: "醤油",
				defaultStorage: "fridge",
				quantity: 1,
				trackingMode: "presence",
				lots: [createLot({ id: "s1", quantity: 1 })],
			}),
		]);

		expect(
			await screen.findByRole("button", { name: "卵、6個、冷蔵室" }),
		).toBeInTheDocument();
		expect(
			screen.getByRole("button", { name: "牛乳、約 800ミリリットル、冷蔵室" }),
		).toBeInTheDocument();
		expect(
			screen.getByRole("button", { name: "醤油、あり、ドア" }),
		).toBeInTheDocument();
		expect(screen.getByRole("heading", { name: "在庫" })).toBeInTheDocument();
		expect(
			screen.getByRole("heading", { name: /^冷蔵室\s*2$/u }),
		).toBeInTheDocument();
	});

	it("表示を「おうち」に切り替えられ、選んだ表示を覚える", async () => {
		const user = userEvent.setup();

		renderList([stocked({ name: "卵", quantity: 6 })]);

		await screen.findByRole("button", { name: /^卵、/u });
		await user.click(screen.getByRole("button", { name: "おうちで見る" }));

		expect(
			screen.getByRole("region", { name: "れしぽよのおうち" }),
		).toBeInTheDocument();
		expect(inventoryViewStorage.read()).toBe("scene");

		await user.click(screen.getByRole("button", { name: "リストで見る" }));

		expect(
			await screen.findByRole("button", { name: /^卵、/u }),
		).toBeInTheDocument();
	});

	it("表示を切り替えると、開いている食材のパネルを閉じる", async () => {
		const user = userEvent.setup();

		renderList([stocked({ name: "卵", quantity: 6 })]);

		await openPanel(user, "卵");
		await user.click(screen.getByRole("button", { name: "おうちで見る" }));

		// シートは、閉じる動きを見せてから消える。
		await waitFor(() =>
			expect(screen.queryByRole("dialog")).not.toBeInTheDocument(),
		);
	});

	describe("ログインしている人が変わったとき", () => {
		it("前の人の読み込みが、あとから届いても、表示しない", async () => {
			let resolveFirst: (
				result: ReturnType<typeof createNetworkResult>,
			) => void = () => {};
			const firstLoad = () =>
				new Promise<ReturnType<typeof createNetworkResult>>((resolve) => {
					resolveFirst = resolve;
				});
			const secondLoad = async () =>
				createNetworkResult([stocked({ inventoryItemId: "b", name: "牛乳" })]);

			const { rerender } = render(
				<InventoryList
					ownerScope="user:first"
					loadInventoryItems={firstLoad}
				/>,
			);

			rerender(
				<InventoryList
					ownerScope="user:second"
					loadInventoryItems={secondLoad}
				/>,
			);

			expect(
				await screen.findByRole("button", { name: /^牛乳、/u }),
			).toBeInTheDocument();

			resolveFirst(createNetworkResult([stocked({ name: "卵" })]));
			await new Promise((resolve) => setTimeout(resolve, 0));

			expect(
				screen.queryByRole("button", { name: /^卵、/u }),
			).not.toBeInTheDocument();
			expect(
				screen.getByRole("button", { name: /^牛乳、/u }),
			).toBeInTheDocument();
		});

		it("開いている食材のパネルを閉じ、前の人の在庫を消す", async () => {
			const user = userEvent.setup();
			const { rerender } = render(
				<InventoryList
					ownerScope="user:first"
					loadInventoryItems={async () =>
						createNetworkResult([stocked({ name: "卵" })])
					}
				/>,
			);

			await openPanel(user, "卵");

			rerender(
				<InventoryList
					ownerScope="user:second"
					loadInventoryItems={() => new Promise<never>(() => {})}
				/>,
			);

			expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
			expect(
				screen.queryByRole("button", { name: /^卵、/u }),
			).not.toBeInTheDocument();
		});
	});

	describe("読み込み中は、保存した表示に合わせる", () => {
		const pending = () => new Promise<never>(() => {});

		it.each([
			{ saved: "list", scene: false },
			{ saved: "scene", scene: true },
		] as const)(
			"表示が $saved のとき、おうちの絵: $scene",
			async ({ saved, scene }) => {
				inventoryViewStorage.write(saved);
				renderList([], { loadInventoryItems: pending });

				// 最初の描画から、保存した表示で出す（リストの骨組みを挟まない）。
				expect(
					screen.queryByRole("region", { name: "れしぽよのおうち" }) !== null,
				).toBe(scene);
				// すぐ読めるときにちらつかないよう、読み込み中の知らせは、時間がかかるときだけ。
				expect(screen.queryByRole("status")).not.toBeInTheDocument();
				expect(await screen.findByRole("status")).toHaveTextContent(
					"在庫を読み込んでいます",
				);
				expect(
					screen.getByRole("button", { name: "リストで見る" }),
				).toBeInTheDocument();
				expect(
					screen.getByRole("heading", { name: "在庫" }),
				).toBeInTheDocument();
			},
		);

		it("おうちでは、れしぽよが知らせ、隠していれば、お知らせを出す", async () => {
			inventoryViewStorage.write("scene");
			const { unmount } = renderList([], { loadInventoryItems: pending });

			await screen.findByRole("status");
			expect(
				screen.getByRole("button", { name: "れしぽよをつつく" }),
			).toHaveAccessibleDescription("よみこみ中…");
			expect(screen.getAllByRole("status")).toHaveLength(1);
			unmount();

			inventoryPetStorage.write(false);
			renderList([], { loadInventoryItems: pending });

			await screen.findAllByRole("status");
			expect(
				screen.queryByRole("button", { name: "れしぽよをつつく" }),
			).not.toBeInTheDocument();
			expect(screen.getAllByRole("status")).toHaveLength(2);
		});
	});

	it("まとめ方の見出しで区切る。まとめ方を選び直すと、見出しが変わり、選んだものを覚える", async () => {
		const user = userEvent.setup();

		renderList([
			stocked({ name: "卵", quantity: 6 }),
			buildInventoryListItem({
				inventoryItemId: "shoyu",
				name: "醤油",
				defaultStorage: "fridge",
				quantity: 1,
				trackingMode: "presence",
				lots: [createLot({ id: "s1", quantity: 1 })],
			}),
		]);

		await screen.findByRole("button", { name: /^卵、/u });

		expect(
			screen.getAllByRole("heading", { level: 2 }).map((h) => h.textContent),
		).toEqual(["冷蔵室1", "ドア1"]);

		await user.selectOptions(screen.getByLabelText("まとめ方"), "kana");

		expect(
			screen.getAllByRole("heading", { level: 2 }).map((h) => h.textContent),
		).toEqual(["さ1", "た1"]);
		expect(inventoryGroupByStorage.read()).toBe("kana");
	});

	it("期限が近いものを「早めに使う」に出し、押すとパネルが開く。期限でまとめているときは出さない", async () => {
		const user = userEvent.setup();
		const today = toDateString(new Date());
		const soon = (id: string, name: string, days: number) =>
			buildInventoryListItem({
				inventoryItemId: id,
				name,
				lots: [
					createLot({
						id: `lot-${id}`,
						quantity: 1,
						storage: "fridge",
						expiresOn: addDays(today, days),
						expiryKind: "use-by",
					}),
				],
			});

		renderList([
			soon("a", "牛乳", 2),
			soon("b", "卵", 0),
			soon("c", "豆腐", -1),
			soon("d", "納豆", 1),
		]);

		const section = await screen.findByRole("region", { name: "早めに使う" });

		// 近い順に3件だけ。
		expect(
			within(section)
				.getAllByRole("button")
				.map((button) => button.getAttribute("aria-label")),
		).toEqual(["豆腐（期限切れ）", "卵（今日まで）", "納豆（明日まで）"]);

		await user.click(
			within(section).getByRole("button", { name: "卵（今日まで）" }),
		);

		expect(await screen.findByRole("dialog")).toBeInTheDocument();

		await user.selectOptions(screen.getByLabelText("まとめ方"), "expiry");

		expect(
			screen.queryByRole("region", { name: "早めに使う" }),
		).not.toBeInTheDocument();
	});

	it("検索で、名前に合う食材だけにする", async () => {
		const user = userEvent.setup();

		renderList([
			stocked({ name: "卵", quantity: 6 }),
			stocked({ inventoryItemId: "milk", name: "牛乳", quantity: 2 }),
		]);

		await screen.findByRole("button", { name: /^卵、/u });
		await user.type(
			screen.getByRole("searchbox", { name: "在庫を探す" }),
			"牛",
		);

		expect(screen.queryByRole("button", { name: /^卵、/u })).toBeNull();
		expect(
			screen.getByRole("button", { name: /^牛乳、/u }),
		).toBeInTheDocument();
	});

	it("保存方法で、ゾーンが分かれる（冷凍→冷凍室、常温→机の上、野菜→野菜室）", async () => {
		renderList([
			buildInventoryListItem({
				inventoryItemId: "ice",
				name: "冷凍ご飯",
				lots: [createLot({ id: "i", quantity: 6, storage: "freezer" })],
			}),
			buildInventoryListItem({
				inventoryItemId: "salt",
				name: "薄力粉",
				lots: [createLot({ id: "p", quantity: 6, storage: "room" })],
			}),
			buildInventoryListItem({
				inventoryItemId: "carrot",
				name: "にんじん",
				lots: [createLot({ id: "c", quantity: 6, storage: "fridge" })],
			}),
		]);

		expect(
			await screen.findByRole("button", { name: /^冷凍ご飯、.*冷凍室/u }),
		).toBeInTheDocument();
		expect(
			screen.getByRole("button", { name: /^薄力粉、.*机の上/u }),
		).toBeInTheDocument();
		expect(
			screen.getByRole("button", { name: /^にんじん、.*野菜室/u }),
		).toBeInTheDocument();
	});

	it("期限が近いタイルには、札と読み上げの期限が付く", async () => {
		const tomorrow = addDays(toDateString(new Date()), 1);

		renderList([
			buildInventoryListItem({
				lots: [
					createLot({
						id: "e",
						quantity: 6,
						storage: "fridge",
						expiresOn: tomorrow,
						expiryKind: "use-by",
					}),
				],
			}),
		]);

		const tile = await screen.findByRole("button", { name: /^卵、/u });

		expect(tile).toHaveAccessibleName(/消費期限 \d+月\d+日、あと1日/u);
		expect(within(tile).getByText("明日")).toBeInTheDocument();
	});

	it("ゲストでは在庫を取得しない", () => {
		const loadInventoryItems = vi.fn();

		render(
			<InventoryList
				ownerScope="guest"
				loadInventoryItems={loadInventoryItems}
			/>,
		);

		expect(loadInventoryItems).not.toHaveBeenCalled();
	});

	it("在庫がなければ空表示する", async () => {
		renderList([]);

		expect(
			await screen.findByText("在庫はまだありません。"),
		).toBeInTheDocument();
	});

	it("読み込みに失敗したら再試行できる", async () => {
		const user = userEvent.setup();
		const loadInventoryItems = vi
			.fn()
			.mockRejectedValueOnce(new Error("failed"))
			.mockResolvedValueOnce(createNetworkResult([]));

		render(
			<InventoryList
				ownerScope="user:user-id"
				loadInventoryItems={loadInventoryItems}
			/>,
		);

		expect(await screen.findByRole("alert")).toHaveTextContent(
			"在庫を読み込めませんでした",
		);

		await user.click(screen.getByRole("button", { name: "もう一度読み込む" }));

		await waitFor(() => expect(loadInventoryItems).toHaveBeenCalledTimes(2));
		expect(
			await screen.findByText("在庫はまだありません。"),
		).toBeInTheDocument();
	});

	it("「更新」を押したときだけ、更新したことを、お知らせで伝える", async () => {
		const user = userEvent.setup();

		render(<ToastViewport />);
		renderList([]);

		expect(await screen.findByText("在庫はまだありません。")).toBeVisible();
		expect(screen.queryByText("在庫を更新しました")).not.toBeInTheDocument();

		await user.click(screen.getByRole("button", { name: "更新" }));

		expect(await screen.findByText("在庫を更新しました")).toBeVisible();
	});

	it("更新番号が変わると在庫を再取得する", async () => {
		const loadInventoryItems = vi
			.fn()
			.mockResolvedValue(createNetworkResult([]));
		const { rerender } = render(
			<InventoryList
				ownerScope="user:user-id"
				loadInventoryItems={loadInventoryItems}
				refreshKey={0}
			/>,
		);

		await waitFor(() => expect(loadInventoryItems).toHaveBeenCalledTimes(1));

		rerender(
			<InventoryList
				ownerScope="user:user-id"
				loadInventoryItems={loadInventoryItems}
				refreshKey={1}
			/>,
		);

		await waitFor(() => expect(loadInventoryItems).toHaveBeenCalledTimes(2));
	});

	it("タイルを押すとパネルが開き、閉じるとタイルにフォーカスが戻る", async () => {
		const user = userEvent.setup();

		renderList([stocked()], { adjustInventoryItem: vi.fn() });

		const dialog = await openPanel(user, "卵");

		expect(within(dialog).getAllByText("6個")).not.toHaveLength(0);

		await user.click(within(dialog).getByRole("button", { name: "閉じる" }));

		await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
		await waitFor(() =>
			expect(screen.getByRole("button", { name: /^卵、/u })).toHaveFocus(),
		);
	});

	it("ない在庫をかくす・出すを、ボタン1つで切り替え、選んだものを覚える", async () => {
		const user = userEvent.setup();

		renderList([
			stocked({ inventoryItemId: "egg", name: "卵", quantity: 6 }),
			buildInventoryListItem({
				inventoryItemId: "milk",
				name: "牛乳",
				quantity: 0,
				lots: [],
			}),
		]);

		await screen.findByRole("button", { name: /^牛乳、/u });
		await user.click(screen.getByRole("button", { name: "ない在庫をかくす" }));

		expect(screen.queryByRole("button", { name: /^牛乳、/u })).toBeNull();
		expect(screen.getByRole("button", { name: /^卵、/u })).toBeInTheDocument();
		expect(inventoryHideEmptyStorage.read()).toBe(true);

		await user.click(screen.getByRole("button", { name: "ない在庫を出す" }));

		expect(
			screen.getByRole("button", { name: /^牛乳、/u }),
		).toBeInTheDocument();
	});

	it("ない在庫をかくしていても、パネルで使い切った食材は、パネルを閉じるまで残る", async () => {
		const user = userEvent.setup();
		const adjustInventoryItem = vi.fn().mockResolvedValue({
			status: "applied",
			transactionId: "71af9bc7-03ed-4df4-a783-a45e743a81f7",
			quantity: 0,
			lots: [],
		});

		inventoryHideEmptyStorage.write(true);
		renderList(
			[
				stocked({
					inventoryItemId: "1fc94e80-a9cf-4458-b0e6-3d72550cce06",
					quantity: 1,
				}),
			],
			{ adjustInventoryItem },
		);

		const dialog = await openPanel(user, "卵");

		await user.click(within(dialog).getByRole("button", { name: "使った" }));
		await within(dialog).findByText("0個");

		expect(screen.getByRole("button", { name: /^卵、/u })).toBeInTheDocument();

		await user.click(within(dialog).getByRole("button", { name: "閉じる" }));

		await waitFor(() =>
			expect(screen.queryByRole("button", { name: /^卵、/u })).toBeNull(),
		);
	});

	it("在庫数量を手動で増やせる（量を打って「買い足した」を押す。欄は、はじめの値に戻る）", async () => {
		const user = userEvent.setup();
		const adjustInventoryItem = vi.fn().mockResolvedValue({
			status: "applied",
			transactionId: "71af9bc7-03ed-4df4-a783-a45e743a81f7",
			quantity: 8,
			lots: [],
		});

		renderList(
			[stocked({ inventoryItemId: "1fc94e80-a9cf-4458-b0e6-3d72550cce06" })],
			{
				adjustInventoryItem,
			},
		);

		const dialog = await openPanel(user, "卵");
		const amount = within(dialog).getByRole("textbox", {
			name: "卵の使った量・買い足した量",
		});

		await user.clear(amount);
		await user.type(amount, "2");
		await user.click(
			within(dialog).getByRole("button", { name: "買い足した" }),
		);

		await waitFor(() =>
			expect(adjustInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({
					inventoryItemId: "1fc94e80-a9cf-4458-b0e6-3d72550cce06",
					inputQuantity: 2,
					inputUnitCode: "count",
					stockQuantityPerInputUnit: 1,
					operation: "increase",
					reason: "manual-adjustment",
				}),
			),
		);

		expect(await within(dialog).findByText("8個")).toBeInTheDocument();
		expect(amount).toHaveValue("1");
	});

	it("「買い足した」の処理中は、「使った」を押せず、押しても送らない（逆も同じ）", async () => {
		const user = userEvent.setup();
		let finish: (value: InventoryAdjustmentRepositoryResult) => void = () => {};
		const adjustInventoryItem = vi.fn(
			() =>
				new Promise<InventoryAdjustmentRepositoryResult>((resolve) => {
					finish = resolve;
				}),
		);

		renderList(
			[stocked({ inventoryItemId: "1fc94e80-a9cf-4458-b0e6-3d72550cce06" })],
			{ adjustInventoryItem },
		);

		const dialog = await openPanel(user, "卵");

		await user.click(
			within(dialog).getByRole("button", { name: "買い足した" }),
		);

		const used = within(dialog).getByRole("button", { name: "使った" });

		expect(used).toBeDisabled();
		// 押せない状態を、イベントで直接押しても、送らない。
		used.click();
		expect(adjustInventoryItem).toHaveBeenCalledTimes(1);

		finish({
			status: "applied",
			transactionId: "71af9bc7-03ed-4df4-a783-a45e743a81f7",
			quantity: 7,
			lots: [],
		});
		await waitFor(() => expect(used).toBeEnabled());
	});

	it("「今ある分」で、いまの量を欄に入れ、「使った」で全部減らす。g の食材の欄は、はじめは空", async () => {
		const user = userEvent.setup();
		const adjustInventoryItem = vi.fn().mockResolvedValue({
			status: "applied",
			transactionId: "71af9bc7-03ed-4df4-a783-a45e743a81f7",
			quantity: 0,
			lots: [],
		});

		renderList(
			[
				stocked({
					inventoryItemId: "1fc94e80-a9cf-4458-b0e6-3d72550cce06",
					name: "鶏もも肉",
					quantity: 300,
					stockUnitCode: "g",
					stockUnitLabel: "g",
				}),
			],
			{ adjustInventoryItem },
		);

		const dialog = await openPanel(user, "鶏もも肉");
		const amount = within(dialog).getByRole("textbox", {
			name: "鶏もも肉の使った量・買い足した量",
		});

		expect(amount).toHaveValue("");

		await user.click(within(dialog).getByRole("button", { name: "今ある分" }));

		expect(amount).toHaveValue("300");

		await user.click(within(dialog).getByRole("button", { name: "使った" }));

		await waitFor(() =>
			expect(adjustInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({ inputQuantity: 300, operation: "decrease" }),
			),
		);
	});

	it("g の欄の単位を押すと kg になり、打った数はそのまま、kg で打った量を g で引く。次に開くと kg から始める", async () => {
		const user = userEvent.setup();
		const adjustInventoryItem = vi.fn().mockResolvedValue({
			status: "applied",
			transactionId: "5d2c8b1e-7f3a-4c6d-9e0b-1a2f3c4d5e6f",
			quantity: 500,
			lots: [],
		});
		const item = stocked({
			inventoryItemId: "1fc94e80-a9cf-4458-b0e6-3d72550cce06",
			name: "鶏もも肉",
			quantity: 2000,
			stockUnitCode: "g",
			stockUnitLabel: "g",
		});

		renderList([item], { adjustInventoryItem });

		const dialog = await openPanel(user, "鶏もも肉");
		const amount = within(dialog).getByRole("textbox", {
			name: "鶏もも肉の使った量・買い足した量",
		});

		await user.type(amount, "1.5");
		await user.click(
			within(dialog).getByRole("button", {
				name: "量の単位をkgにする（いまはg）",
			}),
		);

		expect(amount).toHaveValue("1.5");
		// kg の「今ある分」は、kg で入る（2000g → 2）。
		await user.click(within(dialog).getByRole("button", { name: "今ある分" }));
		expect(amount).toHaveValue("2");

		await user.clear(amount);
		await user.type(amount, "1.5");
		await user.click(within(dialog).getByRole("button", { name: "使った" }));

		await waitFor(() =>
			expect(adjustInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({ inputQuantity: 1500, operation: "decrease" }),
			),
		);

		await user.click(within(dialog).getByRole("button", { name: "閉じる" }));
		await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());

		const reopened = await openPanel(user, "鶏もも肉");

		expect(
			within(reopened).getByRole("button", {
				name: "量の単位をgにする（いまはkg）",
			}),
		).toBeInTheDocument();
	});

	it("ロットに 1個＝110g の換算があれば、g でも「使った」を打て、換算で個に直して引く。買い足すのは個だけ", async () => {
		const user = userEvent.setup();
		const adjustInventoryItem = vi.fn().mockResolvedValue({
			status: "applied",
			transactionId: "0c6f5b0e-0a51-4d2e-9b55-2f7d8c1e4a10",
			quantity: 3,
			lots: [],
		});

		renderList(
			[
				stocked({
					inventoryItemId: "7a0d2c55-5d8b-4c5e-9f1e-0b7a4f3c2d11",
					name: "冷凍うどん",
					quantity: 5,
					stockUnitCode: "count",
					stockUnitLabel: "個",
					lots: [
						createLot({
							id: "lot-udon",
							quantity: 5,
							purchaseUnit: {
								label: "個",
								quantity: 110,
								quantityUnitLabel: "g",
							},
						}),
					],
				}),
			],
			{ adjustInventoryItem },
		);

		const dialog = await openPanel(user, "冷凍うどん");
		const units = within(dialog).getByRole("group", { name: "量の単位" });

		await user.click(within(units).getByRole("button", { name: "g" }));

		// g のあいだは、全体と入れた分の量に、g の目安を添える。
		expect(within(dialog).getAllByText("5個（550g）")).toHaveLength(2);

		const amount = within(dialog).getByRole("textbox", {
			name: "冷凍うどんの使った量・買い足した量",
		});

		expect(amount).toHaveValue("");
		expect(
			within(dialog).getByRole("button", { name: "買い足した" }),
		).toHaveAttribute("aria-disabled", "true");

		await user.type(amount, "220");
		await user.click(within(dialog).getByRole("button", { name: "使った" }));

		await waitFor(() =>
			expect(adjustInventoryItem).toHaveBeenCalledWith(
				expect.objectContaining({ inputQuantity: 2, operation: "decrease" }),
			),
		);
	});

	it("チップは、今ある分 → 半分 → 1/3 → 1/4 → 前に打った量の順。同じ量の「前に打った量」は出さない", async () => {
		const user = userEvent.setup();

		rememberAmount({ ingredientName: "卵", stockUnitLabel: "個", amount: 6 });
		rememberAmount({ ingredientName: "卵", stockUnitLabel: "個", amount: 10 });

		renderList(
			[
				stocked({
					inventoryItemId: "3b9e1c2a-7d4f-4e8a-9c1b-5f6a7e8d9c20",
					name: "卵",
					quantity: 20,
					stockUnitCode: "count",
					stockUnitLabel: "個",
				}),
			],
			{ adjustInventoryItem: vi.fn() },
		);

		const dialog = await openPanel(user, "卵");
		const chips = within(dialog)
			.getAllByRole("button", { name: /^(今ある分|前に打った量)/u })
			.map((button) => button.getAttribute("aria-label") ?? button.textContent);

		expect(chips).toEqual([
			"今ある分",
			"今ある分の半分（10）にする",
			"今ある分の1/3（6 2/3）にする",
			"今ある分の1/4（5）にする",
			"前に打った量：6個にする",
		]);
	});

	it("今ある分・半分などのチップで入れた量は、覚えない（打った量は覚える）", async () => {
		const user = userEvent.setup();
		const adjustInventoryItem = vi.fn().mockResolvedValue({
			status: "applied",
			transactionId: "8d2f4a61-1b3c-4e5d-9f60-7a8b9c0d1e22",
			quantity: 10,
			lots: [],
		});

		renderList(
			[
				stocked({
					inventoryItemId: "4c8e2b1a-6d3f-4a7b-8c9d-0e1f2a3b4c55",
					name: "卵",
					quantity: 20,
					stockUnitCode: "count",
					stockUnitLabel: "個",
				}),
			],
			{ adjustInventoryItem },
		);

		const dialog = await openPanel(user, "卵");
		const amount = within(dialog).getByRole("textbox", {
			name: "卵の使った量・買い足した量",
		});

		await user.click(
			within(dialog).getByRole("button", { name: "今ある分の1/4（5）にする" }),
		);
		await user.click(within(dialog).getByRole("button", { name: "使った" }));
		await waitFor(() => expect(adjustInventoryItem).toHaveBeenCalledTimes(1));

		expect(
			within(dialog).queryByRole("button", { name: /^前に打った量/u }),
		).toBeNull();

		await user.clear(amount);
		await user.type(amount, "2");
		await user.click(within(dialog).getByRole("button", { name: "使った" }));

		expect(
			await within(dialog).findByRole("button", {
				name: "前に打った量：2個にする",
			}),
		).toBeInTheDocument();
	});

	it("個数の食材は、固定の端数ではなく、今ある量の半分・1/3・1/4 のボタンを出し、押すとその量が入る", async () => {
		const user = userEvent.setup();

		renderList(
			[
				stocked({
					inventoryItemId: "5d1f0f0e-6e51-4d6e-8d5e-3d0f6d7f1a11",
					name: "玉ねぎ",
					quantity: 3,
					stockUnitCode: "count",
					stockUnitLabel: "玉",
				}),
			],
			{ adjustInventoryItem: vi.fn() },
		);

		const dialog = await openPanel(user, "玉ねぎ");
		const amount = within(dialog).getByRole("textbox", {
			name: "玉ねぎの使った量・買い足した量",
		});

		expect(
			within(dialog).queryByRole("button", { name: "3/4にする" }),
		).toBeNull();

		await user.click(
			within(dialog).getByRole("button", { name: /^今ある分の半分/u }),
		);

		expect(amount).toHaveValue("1 1/2");

		await user.click(
			within(dialog).getByRole("button", { name: /^今ある分の1\/3/u }),
		);

		expect(amount).toHaveValue("1");
	});

	it("内訳の行に、そのロットの換算（1玉＝40g）を出す。換算が違うロットは、それぞれの値を出す", async () => {
		const user = userEvent.setup();

		renderList([
			stocked({
				inventoryItemId: "9a3e5b64-1c2f-4d0e-8f43-0a6b7c8d9e10",
				name: "うどん",
				quantity: 310,
				stockUnitCode: "g",
				stockUnitLabel: "g",
				lots: [
					createLot({
						id: "udon-a",
						quantity: 200,
						purchaseUnit: { label: "玉", quantity: 40, quantityUnitLabel: "g" },
					}),
					createLot({
						id: "udon-b",
						quantity: 110,
						acquiredOn: "2026-10-02",
						purchaseUnit: {
							label: "玉",
							quantity: 110 / 6,
							quantityUnitLabel: "g",
						},
					}),
				],
			}),
		]);

		const dialog = await openPanel(user, "うどん");

		expect(within(dialog).getByText("1玉＝40g")).toBeInTheDocument();
		expect(within(dialog).getByText("1玉＝18g")).toBeInTheDocument();
	});

	it("通信できず保存済みの在庫を見ているときは、案内を出し、書き換える操作は理由を出して実行しない", async () => {
		const user = userEvent.setup();
		const adjustInventoryItem = vi.fn();

		renderList([stocked()], {
			loadInventoryItems: async () => ({
				items: [stocked()],
				source: "cache" as const,
				cacheReason: "offline" as const,
				cachedAt: "2026-09-23T10:00:00.000Z",
			}),
			adjustInventoryItem,
		});

		expect(
			await screen.findByText(
				/通信できないため、保存済みの在庫を表示しています/,
			),
		).toBeInTheDocument();

		const dialog = await openPanel(user, "卵");

		await user.click(
			within(dialog).getByRole("button", { name: "買い足した" }),
		);

		expect(
			(
				await within(dialog).findAllByText(
					/通信できないため、いまは変更できません/u,
				)
			).length,
		).toBeGreaterThan(0);
		expect(adjustInventoryItem).not.toHaveBeenCalled();
	});

	describe("ロット", () => {
		it("ロットごとの追加日と数量を、パネルに表示する。行には回数を出さない", async () => {
			const user = userEvent.setup();

			renderList([eggItem]);

			const dialog = await openPanel(user, "卵");
			const lots = within(
				within(dialog).getByRole("list", { name: "卵の内訳" }),
			);

			expect(lots.getByText("10/1に入れた分")).toBeInTheDocument();
			expect(lots.getByText("2個")).toBeInTheDocument();
			expect(lots.getByText("10/3に入れた分")).toBeInTheDocument();
			expect(lots.getByText("3個")).toBeInTheDocument();
		});

		it("期限と保存方法を表示する（目安は「約」付き）。期限の近いロットを先に並べる", async () => {
			const user = userEvent.setup();

			renderList([
				{
					...eggItem,
					lots: [
						createLot({
							id: "late",
							quantity: 3,
							expiresOn: "2026-10-20",
							expiryKind: "best-before",
							expirySource: "entered",
							purchaseUnit: null,
						}),
						createLot({
							id: "early",
							quantity: 2,
							storage: "fridge",
							expiresOn: "2026-10-10",
							expiryKind: "use-by",
							expirySource: "estimated",
							purchaseUnit: null,
						}),
					],
				},
			]);

			const dialog = await openPanel(user, "卵");
			const lots = within(
				within(dialog).getByRole("list", { name: "卵の内訳" }),
			);

			expect(lots.getByText("消費期限 約 10/10")).toBeInTheDocument();
			expect(lots.getByText("冷蔵")).toBeInTheDocument();
			expect(lots.getByText("賞味期限 10/20")).toBeInTheDocument();

			const [first] = lots.getAllByRole("listitem");

			expect(first).toHaveTextContent("消費期限 約 10/10");
		});

		it("内訳の期限を、その場で直すと、入力として保存する。直していない項目は、そのまま", async () => {
			const user = userEvent.setup();
			const updateInventoryLot = vi.fn().mockResolvedValue({
				inventoryItemId: eggItem.inventoryItemId,
				quantity: 5,
				lots: eggItem.lots,
				defaultExpiryKind: null,
				defaultStorage: null,
			});

			renderList([eggItem], { updateInventoryLot });

			const dialog = await openPanel(user, "卵");

			await user.click(
				within(dialog).getByRole("button", { name: "10/1に入れた分を直す" }),
			);
			await typeDate(user, "期限", addDays(toDateString(new Date()), 1));
			await chooseExpiryStorage(user, "冷蔵");
			await user.click(screen.getByRole("button", { name: "保存" }));

			await waitFor(() =>
				expect(updateInventoryLot).toHaveBeenCalledWith({
					lotId: lotA,
					expiresOn: addDays(toDateString(new Date()), 1),
					expirySource: "entered",
					expiryKind: null,
					storage: "fridge",
					saveAsIngredientDefault: false,
				}),
			);
			// 編集の欄は、閉じる。
			await waitFor(() =>
				expect(screen.queryByRole("button", { name: "保存" })).toBeNull(),
			);
		});

		it("内訳の換算（1個＝110g）を直して保存すると、換算だけを送る。直していなければ、送らない", async () => {
			const user = userEvent.setup();
			const updateInventoryLot = vi.fn().mockResolvedValue({
				inventoryItemId: eggItem.inventoryItemId,
				quantity: 5,
				lots: eggItem.lots,
				defaultExpiryKind: null,
				defaultStorage: null,
			});

			renderList([eggItem], { updateInventoryLot });

			const dialog = await openPanel(user, "卵");

			await user.click(
				within(dialog).getByRole("button", { name: "10/1に入れた分を直す" }),
			);
			await user.click(screen.getByRole("button", { name: /^換算/u }));
			await user.type(
				screen.getByLabelText("10/1に入れた分の換算の、1つあたりの量"),
				"55",
			);
			await user.click(screen.getByRole("button", { name: "保存" }));

			await waitFor(() =>
				expect(updateInventoryLot).toHaveBeenCalledWith(
					expect.objectContaining({
						lotId: lotA,
						purchaseUnit: { label: "個", quantity: 55, quantityUnitLabel: "g" },
					}),
				),
			);
		});

		it("内訳の換算の量が読めないときは、送らずに理由を出す", async () => {
			const user = userEvent.setup();
			const updateInventoryLot = vi.fn();

			renderList([eggItem], { updateInventoryLot });

			const dialog = await openPanel(user, "卵");

			await user.click(
				within(dialog).getByRole("button", { name: "10/1に入れた分を直す" }),
			);
			await user.click(screen.getByRole("button", { name: /^換算/u }));
			await user.type(
				screen.getByLabelText("10/1に入れた分の換算の、1つあたりの量"),
				"abc",
			);
			await user.click(screen.getByRole("button", { name: "保存" }));

			expect(await screen.findByRole("alert")).toHaveTextContent(
				"1つあたりの量を確認してください",
			);
			expect(updateInventoryLot).not.toHaveBeenCalled();
		});

		it("何も直さずに「保存」を押すと、送らずに閉じる。「やめる」でも、送らない", async () => {
			const user = userEvent.setup();
			const updateInventoryLot = vi.fn();

			renderList([eggItem], { updateInventoryLot });

			const dialog = await openPanel(user, "卵");

			await user.click(
				within(dialog).getByRole("button", { name: "10/1に入れた分を直す" }),
			);
			await user.click(screen.getByRole("button", { name: "保存" }));

			expect(updateInventoryLot).not.toHaveBeenCalled();
			expect(screen.queryByRole("button", { name: "保存" })).toBeNull();

			await user.click(
				within(dialog).getByRole("button", { name: "10/1に入れた分を直す" }),
			);
			await typeDate(user, "期限", "2026-12-24");
			await user.click(screen.getByRole("button", { name: "やめる" }));

			expect(updateInventoryLot).not.toHaveBeenCalled();
		});

		it("期限の種類と「この食材の初期値にする」も、その場の欄で直す", async () => {
			const user = userEvent.setup();
			const updateInventoryLot = vi.fn().mockResolvedValue({
				inventoryItemId: eggItem.inventoryItemId,
				quantity: 5,
				lots: eggItem.lots,
				defaultExpiryKind: null,
				defaultStorage: null,
			});

			renderList([eggItem], { updateInventoryLot });

			const dialog = await openPanel(user, "卵");

			await user.click(
				within(dialog).getByRole("button", { name: "10/1に入れた分を直す" }),
			);
			await typeDate(user, "期限", addDays(toDateString(new Date()), 1));
			await chooseExpiryKind(user, "消費期限");
			await user.click(screen.getByLabelText(/この食材の初期値にする/u));
			await user.click(screen.getByRole("button", { name: "保存" }));

			await waitFor(() =>
				expect(updateInventoryLot).toHaveBeenCalledWith({
					lotId: lotA,
					expiresOn: addDays(toDateString(new Date()), 1),
					expirySource: "entered",
					expiryKind: "use-by",
					storage: null,
					saveAsIngredientDefault: true,
				}),
			);
		});

		it("フォームの「戻る」で、パネルの本体に戻る", async () => {
			const user = userEvent.setup();

			renderList([eggItem], {
				adjustInventoryItem: vi.fn(),
				renameInventoryItem: vi.fn(),
			});

			const dialog = await openPanel(user, "卵");

			await chooseFromMenu(user, dialog, "卵", "名前を変更");
			expect(screen.getByLabelText("卵の呼び名")).toBeInTheDocument();

			await user.click(screen.getByRole("button", { name: "戻る" }));

			expect(screen.queryByLabelText("卵の呼び名")).toBeNull();
			expect(
				screen.getByRole("button", { name: "買い足した" }),
			).toBeInTheDocument();
		});
	});

	describe("有無だけで管理している食材", () => {
		const oilId = "6b1d4f0e-0a0e-4c85-9a3f-111111111111";

		function presenceItem(quantity: number, overrides = {}): InventoryListItem {
			return buildInventoryListItem({
				inventoryItemId: oilId,
				name: "オリーブオイル",
				defaultStorage: "fridge",
				quantity,
				lots: quantity > 0 ? [createLot({ id: "lot-1", quantity })] : [],
				stockUnitCode: "ml",
				stockUnitLabel: "ml",
				trackingMode: "presence",
				...overrides,
			});
		}

		it("数量を出さず、「あり」だけを表示し、ロットにも数量を出さない。調整はない", async () => {
			const user = userEvent.setup();

			renderList([presenceItem(1)], { adjustInventoryItem: vi.fn() });

			const dialog = await openPanel(user, "オリーブオイル");

			expect(within(dialog).getByText("あり")).toBeInTheDocument();
			expect(within(dialog).queryByText(/\d+\s*ml/u)).toBeNull();
			expect(within(dialog).queryByRole("button", { name: "調整" })).toBeNull();
		});

		it("「なくなった」で「なし」になり、「ある」で「あり」に戻る（タイルも同じ）", async () => {
			const user = userEvent.setup();
			const adjustInventoryItem = vi
				.fn()
				.mockResolvedValueOnce({
					status: "applied",
					transactionId: "t1",
					quantity: 0,
					lots: [],
				})
				.mockResolvedValueOnce({
					status: "applied",
					transactionId: "t2",
					quantity: 1,
					lots: [createLot({ id: "lot-2", quantity: 1 })],
				});

			renderList([presenceItem(1)], { adjustInventoryItem });

			const dialog = await openPanel(user, "オリーブオイル");

			await user.click(
				within(dialog).getByRole("button", { name: "なくなった" }),
			);

			expect(
				await screen.findByRole("button", {
					name: "オリーブオイル、なし、ドア",
				}),
			).toBeInTheDocument();
			expect(adjustInventoryItem).toHaveBeenLastCalledWith(
				expect.objectContaining({ operation: "decrease" }),
			);

			await user.click(await screen.findByRole("button", { name: "ある" }));

			expect(
				await screen.findByRole("button", {
					name: "オリーブオイル、あり、ドア",
				}),
			).toBeInTheDocument();
			expect(adjustInventoryItem).toHaveBeenLastCalledWith(
				expect.objectContaining({ operation: "increase" }),
			);
		});

		it("数えない食材を数える側に変えるときは、いまの量を入れてもらう", async () => {
			const user = userEvent.setup();
			const changeTrackingMode = vi.fn().mockResolvedValue({
				inventoryItemId: oilId,
				trackingMode: "estimated",
				quantity: 300,
				lots: [createLot({ id: "lot-1", quantity: 300 })],
			});

			renderList([presenceItem(1)], { changeTrackingMode });

			const dialog = await openPanel(user, "オリーブオイル");

			await chooseFromMenu(user, dialog, "オリーブオイル", "数え方を変える");
			// 数えないのままでは、変えられない。数える側を選ぶと、いまの量の欄が出る
			expect(
				screen.getByRole("button", { name: "この数え方にする" }),
			).toBeDisabled();
			expect(
				screen.queryByRole("textbox", { name: "オリーブオイルのいまの量" }),
			).toBeNull();
			await user.click(screen.getByRole("button", { name: "だいたい" }));
			await user.type(
				screen.getByRole("textbox", { name: "オリーブオイルのいまの量" }),
				"300",
			);
			await user.click(
				screen.getByRole("button", { name: "この数え方にする" }),
			);

			expect(
				await within(await screen.findByRole("dialog")).findAllByText(
					"約 300ml",
				),
			).toHaveLength(2);
			expect(changeTrackingMode).toHaveBeenCalledWith({
				inventoryItemId: oilId,
				trackingMode: "estimated",
				currentQuantity: 300,
			});
		});

		it("数える食材を「数えない」に変えると、数量を出さなくなる。キャンセルすれば変えない", async () => {
			const user = userEvent.setup();
			const changeTrackingMode = vi.fn().mockResolvedValue({
				inventoryItemId: oilId,
				trackingMode: "presence",
				quantity: 1,
				lots: [createLot({ id: "lot-1", quantity: 1 })],
			});

			renderList([presenceItem(300, { trackingMode: "estimated" })], {
				changeTrackingMode,
			});

			const dialog = await openPanel(user, "オリーブオイル");

			await chooseFromMenu(user, dialog, "オリーブオイル", "数え方を変える");
			await user.click(screen.getByRole("button", { name: "数えない" }));
			expect(
				screen.getByText(/いまの量の記録は残りません/u),
			).toBeInTheDocument();
			await user.click(screen.getByRole("button", { name: "キャンセル" }));
			expect(changeTrackingMode).not.toHaveBeenCalled();

			await chooseFromMenu(user, dialog, "オリーブオイル", "数え方を変える");
			await user.click(screen.getByRole("button", { name: "数えない" }));
			await user.click(
				screen.getByRole("button", { name: "この数え方にする" }),
			);

			expect(
				await within(await screen.findByRole("dialog")).findByText("あり"),
			).toBeInTheDocument();
			expect(within(screen.getByRole("dialog")).queryByText(/300/u)).toBeNull();
			expect(changeTrackingMode).toHaveBeenCalledWith({
				inventoryItemId: oilId,
				trackingMode: "presence",
			});
		});

		it("「だいたい」と「正確」を、あとから切り替えられる（いまの量は聞かない）", async () => {
			const user = userEvent.setup();
			const changeTrackingMode = vi.fn().mockResolvedValue({
				inventoryItemId: oilId,
				trackingMode: "exact",
				quantity: 300,
				lots: [createLot({ id: "lot-1", quantity: 300 })],
			});

			renderList([presenceItem(300, { trackingMode: "estimated" })], {
				changeTrackingMode,
			});

			const dialog = await openPanel(user, "オリーブオイル");

			await chooseFromMenu(user, dialog, "オリーブオイル", "数え方を変える");
			expect(screen.getByRole("button", { name: "だいたい" })).toHaveAttribute(
				"aria-pressed",
				"true",
			);
			await user.click(screen.getByRole("button", { name: "正確" }));
			expect(
				screen.queryByRole("textbox", { name: "オリーブオイルのいまの量" }),
			).toBeNull();
			await user.click(
				screen.getByRole("button", { name: "この数え方にする" }),
			);

			await waitFor(() =>
				expect(changeTrackingMode).toHaveBeenCalledWith({
					inventoryItemId: oilId,
					trackingMode: "exact",
				}),
			);
		});
	});

	describe("削除と呼び名の変更", () => {
		const chickenId = "6b1d4f0e-0a0e-4c85-9a3f-222222222222";

		function chicken(overrides: Partial<InventoryListItem> = {}) {
			return buildInventoryListItem({
				inventoryItemId: chickenId,
				name: "鶏もも肉",
				quantity: 300,
				stockUnitCode: "g",
				stockUnitLabel: "g",
				...overrides,
			});
		}

		it("削除は、確認のあとで行い、一覧から消える。やめれば消えない", async () => {
			const user = userEvent.setup();
			const deleteInventoryItem = vi.fn().mockResolvedValue(true);

			renderList([chicken()], { deleteInventoryItem });

			const dialog = await openPanel(user, "鶏もも肉");

			await chooseFromMenu(user, dialog, "鶏もも肉", "削除");

			expect(deleteInventoryItem).not.toHaveBeenCalled();
			expect(screen.getByText(/内訳と履歴も消えます/u)).toBeInTheDocument();

			await user.click(screen.getByRole("button", { name: "やめる" }));
			expect(screen.queryByText(/内訳と履歴も消えます/u)).toBeNull();

			await chooseFromMenu(user, dialog, "鶏もも肉", "削除");
			await user.click(screen.getByRole("button", { name: "削除する" }));

			await waitFor(() =>
				expect(
					screen.queryByRole("button", { name: /^鶏もも肉、/u }),
				).not.toBeInTheDocument(),
			);
			expect(deleteInventoryItem).toHaveBeenCalledWith(chickenId);
		});

		it("削除したあと、フォーカスは次のタイルへ移る", async () => {
			const user = userEvent.setup();

			renderList(
				[
					chicken({ name: "鶏もも肉" }),
					chicken({
						inventoryItemId: "6b1d4f0e-0a0e-4c85-9a3f-333333333333",
						name: "鶏むね肉",
					}),
				],
				{ deleteInventoryItem: vi.fn().mockResolvedValue(true) },
			);

			const dialog = await openPanel(user, "鶏もも肉");

			await chooseFromMenu(user, dialog, "鶏もも肉", "削除");
			await user.click(screen.getByRole("button", { name: "削除する" }));

			await waitFor(() =>
				expect(
					screen.getByRole("button", { name: /^鶏むね肉、/u }),
				).toHaveFocus(),
			);
		});

		it("削除に失敗したら、エラーを出し、一覧に残す", async () => {
			const user = userEvent.setup();

			renderList([chicken()], {
				deleteInventoryItem: vi.fn().mockRejectedValue(new Error("offline")),
			});

			const dialog = await openPanel(user, "鶏もも肉");

			await chooseFromMenu(user, dialog, "鶏もも肉", "削除");
			await user.click(screen.getByRole("button", { name: "削除する" }));

			// ネットワークなどの内部の文（英語）は出さず、操作の失敗として知らせる。
			const alert = await screen.findByRole("alert");

			expect(alert).toHaveTextContent("在庫を削除できませんでした");
			expect(alert).not.toHaveTextContent("offline");
			expect(
				screen.getByRole("button", { name: /^鶏もも肉、/u }),
			).toBeInTheDocument();
		});

		it("呼び名を付けると、タイルには呼び名が出て、パネルの見出しに元の名前も添える。空にすると元に戻る", async () => {
			const user = userEvent.setup();
			const renameInventoryItem = vi
				.fn()
				.mockImplementation(async (command) => command);

			renderList([chicken()], { renameInventoryItem });

			const dialog = await openPanel(user, "鶏もも肉");

			await chooseFromMenu(user, dialog, "鶏もも肉", "名前を変更");
			await user.type(
				screen.getByLabelText("鶏もも肉の呼び名"),
				"イオンで買った鶏もも",
			);
			await user.click(screen.getByRole("button", { name: "この名前にする" }));

			expect(
				await screen.findByRole("dialog", {
					name: "イオンで買った鶏もも（鶏もも肉）",
				}),
			).toBeInTheDocument();
			expect(
				screen.getByRole("button", { name: /^イオンで買った鶏もも、/u }),
			).toBeInTheDocument();
			expect(renameInventoryItem).toHaveBeenLastCalledWith({
				inventoryItemId: chickenId,
				displayName: "イオンで買った鶏もも",
			});

			await chooseFromMenu(
				user,
				screen.getByRole("dialog"),
				"イオンで買った鶏もも",
				"名前を変更",
			);
			await user.clear(screen.getByLabelText("鶏もも肉の呼び名"));
			await user.click(screen.getByRole("button", { name: "元の名前に戻す" }));

			expect(
				await screen.findByRole("dialog", { name: "鶏もも肉" }),
			).toBeInTheDocument();
			expect(renameInventoryItem).toHaveBeenLastCalledWith({
				inventoryItemId: chickenId,
				displayName: null,
			});
		});

		it("未設定のカテゴリは名前から推定して出し、「カテゴリを変える」で選んだカテゴリを保存する", async () => {
			const user = userEvent.setup();
			const setInventoryItemCategory = vi
				.fn()
				.mockImplementation(async (command) => command);

			renderList([chicken()], { setInventoryItemCategory });

			const dialog = await openPanel(user, "鶏もも肉");

			expect(within(dialog).getByText("肉・肉加工品")).toBeInTheDocument();

			await chooseFromMenu(user, dialog, "鶏もも肉", "カテゴリを変える");
			expect(screen.getByLabelText("カテゴリ")).toHaveValue("meat");
			await user.selectOptions(screen.getByLabelText("カテゴリ"), "household");
			await user.click(
				screen.getByRole("button", { name: "このカテゴリにする" }),
			);

			expect(
				await within(screen.getByRole("dialog")).findByText("日用品"),
			).toBeInTheDocument();
			expect(setInventoryItemCategory).toHaveBeenCalledWith({
				inventoryItemId: chickenId,
				categoryId: "household",
			});
		});
	});

	describe("単位を変える", () => {
		const chickenId = "6b1d4f0e-0a0e-4c85-9a3f-333333333333";

		function chicken() {
			return buildInventoryListItem({
				inventoryItemId: chickenId,
				name: "鶏もも肉",
				quantity: 900,
				stockUnitCode: "g",
				stockUnitLabel: "g",
				lots: [
					createLot({ id: "early", quantity: 300, expiresOn: "2026-10-10" }),
					createLot({ id: "late", quantity: 600, expiresOn: "2026-10-20" }),
				],
			});
		}

		it("候補から単位を選ぶと、ロットごとに換算した量が入り、ロットごとに直して保存できる", async () => {
			const user = userEvent.setup();
			const changeStockUnit = vi.fn().mockResolvedValue({
				inventoryItemId: chickenId,
				stockUnitCode: "count",
				stockUnitLabel: "枚",
				quantity: 3,
				lots: [
					createLot({ id: "early", quantity: 1, expiresOn: "2026-10-10" }),
					createLot({ id: "late", quantity: 2, expiresOn: "2026-10-20" }),
				],
			});

			renderList([chicken()], { changeStockUnit });

			const dialog = await openPanel(user, "鶏もも肉");

			await chooseFromMenu(user, dialog, "鶏もも肉", "単位を変える");
			await user.selectOptions(
				screen.getByRole("combobox", { name: "鶏もも肉の新しい単位" }),
				"count:枚",
			);

			// 300g → 1.2枚、600g → 2.4枚 が、ロットごとの目安として入る
			const [early, late] = screen.getAllByLabelText(
				"10/1に入れた分の新しい単位での量",
			);

			if (!early || !late) {
				throw new Error("ロットの欄が見つかりません");
			}

			expect(early).toHaveValue("1.2");
			expect(late).toHaveValue("2.4");

			await user.clear(early);
			await user.type(early, "1");
			await user.click(screen.getByRole("button", { name: "この単位にする" }));

			expect(await screen.findAllByText("3枚")).not.toHaveLength(0);
			expect(changeStockUnit).toHaveBeenCalledWith({
				inventoryItemId: chickenId,
				stockUnitCode: "count",
				stockUnitLabel: "枚",
				lotQuantities: [
					{ lotId: "early", quantity: 1 },
					{ lotId: "late", quantity: 2.4 },
				],
			});
		});

		it("現在の単位は候補に出ない。有無だけの食材には、ボタンを出さない", async () => {
			const user = userEvent.setup();

			renderList(
				[
					chicken(),
					buildInventoryListItem({
						inventoryItemId: "oil",
						name: "オリーブオイル",
						trackingMode: "presence",
						quantity: 1,
					}),
				],
				{ changeStockUnit: vi.fn() },
			);

			const dialog = await openPanel(user, "鶏もも肉");

			await chooseFromMenu(user, dialog, "鶏もも肉", "単位を変える");

			// マスタにある単位だけ：鶏もも肉は g（いまの単位）と枚。ml や個は出ない
			expect(
				within(dialog)
					.getAllByRole("option")
					.map((option) => option.textContent),
			).toEqual(["枚"]);

			await user.click(screen.getByRole("button", { name: "戻る" }));
			await user.click(
				within(screen.getByRole("dialog")).getByRole("button", {
					name: "閉じる",
				}),
			);
			await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());

			const oilDialog = await openPanel(user, "オリーブオイル");

			// 出せる操作がないので、「…」も出さない。
			expect(
				within(oilDialog).queryByRole("button", {
					name: "オリーブオイルのその他",
				}),
			).toBeNull();
		});

		it("マスタにない食材は、「その他」で呼び名を入れた単位に変えられる（ロットごとの量は自分で入れる）", async () => {
			const user = userEvent.setup();
			const changeStockUnit = vi.fn().mockResolvedValue({
				inventoryItemId: chickenId,
				stockUnitCode: "count",
				stockUnitLabel: "袋",
				quantity: 3,
				lots: [createLot({ id: "only", quantity: 3 })],
			});

			renderList(
				[
					buildInventoryListItem({
						inventoryItemId: chickenId,
						name: "謎の食材",
						quantity: 900,
						stockUnitCode: "g",
						stockUnitLabel: "g",
						lots: [createLot({ id: "only", quantity: 900 })],
					}),
				],
				{ changeStockUnit },
			);

			const dialog = await openPanel(user, "謎の食材");

			await chooseFromMenu(user, dialog, "謎の食材", "単位を変える");
			await user.selectOptions(
				screen.getByRole("combobox", { name: "謎の食材の新しい単位" }),
				"custom",
			);

			const lotField = screen.getByLabelText(
				"10/1に入れた分の新しい単位での量",
			);

			expect(lotField).toHaveValue("");

			// 呼び名が空のままでは、変えない。
			await user.click(screen.getByRole("button", { name: "この単位にする" }));
			expect(await screen.findByRole("alert")).toHaveTextContent(
				"単位の呼び名を入力してください",
			);
			expect(changeStockUnit).not.toHaveBeenCalled();

			await user.type(screen.getByLabelText("単位の呼び名"), "袋");
			await user.type(lotField, "3");
			await user.click(screen.getByRole("button", { name: "この単位にする" }));

			expect(await screen.findAllByText("3袋")).not.toHaveLength(0);
			expect(changeStockUnit).toHaveBeenCalledWith({
				inventoryItemId: chickenId,
				stockUnitCode: "count",
				stockUnitLabel: "袋",
				lotQuantities: [{ lotId: "only", quantity: 3 }],
			});
		});

		it("換算できない単位では、目安が空になり、変更に失敗したら、エラーを出して元の単位のまま", async () => {
			const user = userEvent.setup();
			const changeStockUnit = vi
				.fn()
				.mockRejectedValue(
					new Error("この単位には換算できないため、いまの量を入力してください"),
				);

			renderList(
				[
					buildInventoryListItem({
						inventoryItemId: chickenId,
						name: "謎の食材",
						quantity: 900,
						stockUnitCode: "g",
						stockUnitLabel: "g",
						lots: [createLot({ id: "only", quantity: 900 })],
					}),
				],
				{ changeStockUnit },
			);

			const dialog = await openPanel(user, "謎の食材");

			await chooseFromMenu(user, dialog, "謎の食材", "単位を変える");
			await user.selectOptions(
				screen.getByRole("combobox", { name: "謎の食材の新しい単位" }),
				"count:個",
			);
			expect(
				screen.getByLabelText("10/1に入れた分の新しい単位での量"),
			).toHaveValue("");

			await user.click(screen.getByRole("button", { name: "この単位にする" }));

			expect(await screen.findByRole("alert")).toHaveTextContent(
				"いまの量を入力",
			);
			expect(
				screen.getByRole("button", { name: /^謎の食材、.*900グラム/u }),
			).toBeInTheDocument();
		});
	});

	describe("入れた分ごとの量を、使った・買い足したで増減する", () => {
		function milk() {
			return buildInventoryListItem({
				inventoryItemId: "2b6a4f10-6c1d-4e2a-9b1f-0c7d5e3a9f01",
				name: "牛乳",
				quantity: 500,
				stockUnitCode: "ml",
				stockUnitLabel: "ml",
				lots: [createLot({ id: lotA, quantity: 500 })],
			});
		}

		function applied(quantity: number) {
			return {
				status: "applied",
				transactionId: "71af9bc7-03ed-4df4-a783-a45e743a81f7",
				quantity,
				lots: [createLot({ id: lotA, quantity })],
			};
		}

		it("入れた分の編集で「使った」「買い足した」を押すと、その分だけを増減して、編集は開いたまま。有無だけの食材には、量の欄を出さない", async () => {
			const user = userEvent.setup();
			const adjustInventoryItem = vi
				.fn()
				.mockResolvedValueOnce(applied(300))
				.mockResolvedValueOnce(applied(350));

			renderList(
				[
					milk(),
					buildInventoryListItem({
						inventoryItemId: "oil",
						name: "オリーブオイル",
						quantity: 1,
						trackingMode: "presence",
						lots: [createLot({ id: "lot-2", quantity: 1 })],
					}),
				],
				{ adjustInventoryItem, updateInventoryLot: vi.fn() },
			);

			const oilDialog = await openPanel(user, "オリーブオイル");

			await user.click(
				within(oilDialog).getByRole("button", { name: "10/1に入れた分を直す" }),
			);
			expect(
				screen.queryByLabelText("10/1に入れた分の使った量・買い足した量"),
			).toBeNull();
			expect(screen.getByLabelText("期限")).toBeInTheDocument();

			// 編集は、シートの中身を切り替えて出す。「戻る」で本体に戻り、「閉じる」でパネルを閉じる。
			await user.click(within(oilDialog).getByRole("button", { name: "戻る" }));
			expect(
				within(oilDialog).getByRole("button", { name: "10/1に入れた分を直す" }),
			).toBeInTheDocument();
			await user.click(
				within(oilDialog).getByRole("button", { name: "閉じる" }),
			);
			await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());

			const dialog = await openPanel(user, "牛乳");

			await user.click(
				within(dialog).getByRole("button", { name: "10/1に入れた分を直す" }),
			);

			const amount = screen.getByLabelText(
				"10/1に入れた分の使った量・買い足した量",
			);

			await user.type(amount, "200");
			await user.click(screen.getByRole("button", { name: "使った" }));

			await waitFor(() =>
				expect(adjustInventoryItem).toHaveBeenLastCalledWith(
					expect.objectContaining({
						operation: "decrease",
						inputQuantity: 200,
						allocations: [{ lotId: lotA, quantity: 200 }],
					}),
				),
			);
			expect(await screen.findAllByText("300ml")).not.toHaveLength(0);
			// 編集は開いたまま、欄は空に戻る。
			expect(amount).toHaveValue("");

			await user.type(amount, "50");
			await user.click(screen.getByRole("button", { name: "買い足した" }));

			await waitFor(() =>
				expect(adjustInventoryItem).toHaveBeenLastCalledWith(
					expect.objectContaining({
						operation: "increase",
						inputQuantity: 50,
						allocations: [{ lotId: lotA, quantity: 50 }],
					}),
				),
			);
		});

		it("量が読めないときは送らず、失敗したときはエラーを出す", async () => {
			const user = userEvent.setup();
			const adjustInventoryItem = vi
				.fn()
				.mockRejectedValue(new Error("failed"));

			renderList([milk()], { adjustInventoryItem });

			const dialog = await openPanel(user, "牛乳");

			await user.click(
				within(dialog).getByRole("button", { name: "10/1に入れた分を直す" }),
			);

			const amount = screen.getByLabelText(
				"10/1に入れた分の使った量・買い足した量",
			);

			await user.type(amount, "abc");
			await user.click(screen.getByRole("button", { name: "使った" }));

			expect(await screen.findByRole("alert")).toHaveTextContent("数量を確認");
			expect(adjustInventoryItem).not.toHaveBeenCalled();

			await user.clear(amount);
			await user.type(amount, "100");
			await user.click(screen.getByRole("button", { name: "使った" }));

			await waitFor(() =>
				expect(screen.getByRole("alert")).toHaveTextContent(
					"在庫数量を変更できませんでした",
				),
			);
		});

		it("打った量を覚えて、次から、量の欄のチップに出す（押すと、その量が入る）", async () => {
			const user = userEvent.setup();
			const adjustInventoryItem = vi.fn().mockResolvedValue(applied(300));

			renderList([milk()], { adjustInventoryItem });

			const dialog = await openPanel(user, "牛乳");
			const amount = within(dialog).getByRole("textbox", {
				name: "牛乳の使った量・買い足した量",
			});

			expect(
				within(dialog).queryByRole("button", {
					name: "前に打った量：200mlにする",
				}),
			).toBeNull();

			await user.type(amount, "200");
			await user.click(within(dialog).getByRole("button", { name: "使った" }));
			await waitFor(() => expect(amount).toHaveValue(""));

			await user.click(
				within(dialog).getByRole("button", {
					name: "前に打った量：200mlにする",
				}),
			);

			expect(amount).toHaveValue("200");
		});
	});

	describe("在庫の絵を、自分で組み立てる", () => {
		const eggId = "1fc94e80-a9cf-4458-b0e6-3d72550cce06";

		async function openArtEditor(user: ReturnType<typeof userEvent.setup>) {
			const panel = await openPanel(user, "卵");

			await user.click(
				within(panel).getByRole("button", { name: "卵の絵を変える" }),
			);

			return screen.findByRole("dialog", { name: "卵の絵" });
		}

		it("いまの絵から始め、部品を足して「決定」すると、その絵を保存する。何も変えずに「決定」なら、送らない", async () => {
			const user = userEvent.setup();
			const setInventoryItemArt = vi
				.fn()
				.mockImplementation(async (command) => command);

			renderList([stocked({ inventoryItemId: eggId })], {
				setInventoryItemArt,
			});

			let editor = await openArtEditor(user);

			await user.click(within(editor).getByRole("button", { name: "決定" }));
			expect(setInventoryItemArt).not.toHaveBeenCalled();

			editor = await openArtEditor(user);
			await user.click(within(editor).getByRole("button", { name: "パーツ" }));

			const firstPart = findDishPart(dishPartCategories[0]?.partIds[0] ?? "");

			if (!firstPart) throw new Error("棚の部品がありません");

			fireEvent.click(
				within(editor).getByRole("button", { name: firstPart.label }),
			);
			await user.click(within(editor).getByRole("button", { name: "決定" }));

			await waitFor(() =>
				expect(setInventoryItemArt).toHaveBeenCalledWith({
					inventoryItemId: eggId,
					art: [
						expect.objectContaining({ partId: "raw-egg" }),
						expect.objectContaining({ partId: firstPart.id }),
					],
				}),
			);
			await waitFor(() =>
				expect(screen.queryByRole("dialog", { name: "卵の絵" })).toBeNull(),
			);
		});

		it("自分の絵があるときは、「名前から決める絵に戻す」で、自分の絵をやめる。失敗したら、編集の中にエラーを出す", async () => {
			const user = userEvent.setup();
			const setInventoryItemArt = vi
				.fn()
				.mockRejectedValueOnce(new Error("failed"))
				.mockImplementation(async (command) => command);

			renderList(
				[
					stocked({
						inventoryItemId: eggId,
						art: [{ partId: "onion", x: 50, y: 50 }],
					}),
				],
				{ setInventoryItemArt },
			);

			const editor = await openArtEditor(user);
			const reset = within(editor).getByRole("button", {
				name: "名前から決める絵に戻す",
			});

			await user.click(reset);
			expect(await within(editor).findByRole("alert")).toHaveTextContent(
				"絵を保存できませんでした",
			);

			await user.click(reset);

			await waitFor(() =>
				expect(setInventoryItemArt).toHaveBeenLastCalledWith({
					inventoryItemId: eggId,
					art: null,
				}),
			);
		});
	});
});
