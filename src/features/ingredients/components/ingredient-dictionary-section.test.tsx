import { act, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState } from "react";
import { describe, expect, it, vi } from "vitest";
import { getToasts } from "#/components/toast/toast-store";
import { UserFacingError } from "#/errors/user-facing-error";
import { buildDictionaryEntry } from "#/test/builders/build-ingredient-dictionary";
import type { IngredientDictionaryRepository } from "../application/ingredient-dictionary-repository";
import {
	type IngredientDictionaryCommand,
	manageIngredientDictionary,
} from "../application/manage-ingredient-dictionary";
import type { IngredientDictionaryEntry } from "../domain/ingredient-dictionary";
import {
	type IngredientDictionaryStore,
	useEditableIngredientDictionary,
} from "../hooks/use-editable-ingredient-dictionary";
import { IngredientDictionarySection } from "./ingredient-dictionary-section";

const dashiId = "00000000-0000-4000-8000-000000000001";
const eggId = "00000000-0000-4000-8000-000000000002";

function Section({ store: initial }: { store: IngredientDictionaryStore }) {
	const [store] = useState(initial);

	return (
		<IngredientDictionarySection {...useEditableIngredientDictionary(store)} />
	);
}

// メモリの上で本当に動く辞書（サーバーでの確かめも、本物の manageIngredientDictionary を通す）。
function createStore(initial: IngredientDictionaryEntry[]) {
	let entries = [...initial];
	const repository: IngredientDictionaryRepository = {
		list: async () => entries,
		create: async (name) => {
			entries = [...entries, buildDictionaryEntry({ id: `new-${name}`, name })];

			return `new-${name}`;
		},
		rename: async (id, name) => {
			entries = entries.map((entry) =>
				entry.id === id ? { ...entry, name } : entry,
			);
		},
		addAlias: async (id, alias) => {
			entries = entries.map((entry) =>
				entry.id === id
					? { ...entry, aliases: [...entry.aliases, alias] }
					: entry,
			);
		},
		removeAlias: async (id, alias) => {
			entries = entries.map((entry) =>
				entry.id === id
					? {
							...entry,
							aliases: entry.aliases.filter((name) => name !== alias),
						}
					: entry,
			);
		},
		remove: async (id) => {
			entries = entries.filter((entry) => entry.id !== id);
		},
		absorb: async () => {},
		setUnmanaged: async (id, unmanaged) => {
			entries = entries.map((entry) =>
				entry.id === id ? { ...entry, unmanaged } : entry,
			);
		},
	};
	const runCommand = vi.fn((command: IngredientDictionaryCommand) =>
		manageIngredientDictionary(command, repository),
	);

	render(
		<Section
			store={{
				loadCached: async () => undefined,
				loadRemote: () => repository.list(),
				send: runCommand,
			}}
		/>,
	);

	return { runCommand };
}

const dashi = buildDictionaryEntry({ id: dashiId, name: "マイだし" });
const egg = buildDictionaryEntry({
	id: eggId,
	name: "卵",
	aliases: ["たまご", "玉子"],
	hasInventory: true,
});

async function open(name: RegExp) {
	const user = userEvent.setup();

	await user.click(await screen.findByRole("button", { name }));

	return user;
}

