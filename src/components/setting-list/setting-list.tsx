import { createLink } from "@tanstack/react-router";
import { type ComponentProps, type ReactNode, useId } from "react";
import { Card } from "../card/card";
import { SelectBox } from "../field/field";
import { Icon } from "../icon/icon";
import type { IconName } from "../icon/icon-definitions";
import { PickerSelect } from "../select/picker-select";
import { useMediaQuery } from "../use-media-query";
import * as styles from "./setting-list.css";

// 設定の行のまとまり（見出しと、白いカード）。
export function SettingGroup({
	title,
	children,
}: {
	title?: string;
	children: ReactNode;
}) {
	const titleId = useId();

	return (
		<section
			className={styles.group}
			aria-labelledby={title ? titleId : undefined}
		>
			{title ? (
				<h2 className={styles.groupTitle} id={titleId}>
					{title}
				</h2>
			) : null}
			<Card>{children}</Card>
		</section>
	);
}

type RowContentProps = {
	icon?: IconName;
	// アイコンの場所に置くもの（アバターなど）。
	leading?: ReactNode;
	label: ReactNode;
	labelId?: string;
	note?: ReactNode;
};

function RowContent({ icon, leading, label, labelId, note }: RowContentProps) {
	return (
		<>
			{icon ? (
				<span className={styles.icon}>
					<Icon name={icon} size={20} />
				</span>
			) : (
				leading
			)}
			<span className={styles.text}>
				<span className={styles.label} id={labelId}>
					{label}
				</span>
				{note ? <span className={styles.note}>{note}</span> : null}
			</span>
		</>
	);
}

function Chevron() {
	return (
		<span className={styles.chevron}>
			<Icon name="chevron-right" size={16} />
		</span>
	);
}

// いまの値。undefined は、まだ分からない（別の値に見えないよう、灰色の帯を出す）。
export function SettingValue({ children }: { children: ReactNode }) {
	return (
		<span className={styles.value}>
			{children === undefined ? (
				<span
					className={styles.placeholder}
					role="img"
					aria-label="読み込んでいます"
				/>
			) : (
				children
			)}
		</span>
	);
}

// 押せない行。右に操作（ボタン・切り替えなど）を置ける。
export function SettingRow({
	children,
	wrap = false,
	...content
}: RowContentProps & {
	children?: ReactNode;
	// 右の操作が大きいとき、幅が足りなければ、次の行に送る。
	wrap?: boolean;
}) {
	return (
		<div className={styles.row} data-wrap={wrap || undefined}>
			<RowContent {...content} />
			{children}
		</div>
	);
}

// 押すと、次の画面やシートが開く行。
export function SettingButton({
	icon,
	leading,
	label,
	note,
	value,
	hasValue = false,
	tone,
	...rest
}: RowContentProps & {
	value?: ReactNode;
	// 値を出す行か（value が undefined なら、読み込み中の印）。
	hasValue?: boolean;
	tone?: "danger";
} & Omit<ComponentProps<"button">, "className" | "style" | "value">) {
	return (
		<button
			type="button"
			{...rest}
			className={`${styles.row} ${styles.pressable}`}
			data-tone={tone}
		>
			<RowContent icon={icon} leading={leading} label={label} note={note} />
			{hasValue ? <SettingValue>{value}</SettingValue> : null}
			<Chevron />
		</button>
	);
}

// たくさんの中から1つを選ぶ設定。狭い画面は、行のどこを押しても一覧が開く。
export function SelectSetting({
	icon,
	label,
	note,
	valueLabel,
	...select
}: {
	icon: IconName;
	label: string;
	// 広い画面で、名前の下に出す説明。
	note: string;
	// 狭い画面で、行の右に出すいまの値（undefined は、まだ分からない）。
	valueLabel: string | undefined;
} & Omit<ComponentProps<"select">, "className" | "style">) {
	const isWide = useMediaQuery(styles.wide);

	if (isWide) {
		return (
			<SettingRow label={label} note={note}>
				<span className={styles.selectBox}>
					<SelectBox {...select} aria-label={label} />
				</span>
			</SettingRow>
		);
	}

	return (
		<div className={`${styles.row} ${styles.pressable}`}>
			<RowContent icon={icon} label={label} />
			<SettingValue>{valueLabel}</SettingValue>
			<Chevron />
			<PickerSelect
				{...select}
				className={styles.overlaySelect}
				aria-label={label}
			/>
		</div>
	);
}

// カードの中に出す、行についての知らせ（保存の失敗など）。
export function SettingMessage({ children }: { children: ReactNode }) {
	return <div className={styles.message}>{children}</div>;
}

function SettingAnchor({
	icon,
	leading,
	label,
	note,
	...rest
}: RowContentProps & Omit<ComponentProps<"a">, "className" | "style">) {
	return (
		<a {...rest} className={`${styles.row} ${styles.pressable}`}>
			<RowContent icon={icon} leading={leading} label={label} note={note} />
			<Chevron />
		</a>
	);
}

// 押すと、別の画面へ移る行。
export const SettingLink = createLink(SettingAnchor);
