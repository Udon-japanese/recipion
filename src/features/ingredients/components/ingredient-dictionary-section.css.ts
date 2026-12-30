import { style } from "@vanilla-extract/css";

// 一覧の横に、選んだ材料の中身を並べる幅。これより狭いと、押したときにシートで開く。
export const sideBySide = "(min-width: 1200px)";

export const layout = style({
	display: "grid",
	gridTemplateColumns: "minmax(0, 1fr)",
	alignItems: "start",
	gap: 20,
	"@media": {
		[sideBySide]: {
			gridTemplateColumns: "minmax(0, 5fr) minmax(0, 7fr)",
		},
	},
});

export const listColumn = style({
	display: "grid",
	gridTemplateColumns: "minmax(0, 1fr)",
	gap: 12,
});

export const detail = style({
	boxSizing: "border-box",
	position: "sticky",
	top: 16,
	maxHeight: "calc(100dvh - 32px)",
	overflowY: "auto",
	borderRadius: "var(--radius-card)",
	background: "var(--color-surface)",
	boxShadow: "var(--shadow-sm)",
	padding: 20,
});

export const detailTitle = style({
	margin: "0 0 16px",
	fontSize: "var(--font-size-lg)",
	fontWeight: "var(--font-weight-bold)",
	overflowWrap: "anywhere",
});

export const nameLine = style({
	display: "flex",
	flexWrap: "wrap",
	alignItems: "center",
	gap: "4px 8px",
});

export const editor = style({
	display: "grid",
	gridTemplateColumns: "minmax(0, 1fr)",
	gap: 20,
});

export const nameForm = style({ display: "grid", gap: 8, margin: 0 });

export const nameRow = style({
	display: "grid",
	gridTemplateColumns: "minmax(0, 1fr) auto",
	alignItems: "center",
	gap: 8,
});

export const block = style({ display: "grid", gap: 8 });

export const blockTitle = style({
	margin: 0,
	fontSize: "var(--font-size-sm)",
	fontWeight: "var(--font-weight-semibold)",
});

export const aliasList = style({
	display: "flex",
	flexWrap: "wrap",
	gap: 8,
	margin: 0,
	padding: 0,
	listStyle: "none",
});

export const alias = style({
	display: "inline-flex",
	alignItems: "center",
	maxWidth: "100%",
	paddingInlineStart: 14,
	borderRadius: 999,
	background: "var(--color-surface-muted)",
	fontSize: "var(--font-size-sm)",
	overflowWrap: "anywhere",
});

export const countRow = style({
	display: "flex",
	alignItems: "center",
	justifyContent: "space-between",
	gap: 12,
	paddingBlock: 12,
	borderBlock: "1px solid var(--color-border)",
});

export const note = style({
	margin: 0,
	color: "var(--color-text-muted)",
	fontSize: "var(--font-size-sm)",
});

export const remove = style({ display: "grid", justifyItems: "start", gap: 4 });

export const removeButton = style({
	display: "inline-flex",
	alignItems: "center",
	gap: 6,
	minHeight: 44,
	margin: 0,
	padding: 0,
	border: "none",
	borderRadius: 8,
	background: "none",
	color: "var(--color-error)",
	font: "inherit",
	fontWeight: "var(--font-weight-semibold)",
	cursor: "pointer",
	selectors: {
		"&:hover:not(:disabled)": { textDecoration: "underline" },
		"&:focus-visible": {
			outline: "3px solid var(--color-focus)",
			outlineOffset: 2,
		},
		"&:disabled": {
			color: "var(--color-text-disabled)",
			cursor: "not-allowed",
		},
	},
});
