import { useState } from "react";
import { Button } from "#/components/button/button";
import { useButtonAction } from "#/components/button/use-button-action";
import { CornerSheet } from "#/components/corner-sheet/corner-sheet";
import { SearchInput } from "#/components/field/field";
import { Note } from "#/components/note/note";
import {
	SettingButton,
	SettingGroup,
	SettingRow,
	SettingValue,
} from "#/components/setting-list/setting-list";
import { Tag } from "#/components/tag/tag";
import { showToast } from "#/components/toast/toast-store";
import { useMediaQuery } from "#/components/use-media-query";
import { foldIngredientSearchText } from "../domain/ingredient-catalog";
import {
	createIngredientDictionary,
	describeIngredientNameProblem,
	findIngredientNameProblem,
	type IngredientDictionaryEntry,
	listUserAliases,
} from "../domain/ingredient-dictionary";
import type { EditableIngredientDictionary } from "../hooks/use-editable-ingredient-dictionary";
import * as styles from "./ingredient-dictionary-section.css";
import { IngredientEditor } from "./ingredient-editor";

// 設定の「材料と呼び名」：自分の材料（在庫に登録したもの・ここで足したもの）と、その呼び名。
// 呼び名を足すと、レシピ・在庫・買い物メモで、同じ材料として扱う（本文やメモの文字は変えない）。
export function IngredientDictionarySection({
	entries,
	loadError,
	run,
}: Pick<EditableIngredientDictionary, "entries" | "loadError" | "run">) {
	const isSideBySide = useMediaQuery(styles.sideBySide);
	const [query, setQuery] = useState("");
	const [selectedId, setSelectedId] = useState<string | null>(null);
	const [isRemoving, setIsRemoving] = useState(false);
	const [removeError, setRemoveError] = useState<{
		id: string;
		message: string;
	} | null>(null);

	const dictionary = createIngredientDictionary(entries ?? []);
	const folded = foldIngredientSearchText(query);
	const shown = (entries ?? []).filter(
		(entry) =>
			folded === "" ||
			[entry.name, ...entry.aliases].some((name) =>
				foldIngredientSearchText(name).includes(folded),
			),
	);
	const chosen = entries?.find((entry) => entry.id === selectedId);
	// 並べて見せる幅では、選ぶ前も、最初の材料の中身を見せる。
	const selected = chosen ?? (isSideBySide ? shown[0] : undefined);

	function select(id: string | null) {
		setSelectedId(id);
		setRemoveError(null);
	}

	// 消した材料は、返事を待たずに一覧から外れる。待つ間に別の材料の確認に見えないよう、先に閉じる。
	async function remove(entry: IngredientDictionaryEntry) {
		setIsRemoving(false);

		const failure = await run({ kind: "remove", ingredientId: entry.id });

		if (failure) {
			setRemoveError({ id: entry.id, message: failure });
			setSelectedId(entry.id);

			return;
		}

		setSelectedId((current) => (current === entry.id ? null : current));
		showToast({ message: `「${entry.name}」を消しました` });
	}

	const editor = selected ? (
		<IngredientEditor
			key={selected.id}
			entry={selected}
			dictionary={dictionary}
			run={run}
			removeError={removeError?.id === selected.id ? removeError.message : null}
			onRemove={() => {
				setSelectedId(selected.id);
				setRemoveError(null);
				setIsRemoving(true);
			}}
		/>
	) : null;

	return (
		<div className={styles.layout}>
			<div className={styles.listColumn}>
				<SearchInput
					aria-label="材料を探す・足す"
					placeholder="材料を探す・足す"
					autoComplete="off"
					value={query}
					onChange={(event) => setQuery(event.target.value)}
				/>
				{loadError ? <Note tone="error">{loadError}</Note> : null}

				{entries === null ? (
					loadError ? null : (
						<SettingGroup>
							{["1", "2", "3"].map((key) => (
								<SettingRow
									key={key}
									label={<SettingValue>{undefined}</SettingValue>}
								/>
							))}
						</SettingGroup>
					)
				) : (
					<>
						<AddRow
							key={query}
							name={query.trim()}
							dictionary={dictionary}
							run={run}
							onAdded={(added) =>
								// 待つ間に次を打ち始めていたら、それを消さない。
								setQuery((current) => (current.trim() === added ? "" : current))
							}
						/>
						{shown.length > 0 ? (
							<SettingGroup>
								{shown.map((entry) => (
									<IngredientRow
										key={entry.id}
										entry={entry}
										isSelected={isSideBySide && entry.id === selected?.id}
										opensSheet={!isSideBySide}
										onClick={() => select(entry.id)}
									/>
								))}
							</SettingGroup>
						) : query.trim() === "" ? (
							<p className={styles.note}>
								まだ材料はありません。上の欄に名前を入れると足せます。在庫に入れた材料も、ここに並びます。
							</p>
						) : null}
					</>
				)}
			</div>

			{isSideBySide ? (
				selected ? (
					<section className={styles.detail} aria-label={selected.name}>
						<h2 className={styles.detailTitle}>{selected.name}</h2>
						{editor}
					</section>
				) : null
			) : (
				<CornerSheet
					open={selected !== undefined && !isRemoving}
					title={selected?.name ?? ""}
					actions="inline"
					onDismiss={() => select(null)}
					right={{
						label: "閉じる",
						icon: "check",
						onClick: () => select(null),
					}}
				>
					{editor}
				</CornerSheet>
			)}

			<CornerSheet
				open={selected !== undefined && isRemoving}
				role="alertdialog"
				title={`${selected?.name ?? ""}を消しますか`}
				onDismiss={() => setIsRemoving(false)}
				left={{
					label: "やめる",
					icon: "close",
					onClick: () => setIsRemoving(false),
				}}
				right={{
					label: "消す",
					icon: "trash",
					danger: true,
					onClick: () => {
						if (selected) {
							void remove(selected);
						}
					},
				}}
			>
				<p className={styles.note}>
					この材料と呼び名を消します。レシピや買い物メモの文字は変わりません。
				</p>
			</CornerSheet>
		</div>
	);
}

