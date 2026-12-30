import { useState } from "react";
import { CornerSheet } from "../corner-sheet/corner-sheet";
import type { IconName } from "../icon/icon-definitions";
import { RadioList } from "../radio-list/radio-list";
import { SegmentedControl } from "../segmented-control/segmented-control";
import { useMediaQuery } from "../use-media-query";
import { SettingButton, SettingRow } from "./setting-list";
import * as styles from "./setting-list.css";

export type SettingChoice<Value extends string> = {
	value: Value;
	label: string;
	// 選ぶとどうなるか。
	detail: string;
};

type ChoiceSettingProps<Value extends string> = {
	icon: IconName;
	label: string;
	name: string;
	// いつ効く設定か（シートで、選択肢の前に出す）。
	description: string;
	options: readonly SettingChoice<Value>[];
	value: Value;
	onChange: (value: Value) => void;
};

// 2〜3つから1つを選ぶ設定。広い画面は、その場で切り替える。狭い画面は、行を押すとシートで選ぶ。
export function ChoiceSetting<Value extends string>({
	icon,
	label,
	name,
	description,
	options,
	value,
	onChange,
}: ChoiceSettingProps<Value>) {
	const [isOpen, setIsOpen] = useState(false);
	const isWide = useMediaQuery(styles.wide);
	const selected = options.find((option) => option.value === value);

	if (isWide) {
		return (
			<SettingRow label={label} note={selected?.detail} wrap>
				<SegmentedControl
					fit
					label={label}
					options={options}
					value={value}
					onChange={onChange}
				/>
			</SettingRow>
		);
	}

	return (
		<>
			<SettingButton
				icon={icon}
				label={label}
				value={selected?.label}
				hasValue
				aria-haspopup="dialog"
				onClick={() => setIsOpen(true)}
			/>
			<CornerSheet
				open={isOpen}
				title={label}
				onDismiss={() => setIsOpen(false)}
				right={{
					label: "閉じる",
					icon: "check",
					onClick: () => setIsOpen(false),
				}}
			>
				<p className={styles.sheetNote}>{description}</p>
				<RadioList
					legend={label}
					hideLegend
					name={name}
					options={options}
					value={value}
					onChange={onChange}
					onPick={() => setIsOpen(false)}
				/>
			</CornerSheet>
		</>
	);
}
