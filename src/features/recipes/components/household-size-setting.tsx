import { Note } from "#/components/note/note";
import {
	SelectSetting,
	SettingMessage,
} from "#/components/setting-list/setting-list";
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
		<>
			<SelectSetting
				icon="users"
				label="うちの人数"
				note="「◯人分」のレシピを、この人数の量で見せます。買い物メモに入れる量と「つくった」で引く量も同じです"
				valueLabel={
					value === undefined
						? undefined
						: value === null
							? "設定しない"
							: `${value}人`
				}
				value={value === undefined ? unknown : (value ?? notSet)}
				disabled={value === undefined || isSaving}
				onChange={(event) => {
					const raw = event.target.value;

					void change(raw === notSet ? null : Number(raw));
				}}
			>
				{value === undefined ? (
					<option value={unknown}>読み込んでいます…</option>
				) : null}
				<option value={notSet}>設定しない</option>
				{sizes.map((size) => (
					<option key={size} value={size}>
						{size}人
					</option>
				))}
			</SelectSetting>
			{errorMessage ? (
				<SettingMessage>
					<Note tone="error">{errorMessage}</Note>
				</SettingMessage>
			) : null}
		</>
	);
}
