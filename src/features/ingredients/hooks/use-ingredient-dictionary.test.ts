import { act, renderHook, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { IngredientDictionaryEntry } from "../domain/ingredient-dictionary";
import * as ingredientDictionaryApi from "../infrastructure/ingredient-dictionary-api";
import { useIngredientDictionaryWithActions } from "./use-ingredient-dictionary";

vi.mock("../infrastructure/ingredient-dictionary-api", () => ({
	listIngredientDictionary: vi.fn(),
	manageIngredientDictionary: vi.fn(),
}));

vi.mock("../infrastructure/dexie-ingredient-dictionary-cache", () => ({
	createDexieIngredientDictionaryCache: () => ({
		save: async () => {},
		find: async () => undefined,
	}),
}));

const ownEntry: IngredientDictionaryEntry = {
	id: "ingredient-1",
	name: "自家製だれ",
	aliases: [],
	hasInventory: true,
	unmanaged: false,
};

describe("useIngredientDictionaryWithActions", () => {
	it("reload で読み直すと、あとから在庫に入った自分の材料が、辞書に入る", async () => {
		const list = vi.mocked(ingredientDictionaryApi.listIngredientDictionary);
		list.mockResolvedValueOnce([]).mockResolvedValueOnce([ownEntry]);

		const { result } = renderHook(() =>
			useIngredientDictionaryWithActions("user:user-1"),
		);

		await waitFor(() => expect(result.current.dictionary).toBeDefined());
		expect(
			result.current.dictionary?.findCanonicalName("自家製だれ"),
		).toBeUndefined();

		act(() => result.current.reload());

		await waitFor(() =>
			expect(result.current.dictionary?.findCanonicalName("自家製だれ")).toBe(
				"自家製だれ",
			),
		);
		expect(list).toHaveBeenCalledTimes(2);
	});
});