describe("IngredientDictionarySection", () => {
	it("ない名前を探すと、その名前で足せる。もうある名前では、足す行を出さない", async () => {
		const user = userEvent.setup();

		createStore([dashi]);
		await screen.findByRole("button", { name: /マイだし/u });

		const search = screen.getByLabelText("材料を探す・足す");

		await user.type(search, "マイだし");
		expect(screen.queryByRole("button", { name: /足す/u })).toBeNull();

		await user.clear(search);
		await user.type(search, "うちのたれ");
		await user.click(
			screen.getByRole("button", {
				name: "「うちのたれ」を新しい材料として足す",
			}),
		);

		expect(
			await screen.findByRole("button", { name: /^うちのたれ/u }),
		).toBeInTheDocument();
		expect(search).toHaveValue("");
	});

	it("呼び名を足して、消して、元に戻せる（カタログの別名は出さない）", async () => {
		createStore([egg]);
		const user = await open(/^卵/u);

		expect(screen.queryByRole("list", { name: "卵の呼び名" })).toBeNull();
		await user.type(screen.getByLabelText("呼び名を足す"), "タマ");
		await user.click(screen.getByRole("button", { name: "足す" }));

		await user.click(
			await screen.findByRole("button", { name: "呼び名「タマ」を消す" }),
		);
		expect(screen.queryByRole("list", { name: "卵の呼び名" })).toBeNull();

		act(() => {
			getToasts().at(-1)?.action?.onClick();
		});
		expect(
			await screen.findByRole("list", { name: "卵の呼び名" }),
		).toHaveTextContent("タマ");
	});

	it("名前は、書き換えたときだけ「保存」が出る", async () => {
		createStore([dashi]);
		const user = await open(/^マイだし/u);

		expect(screen.queryByRole("button", { name: "保存" })).toBeNull();
		await user.type(screen.getByLabelText("名前"), "の素");
		await user.click(screen.getByRole("button", { name: "保存" }));

		expect(
			await screen.findByRole("dialog", { name: "マイだしの素" }),
		).toBeInTheDocument();
		expect(screen.queryByRole("button", { name: "保存" })).toBeNull();
	});

	it("使えない呼び名（別のカタログの食材の別名）は、送らずに理由を出す", async () => {
		const { runCommand } = createStore([dashi]);
		const user = await open(/^マイだし/u);

		await user.type(screen.getByLabelText("呼び名を足す"), "しょうゆ");
		await user.click(screen.getByRole("button", { name: "足す" }));

		expect(screen.getByRole("alert")).toHaveTextContent("呼び名にできません");
		expect(runCommand).not.toHaveBeenCalled();
	});

	it("消す前に確かめる。やめると残り、消すと一覧からなくなる", async () => {
		const { runCommand } = createStore([egg, dashi]);
		const user = await open(/^マイだし/u);

		await user.click(screen.getByRole("button", { name: "この材料を消す" }));
		expect(
			screen.getByRole("alertdialog", { name: "マイだしを消しますか" }),
		).toBeInTheDocument();
		await user.click(screen.getByRole("button", { name: "やめる" }));
		expect(runCommand).not.toHaveBeenCalled();

		await user.click(screen.getByRole("button", { name: "この材料を消す" }));
		await user.click(screen.getByRole("button", { name: "消す" }));
		await waitFor(() =>
			expect(screen.queryByRole("button", { name: /^マイだし/u })).toBeNull(),
		);
		expect(screen.getByRole("button", { name: /^卵/u })).toBeInTheDocument();
	});

	it("在庫のある材料は、消すことも、在庫で数えないようにすることもできない", async () => {
		createStore([egg]);
		await open(/^卵/u);

		expect(
			screen.getByRole("button", { name: "この材料を消す" }),
		).toBeDisabled();
		expect(
			screen.getByRole("switch", { name: "卵を在庫で数える" }),
		).toBeDisabled();
	});

	it("「在庫で数える」をオフにすると、「管理しない」として保存し、一覧に札が出る", async () => {
		const { runCommand } = createStore([dashi]);
		const user = await open(/^マイだし/u);
		const toggle = screen.getByRole("switch", {
			name: "マイだしを在庫で数える",
		});

		expect(toggle).toBeChecked();
		await user.click(toggle);
		expect(toggle).not.toBeChecked();
		await waitFor(() =>
			expect(runCommand).toHaveBeenCalledWith({
				kind: "set-unmanaged",
				ingredientId: dashiId,
				unmanaged: true,
			}),
		);

		await user.click(screen.getByRole("button", { name: "閉じる" }));
		expect(
			screen.getByRole("button", { name: /^マイだし.*在庫で数えない/u }),
		).toBeInTheDocument();
	});

	it("サーバーで断られたら、その理由を出す", async () => {
		const user = userEvent.setup();

		render(
			<Section
				store={{
					loadCached: async () => undefined,
					loadRemote: async () => [dashi],
					send: async () => {
						throw new UserFacingError("材料は500個までです", {
							code: "INVALID_INPUT",
						});
					},
				}}
			/>,
		);
		await screen.findByRole("button", { name: /^マイだし/u });

		await user.type(screen.getByLabelText("材料を探す・足す"), "うちのたれ");
		await user.click(
			screen.getByRole("button", { name: /新しい材料として足す/u }),
		);

		expect(await screen.findByRole("alert")).toHaveTextContent(
			"材料は500個までです",
		);
	});

	it("並べて見せる幅では、消して返事を待つ間に、別の材料の確認を出さない。断られたら、一覧に戻して理由を出す", async () => {
		Object.defineProperty(window, "matchMedia", {
			configurable: true,
			value: () => ({
				matches: true,
				addEventListener: () => {},
				removeEventListener: () => {},
			}),
		});

		try {
			let refuse = () => {};

			render(
				<Section
					store={{
						loadCached: async () => undefined,
						loadRemote: async () => [egg, dashi],
						send: () =>
							new Promise((_, reject) => {
								refuse = () =>
									reject(
										new UserFacingError("消せませんでした", {
											code: "INVALID_INPUT",
										}),
									);
							}),
					}}
				/>,
			);
			const user = await open(/^マイだし/u);

			await user.click(screen.getByRole("button", { name: "この材料を消す" }));
			await user.click(screen.getByRole("button", { name: "消す" }));

			expect(screen.queryByRole("alertdialog")).toBeNull();
			expect(screen.queryByRole("button", { name: /^マイだし/u })).toBeNull();

			await waitFor(() => {
				refuse();
				expect(screen.getByRole("alert")).toHaveTextContent("消せませんでした");
			});
			expect(
				screen.getByRole("button", { name: /^マイだし/u }),
			).toBeInTheDocument();
		} finally {
			Reflect.deleteProperty(window, "matchMedia");
		}
	});
});