function IngredientRow({
	entry,
	isSelected,
	opensSheet,
	onClick,
}: {
	entry: IngredientDictionaryEntry;
	isSelected: boolean;
	opensSheet: boolean;
	onClick: () => void;
}) {
	const aliases = listUserAliases(entry);

	return (
		<SettingButton
			label={
				<span className={styles.nameLine}>
					{entry.name}
					{entry.hasInventory ? <Tag>在庫あり</Tag> : null}
					{entry.unmanaged ? <Tag>在庫で数えない</Tag> : null}
				</span>
			}
			note={aliases.length > 0 ? aliases.join("・") : "呼び名はまだありません"}
			aria-pressed={opensSheet ? undefined : isSelected}
			aria-haspopup={opensSheet ? "dialog" : undefined}
			onClick={onClick}
		/>
	);
}

// 探した名前の材料がなければ、その名前で足せる。
function AddRow({
	name,
	dictionary,
	run,
	onAdded,
}: {
	name: string;
	dictionary: ReturnType<typeof createIngredientDictionary>;
	run: EditableIngredientDictionary["run"];
	onAdded: (name: string) => void;
}) {
	const action = useButtonAction();
	const [failure, setFailure] = useState<string | null>(null);
	const problem = findIngredientNameProblem(dictionary, name);

	// もうある名前は、下の一覧に出る。
	if (name === "" || problem?.kind === "taken") {
		return null;
	}

	if (problem) {
		return <Note tone="warn">{describeIngredientNameProblem(problem)}</Note>;
	}

	return (
		<>
			<Button
				variant="secondary"
				fullWidth
				status={action.status}
				onClick={() =>
					void action.run(async () => {
						const message = await run({ kind: "create", name });

						setFailure(message);

						if (message) {
							return false;
						}

						showToast({ message: `「${name}」を足しました` });
						onAdded(name);
					})
				}
			>
				「{name}」を新しい材料として足す
			</Button>
			{failure ? <Note tone="error">{failure}</Note> : null}
		</>
	);
}
