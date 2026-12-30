import {
	ChoiceSetting,
	type SettingChoice,
} from "#/components/setting-list/choice-setting";
import type { LotRounding } from "../domain/lot-unit-decrease";

export type LotRoundingSettingProps = {
	rounding: LotRounding;
	onChange: (rounding: LotRounding) => void;
};

const options: readonly SettingChoice<LotRounding>[] = [
	{
		value: "up",
		label: "切り上げ",
		detail:
			"うどん200gを、1個＝110gの在庫から2個引きます（枚・本で数えるものは切り上げません）",
	},
	{
		value: "exact",
		label: "ぴったり",
		detail: "うどん200gを、1個＝110gの在庫から1.8個引きます",
	},
];

// 「つくった」で在庫から引くとき、ロットの換算（1個＝110g など）で量った端数を、どう引くか。
export function LotRoundingSetting({
	rounding,
	onChange,
}: LotRoundingSettingProps) {
	return (
		<ChoiceSetting
			icon="ruler"
			label="在庫を引くときの端数"
			name="lot-rounding"
			description="「つくった」を押したとき、買った単位に換算して出た端数の引き方です。"
			options={options}
			value={rounding}
			onChange={onChange}
		/>
	);
}
