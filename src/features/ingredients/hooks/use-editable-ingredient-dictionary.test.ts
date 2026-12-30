import { act, renderHook, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { buildDictionaryEntry } from "#/test/builders/build-ingredient-dictionary";
import type { IngredientDictionaryChange } from "../domain/apply-ingredient-dictionary-change";
import {
	type IngredientDictionaryStore,
	useEditableIngredientDictionary,
} from "./use-editable-ingredient-dictionary";

const id = "00000000-0000-4000-8000-000000000001";
const cached = buildDictionaryEntry({ id, name: "マイだし" });

function createStore(
	overrides: Partial<IngredientDictionaryStore> = {},
): IngredientDictionaryStore {
	return {
		loadCached: async () => [cached],
		loadRemote: async () => [cached],
		send: async () => {},
		...overrides,
	};
}

function addAlias(alias: string): IngredientDictionaryChange {
	return { kind: "add-alias", ingredientId: id, alias };
}

describe("useEditableIngredientDictionary", () => {
	it("端末の控えを、サーバーの返事を待たずに見せる", async () => {
		const store = createStore({ loadRemote: () => new Promise(() => {}) });
		const { result } = renderHook(() => useEditableIngredientDictionary(store));

		await waitFor(() => expect(result.current.entries).toEqual([cached]));
	});

	it("書き換えは、返事を待たずに見せる。断られたら、その変更だけを取り消して理由を返す", async () => {
		const send = vi
			.fn<IngredientDictionaryStore["send"]>()
			.mockRejectedValueOnce(new Error("network"))
			.mockResolvedValueOnce();
		const loadRemote = vi
			.fn<IngredientDictionaryStore["loadRemote"]>()
			.mockResolvedValueOnce([cached])
			.mockResolvedValueOnce([{ ...cached, aliases: ["うちのだし"] }]);
		const store = createStore({ send, loadRemote });
		const { result } = renderHook(() => useEditableIngredientDictionary(store));

		await waitFor(() => expect(result.current.entries).not.toBeNull());

		let results: Promise<(string | null)[]> = Promise.resolve([]);

		act(() => {
			results = Promise.all([
				result.current.run(addAlias("断られる")),
				result.current.run(addAlias("うちのだし")),
			]);
		});

		expect(result.current.entries?.[0]?.aliases).toEqual([
			"断られる",
			"うちのだし",
		]);

		await act(async () => {
			expect(await results).toEqual([
				expect.stringContaining("保存できませんでした"),
				null,
			]);
		});
		expect(result.current.entries?.[0]?.aliases).toEqual(["うちのだし"]);
	});

	it("続けて書き換えても、1つずつ順に送る", async () => {
		let finishFirst = () => {};
		const send = vi
			.fn<IngredientDictionaryStore["send"]>()
			.mockImplementationOnce(
				() =>
					new Promise((resolve) => {
						finishFirst = resolve;
					}),
			)
			.mockResolvedValue();
		const store = createStore({ send });
		const { result } = renderHook(() => useEditableIngredientDictionary(store));

		await waitFor(() => expect(result.current.entries).not.toBeNull());
		act(() => {
			void result.current.run(addAlias("一"));
			void result.current.run(addAlias("二"));
		});
		await waitFor(() => expect(send).toHaveBeenCalledTimes(1));

		await act(async () => finishFirst());
		await waitFor(() => expect(send).toHaveBeenCalledTimes(2));
	});

	it("ほかの操作で変わったあとは、読み直せる", async () => {
		const added = buildDictionaryEntry({ id: "added", name: "うちのたれ" });
		const loadRemote = vi
			.fn<IngredientDictionaryStore["loadRemote"]>()
			.mockResolvedValueOnce([cached])
			.mockResolvedValueOnce([cached, added]);
		const store = createStore({ loadRemote });
		const { result } = renderHook(() => useEditableIngredientDictionary(store));

		await waitFor(() => expect(result.current.entries).toEqual([cached]));
		act(() => result.current.reload());

		await waitFor(() =>
			expect(result.current.entries).toEqual([cached, added]),
		);
	});
});
