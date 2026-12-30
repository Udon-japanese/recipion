import { useCallback, useEffect, useRef, useState } from "react";
import { useStorageItem } from "#/local-storage/use-storage-item";
import { householdSizeItem } from "../infrastructure/household-size-storage";

export type HouseholdSizeState = {
	// undefined は、まだ分からない（この端末に控えがなく、サーバーの返事を待っている）。
	value: number | null | undefined;
	isSaving: boolean;
	errorMessage: string | null;
	change: (next: number | null) => Promise<void>;
};

// うちの人数。端末の控えをすぐに返し、サーバーの値に合わせ直す。変えたときは、先に見た目を変えてから保存する。
export function useHouseholdSize({
	userId,
	load,
	save,
}: {
	userId: string;
	load: () => Promise<number | null>;
	save: (householdSize: number | null) => Promise<unknown>;
}): HouseholdSizeState {
	const [stored, setStored] = useStorageItem(householdSizeItem);
	const [isSaving, setIsSaving] = useState(false);
	const [errorMessage, setErrorMessage] = useState<string | null>(null);
	const value = stored?.userId === userId ? stored.householdSize : undefined;
	// 読んでいる間に変えたら、あとから届いた古い値で上書きしない。
	const changeCount = useRef(0);

	useEffect(() => {
		let isCancelled = false;
		const startedAt = changeCount.current;

		load()
			.then((householdSize) => {
				if (!isCancelled && changeCount.current === startedAt) {
					setStored({ userId, householdSize });
				}
			})
			.catch(() => {
				// 控えがあれば、それを見せ続ける。
				if (!isCancelled && householdSizeItem.read()?.userId !== userId) {
					setErrorMessage(
						"うちの人数を読み込めませんでした。通信を確認して、開き直してください",
					);
				}
			});

		return () => {
			isCancelled = true;
		};
	}, [userId, load, setStored]);

	const change = useCallback(
		async (next: number | null) => {
			if (value === undefined) {
				return;
			}

			changeCount.current += 1;
			setStored({ userId, householdSize: next });
			setErrorMessage(null);
			setIsSaving(true);

			try {
				await save(next);
			} catch {
				// 待っている間にログアウトしていたら、控えを作り直さない。
				if (householdSizeItem.read()?.userId === userId) {
					setStored({ userId, householdSize: value });
				}

				setErrorMessage(
					"保存できませんでした。通信を確認して、もう一度お試しください",
				);
			} finally {
				setIsSaving(false);
			}
		},
		[userId, value, save, setStored],
	);

	return { value, isSaving, errorMessage, change };
}
