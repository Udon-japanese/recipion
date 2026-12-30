import {
	ChoiceSetting,
	type SettingChoice,
} from "#/components/setting-list/choice-setting";
import type { StandInMode } from "../domain/find-stand-ins";

export type StandInModeSettingProps = {
	mode: StandInMode;
	onChange: (mode: StandInMode) => void;
};

const options: readonly SettingChoice<StandInMode>[] = [
	{
		value: "auto",
		label: "自動",
		detail:
			"生の野菜が足りないとき、自動で使います（みじん切りなど、切り方が決まっているものは毎回選びます）",
	},
	{
		value: "ask",
		label: "毎回選ぶ",
		detail: "生の野菜が足りないとき、使うかどうかを毎回選びます",
	},
	{
		value: "off",
		label: "使わない",
		detail: "生の野菜が足りなくても、冷凍野菜は使いません",
	},
];

// 買い物メモに入れるときと、「作った」で在庫から引くときに、生の野菜の在庫が足りなければ、冷凍野菜で足りるかを見るか。
// 冷凍野菜だけで必要な量を満たすときだけ、代わりにする（知らせる）。
export function StandInModeSetting({
	mode,
	onChange,
}: StandInModeSettingProps) {
	return (
		<ChoiceSetting
			icon="swap"
			label="冷凍野菜で代用"
			name="stand-in-mode"
			description="生の野菜の代わりに、在庫の冷凍野菜を使うかどうかです。"
			options={options}
			value={mode}
			onChange={onChange}
		/>
	);
}
