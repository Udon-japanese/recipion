import { Field, SelectBox } from "#/components/field/field";
import { Note } from "#/components/note/note";
import { maxHouseholdSize, minHouseholdSize } from "../domain/household-size";
import type { HouseholdSizeState } from "../hooks/use-household-size";

const notSet = "none";
const unknown = "unknown";

const sizes = Array.from(
	{ length: maxHouseholdSize - minHouseholdSize + 1 },
	(_, index) => minHouseholdSize + index,
);

// うちの人数。「人分」のレシピを、最初からこの人数の量で見せる（買い物メモへ・つくった にも使う）。
// 選んだら、すぐに保存する（失敗したら、元の値に戻して知らせる）。
export function HouseholdSizeSetting({
	value,
	isSaving,
	errorMessage,
	change,
}: HouseholdSizeState) {
	return (
		<Field
			label="うちの人数"
			hint="「◯人分」のレシピを、最初からこの人数の量で見せます（買い物メモへ・つくった も、この量で数えます）。"
		>
			{(control) => (
				<>
					<SelectBox
						{...control}
						value={
							value === undefined ? unknown : value === null ? notSet : value
						}
						disabled={value === undefined || isSaving}
						onChange={(event) => {
							const raw = event.target.value;

							void change(raw === notSet ? null : Number(raw));
						}}
					>
						{value === undefined ? (
							<option value={unknown}>読み込んでいます…</option>
						) : null}
						<option value={notSet}>設定しない（レシピの量のまま）</option>
						{sizes.map((size) => (
							<option key={size} value={String(size)}>
								{size}人
							</option>
						))}
					</SelectBox>
					{errorMessage ? <Note tone="error">{errorMessage}</Note> : null}
				</>
			)}
		</Field>
	);
}
