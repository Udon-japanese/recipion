import { style } from "@vanilla-extract/css";
import { wide } from "#/components/setting-list/setting-list.css";

export const columns = style({
	display: "grid",
	gridTemplateColumns: "minmax(0, 1fr)",
	alignItems: "stretch",
	gap: 24,
	"@media": {
		[wide]: { gridTemplateColumns: "repeat(2, minmax(0, 1fr))", gap: 20 },
	},
});

export const column = style({
	display: "grid",
	gridTemplateColumns: "minmax(0, 1fr)",
	gridTemplateRows: "auto 1fr",
	gap: 8,
	minWidth: 0,
});

export const columnTitle = style({
	margin: 0,
	paddingInlineStart: 4,
	color: "var(--color-text-muted)",
	fontSize: "var(--font-size-sm)",
	fontWeight: "var(--font-weight-bold)",
});

export const restoreCard = style({
	boxSizing: "border-box",
	display: "grid",
	alignContent: "center",
	justifyItems: "center",
	gap: 12,
	height: "100%",
	padding: 20,
	border: "2px solid transparent",
	borderRadius: "var(--radius-card)",
	background: "var(--color-surface)",
	boxShadow: "var(--shadow-sm)",
	textAlign: "center",
	selectors: {
		"&[data-droppable]": {
			borderStyle: "dashed",
			borderColor: "var(--color-border)",
		},
		"&[data-dragging]": {
			borderColor: "var(--color-control-border)",
			background: "var(--color-primary-soft)",
		},
	},
});

export const text = style({
	margin: 0,
	color: "var(--color-text-muted)",
	fontSize: "var(--font-size-sm)",
	lineHeight: "var(--line-height-normal)",
});

// ファイルの選択は、見た目のボタンから開く（入力欄そのものは見せない）。
export const fileInput = style({
	position: "absolute",
	width: 1,
	height: 1,
	overflow: "hidden",
	clipPath: "inset(50%)",
	whiteSpace: "nowrap",
});

export const sheetBody = style({ display: "grid", gap: 12 });

export const sheetText = style({ margin: 0 });

export const option = style({
	display: "grid",
	gridTemplateColumns: "auto minmax(0, 1fr)",
	alignItems: "center",
	gap: 4,
	cursor: "pointer",
	selectors: {
		"&:has(:disabled)": {
			color: "var(--color-text-disabled)",
			cursor: "not-allowed",
		},
	},
});

export const optionText = style({
	display: "grid",
	gap: 2,
	lineHeight: "var(--line-height-tight)",
	overflowWrap: "anywhere",
});

export const optionNote = style({
	color: "var(--color-text-muted)",
	fontSize: "var(--font-size-sm)",
	selectors: { "&[data-tone='danger']": { color: "var(--color-error)" } },
});
