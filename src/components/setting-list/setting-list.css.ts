import { style } from "@vanilla-extract/css";

// 設定を「左に分類・右に内容」の2列で見せる幅。これより狭いと、アプリの左のナビを除いた幅に2列が収まらない。
export const wide = "(min-width: 1024px)";

export const group = style({ display: "grid", gap: 8, minWidth: 0 });

export const groupTitle = style({
	margin: 0,
	paddingInlineStart: 4,
	color: "var(--color-text-muted)",
	fontSize: "var(--font-size-sm)",
	fontWeight: "var(--font-weight-bold)",
});

export const row = style({
	boxSizing: "border-box",
	position: "relative",
	display: "flex",
	alignItems: "center",
	gap: 12,
	width: "100%",
	minHeight: 60,
	margin: 0,
	padding: "10px 16px",
	border: "none",
	// 角は、並びの最初と最後だけ、カードの角丸に合わせる（フォーカスの線を切らないよう、カード側では隠さない）。
	background: "none",
	color: "var(--color-text)",
	font: "inherit",
	textAlign: "start",
	textDecoration: "none",
	selectors: {
		"& + &": { borderTop: "1px solid var(--color-border)" },
		"&:first-child": {
			borderTopLeftRadius: "var(--radius-card)",
			borderTopRightRadius: "var(--radius-card)",
		},
		"&:last-child": {
			borderBottomLeftRadius: "var(--radius-card)",
			borderBottomRightRadius: "var(--radius-card)",
		},
		'&[data-tone="danger"]': { color: "var(--color-error)" },
		// 右の操作が大きい行。幅が足りなければ、操作を次の行に送る。
		"&[data-wrap]": { flexWrap: "wrap", rowGap: 10 },
	},
	"@media": {
		[wide]: { minHeight: 76, padding: "14px 20px" },
	},
});

export const pressable = style({
	cursor: "pointer",
	WebkitTapHighlightColor: "transparent",
	transition: "background-color var(--duration-fast) var(--ease-standard)",
	selectors: {
		"&:hover": { background: "var(--color-surface-muted)" },
		'&:is([aria-current="true"], [aria-pressed="true"])': {
			background: "var(--color-primary-soft)",
		},
		"&:focus-visible, &:has(select:focus-visible)": {
			outline: "3px solid var(--color-focus)",
			outlineOffset: -3,
		},
	},
});

export const icon = style({
	display: "grid",
	placeItems: "center",
	flex: "none",
	width: 36,
	height: 36,
	borderRadius: 12,
	background: "var(--color-primary-soft)",
	color: "var(--color-text)",
});

export const text = style({
	display: "grid",
	flex: 1,
	gap: 2,
	minWidth: 0,
	lineHeight: "var(--line-height-tight)",
	selectors: {
		[`${row}[data-wrap] &`]: { flex: "1 1 200px" },
	},
});

export const label = style({
	fontWeight: "var(--font-weight-semibold)",
	overflowWrap: "anywhere",
});

export const note = style({
	color: "var(--color-text-muted)",
	fontSize: "var(--font-size-sm)",
	overflowWrap: "anywhere",
});

export const value = style({
	flex: "none",
	color: "var(--color-text-muted)",
	fontSize: "var(--font-size-sm)",
});

export const chevron = style({
	display: "flex",
	flex: "none",
	marginInlineStart: -8,
	color: "var(--color-text-muted)",
});

export const placeholder = style({
	display: "inline-block",
	width: 44,
	height: 14,
	borderRadius: 7,
	background: "var(--color-border)",
	verticalAlign: "middle",
});

// 行の全体に重ねる、見えない選択欄（どこを押しても一覧が開く）。
export const overlaySelect = style({
	appearance: "none",
	position: "absolute",
	inset: 0,
	width: "100%",
	height: "100%",
	margin: 0,
	border: "none",
	opacity: 0,
	cursor: "pointer",
	selectors: { "&:disabled": { cursor: "default" } },
});

export const selectBox = style({ flex: "none", width: 160 });

export const sheetNote = style({
	margin: "0 0 12px",
	color: "var(--color-text-muted)",
	fontSize: "var(--font-size-sm)",
});

export const message = style({ padding: "4px 12px 12px" });
