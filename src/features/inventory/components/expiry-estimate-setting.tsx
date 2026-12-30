import {
	ChoiceSetting,
	type SettingChoice,
} from "#/components/setting-list/choice-setting";
import type { ExpiryEstimateLevel } from "../domain/estimate-lot-expiry";

export type ExpiryEstimateSettingProps = {
	level: ExpiryEstimateLevel;
	onChange: (level: ExpiryEstimateLevel) => void;
};

const options: readonly SettingChoice<ExpiryEstimateLevel>[] = [
	{
		value: "off",
		label: "入れない",
		detail: "期限は、自分で入れたときだけ付きます",
	},
	{
		value: "reliable",
		label: "確実なものだけ",
		detail: "野菜・冷凍・日持ちする保存食などに入れます",
	},
	{
		value: "all",
		label: "すべて",
		detail: "肉・魚など、傷みやすいものにも短めの目安を入れます",
	},
];

// 期限の目安の自動入力の設定（在庫に追加するとき・購入を確定するとき）。オフにしても、期限は、手で入れられる。
export function ExpiryEstimateSetting({
	level,
	onChange,
}: ExpiryEstimateSettingProps) {
	return (
		<ChoiceSetting
			icon="clock"
			label="期限の目安"
			name="expiry-estimate-level"
			description="在庫に入れるとき、期限の目安を自動で入れます。"
			options={options}
			value={level}
			onChange={onChange}
		/>
	);
}
