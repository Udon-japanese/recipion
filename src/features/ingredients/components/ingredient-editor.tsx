import { type ReactNode, useId, useState } from "react";
import { Button } from "#/components/button/button";
import { TextInput } from "#/components/field/field";
import { Icon } from "#/components/icon/icon";
import { IconButton } from "#/components/icon-button/icon-button";
import { Note } from "#/components/note/note";
import { dismissToast, showToast } from "#/components/toast/toast-store";
import { Toggle } from "#/components/toggle/toggle";
import {
	describeIngredientNameProblem,
	findAliasProblem,
	findIngredientNameProblem,
	type IngredientDictionary,
	type IngredientDictionaryEntry,
	type IngredientNameProblem,
	listUserAliases,
} from "../domain/ingredient-dictionary";
import type { EditableIngredientDictionary } from "../hooks/use-editable-ingredient-dictionary";
import * as styles from "./ingredient-dictionary-section.css";

type IngredientEditorProps = {
	entry: IngredientDictionaryEntry;
	dictionary: IngredientDictionary;
	run: EditableIngredientDictionary["run"];
	// 消せなかったときの文。
	removeError: string | null;
	// 消す前の確認を開く。
	onRemove: () => void;
};

// 1つの材料の中身：名前・呼び名・在庫で数えるか・消す。書き換えは、返事を待たずに見た目に出る。
export function IngredientEditor({
	entry,
	dictionary,
	run,
	removeError,
	onRemove,
}: IngredientEditorProps) {
	const ingredientId = entry.id;
	const aliases = listUserAliases(entry);
	const [error, setError] = useState<string | null>(null);

	async function removeAlias(alias: string) {
		setError(null);

		const toastId = showToast({
			message: `呼び名「${alias}」を消しました`,
			action: {
				label: "元に戻す",
				onClick: () => {
					void run({ kind: "add-alias", ingredientId, alias }).then(
						(failure) => {
							// 画面を閉じたあとでも押せるので、失敗もお知らせで伝える。
							if (failure) {
								showToast({
									message: failure,
									tone: "dark",
									icon: "alert-triangle",
								});
							}
						},
					);
				},
			},
		});
		const failure = await run({ kind: "remove-alias", ingredientId, alias });

		if (failure) {
			dismissToast(toastId);
			setError(failure);
		}
	}

	return (
		<div className={styles.editor}>
			<NameForm
				label="名前"
				initialValue={entry.name}
				buttonLabel="保存"
				findProblem={(value) =>
					findIngredientNameProblem(dictionary, value, entry, {
						allowOwnName: true,
					})
				}
				submit={(name) => run({ kind: "rename", ingredientId, name })}
			/>

			<div className={styles.block}>
				<p className={styles.blockTitle}>同じ材料として扱う呼び名</p>
				{aliases.length > 0 ? (
					<ul className={styles.aliasList} aria-label={`${entry.name}の呼び名`}>
						{aliases.map((alias) => (
							<li className={styles.alias} key={alias}>
								{alias}
								<IconButton
									icon="close"
									tone="plain"
									label={`呼び名「${alias}」を消す`}
									onClick={() => void removeAlias(alias)}
								/>
							</li>
						))}
					</ul>
				) : null}
				<NameForm
					label="呼び名を足す"
					hideLabel
					initialValue=""
					buttonLabel="足す"
					findProblem={(value) => findAliasProblem(dictionary, entry, value)}
					submit={(alias) => run({ kind: "add-alias", ingredientId, alias })}
				/>
			</div>

			<div className={styles.countRow}>
				<div className={styles.block}>
					<p className={styles.blockTitle}>在庫で数える</p>
					<p className={styles.note}>
						{entry.hasInventory
							? "在庫にあるため、オフにできません"
							: "オフにすると、買い物メモの候補に出さず「つくった」でも引きません"}
					</p>
				</div>
				<Toggle
					label={`${entry.name}を在庫で数える`}
					checked={!entry.unmanaged}
					disabled={entry.hasInventory}
					onChange={(checked) => {
						setError(null);
						void run({
							kind: "set-unmanaged",
							ingredientId,
							unmanaged: !checked,
						}).then(setError);
					}}
				/>
			</div>

			{error ? <Note tone="error">{error}</Note> : null}

			<div className={styles.remove}>
				<button
					className={styles.removeButton}
					type="button"
					disabled={entry.hasInventory}
					aria-haspopup="dialog"
					onClick={onRemove}
				>
					<Icon name="trash" size={20} />
					この材料を消す
				</button>
				{entry.hasInventory ? (
					<p className={styles.note}>
						在庫にあるため消せません。先に在庫から消してください
					</p>
				) : null}
			</div>
			{removeError ? <Note tone="error">{removeError}</Note> : null}
		</div>
	);
}

// 名前の入力と、書き換えたときだけ出るボタン。押すと、返事を待たずに見た目に出る。
function NameForm({
	label,
	hideLabel = false,
	initialValue,
	buttonLabel,
	findProblem,
	submit,
}: {
	label: string;
	hideLabel?: boolean;
	// いまの値（足すときは空）。
	initialValue: string;
	buttonLabel: string;
	findProblem: (value: string) => IngredientNameProblem | null;
	// 送る（失敗したら、その文）。
	submit: (value: string) => Promise<string | null>;
}): ReactNode {
	const inputId = useId();
	const [value, setValue] = useState(initialValue);
	const [message, setMessage] = useState<string | null>(null);
	const isChanged = value.trim() !== "" && value.trim() !== initialValue;

	async function handleSubmit() {
		if (!isChanged) {
			return;
		}

		const problem = findProblem(value);

		if (problem) {
			setMessage(describeIngredientNameProblem(problem));

			return;
		}

		const sent = value.trim();

		setMessage(null);
		setValue(initialValue === "" ? "" : sent);

		const failure = await submit(sent);

		if (failure) {
			setMessage(failure);
			// 待つ間に次を打ち始めていたら、それを消さない。
			setValue((current) => (current === "" ? sent : current));
		}
	}

	return (
		<form
			className={styles.nameForm}
			onSubmit={(event) => {
				event.preventDefault();
				void handleSubmit();
			}}
		>
			{hideLabel ? null : (
				<label className={styles.blockTitle} htmlFor={inputId}>
					{label}
				</label>
			)}
			<div className={styles.nameRow}>
				<TextInput
					id={inputId}
					aria-label={hideLabel ? label : undefined}
					placeholder={hideLabel ? label : undefined}
					autoComplete="off"
					value={value}
					onChange={(event) => {
						setValue(event.target.value);
						setMessage(null);
					}}
				/>
				{isChanged ? (
					<Button type="submit" variant="secondary">
						{buttonLabel}
					</Button>
				) : null}
			</div>
			{message ? <Note tone="error">{message}</Note> : null}
		</form>
	);
}
