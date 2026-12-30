import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { describeError } from "#/errors/user-facing-error";
import {
	applyIngredientDictionaryChange,
	type IngredientDictionaryChange,
} from "../domain/apply-ingredient-dictionary-change";
import type { IngredientDictionaryEntry } from "../domain/ingredient-dictionary";

export type IngredientDictionaryStore = {
	// この端末の控え（なければ undefined）。
	loadCached: () => Promise<readonly IngredientDictionaryEntry[] | undefined>;
	loadRemote: () => Promise<IngredientDictionaryEntry[]>;
	send: (change: IngredientDictionaryChange) => Promise<void>;
};

export type EditableIngredientDictionary = {
	// null は、まだ分からない（控えがなく、サーバーの返事を待っている）。
	entries: readonly IngredientDictionaryEntry[] | null;
	loadError: string | null;
	// 失敗したら、画面に出す文を返す（成功なら null）。
	run: (change: IngredientDictionaryChange) => Promise<string | null>;
	// ほかの操作（ファイルから戻すなど）で変わったあとに、読み直す。
	reload: () => void;
};

type Pending = { change: IngredientDictionaryChange };

// 自分の材料の一覧と、その書き換え。端末の控えをすぐに見せ、書き換えも、返事を待たずに見せる。
// 送るのは1つずつ（続けて押しても、前の変更のあとに届く）。断られたら、その変更だけを取り消す。
export function useEditableIngredientDictionary(
	store: IngredientDictionaryStore | null,
): EditableIngredientDictionary {
	const [loaded, setLoaded] = useState<{
		store: IngredientDictionaryStore;
		entries: readonly IngredientDictionaryEntry[];
	} | null>(null);
	const [pending, setPending] = useState<readonly Pending[]>([]);
	const [loadError, setLoadError] = useState<string | null>(null);
	const queue = useRef<Promise<unknown>>(Promise.resolve());

	useEffect(() => {
		setLoadError(null);
		setPending([]);

		if (!store) {
			return;
		}

		let isActive = true;
		let hasRemote = false;

		void store
			.loadCached()
			.catch(() => undefined)
			.then((entries) => {
				if (isActive && !hasRemote && entries) {
					setLoaded({ store, entries });
				}
			});

		// 書き換えは、最初の読み込みのあとに送る（古い一覧で上書きしない）。
		queue.current = store
			.loadRemote()
			.then((entries) => {
				hasRemote = true;

				if (isActive) {
					setLoaded({ store, entries });
				}
			})
			.catch((error) => {
				if (isActive) {
					setLoadError(describeError(error, "材料を読み込めませんでした"));
				}
			});

		return () => {
			isActive = false;
		};
	}, [store]);

	const run = useCallback(
		(change: IngredientDictionaryChange): Promise<string | null> => {
			if (!store) {
				return Promise.resolve("ログインしてください");
			}

			const item: Pending = { change };

			setPending((current) => [...current, item]);

			const result = queue.current.then(async () => {
				try {
					await store.send(change);

					// 送れたあとの読み直しに失敗しても、送った変更は残す。
					const entries = await store.loadRemote().catch(() => null);

					if (entries) {
						setLoadError(null);
					}

					setLoaded((current) =>
						current?.store !== store
							? current
							: {
									store,
									entries:
										entries ??
										applyIngredientDictionaryChange(current.entries, change),
								},
					);

					return null;
				} catch (error) {
					return describeError(
						error,
						"保存できませんでした。通信を確認してください",
					);
				} finally {
					setPending((current) => current.filter((other) => other !== item));
				}
			});

			queue.current = result;

			return result;
		},
		[store],
	);

	const reload = useCallback(() => {
		if (!store) {
			return;
		}

		queue.current = queue.current
			.then(() => store.loadRemote())
			.then((entries) => {
				setLoadError(null);
				setLoaded((current) =>
					current && current.store !== store ? current : { store, entries },
				);
			})
			// 読み直せなくても、いまの一覧を見せ続ける。
			.catch(() => {});
	}, [store]);

	const entries = useMemo(
		() =>
			loaded && loaded.store === store
				? pending.reduce<readonly IngredientDictionaryEntry[]>(
						(current, { change }) =>
							applyIngredientDictionaryChange(current, change),
						loaded.entries,
					)
				: null,
		[loaded, pending, store],
	);

	return { entries, loadError, run, reload };
}
