import { style } from "@vanilla-extract/css";
import { wide } from "#/components/setting-list/setting-list.css";

export const page = style({
	display: "grid",
	gridTemplateColumns: "minmax(0, 1fr)",
	alignContent: "start",
	gap: 24,
	maxWidth: 560,
	marginInline: "auto",
	paddingBlock: 8,
	"@media": {
		[wide]: { maxWidth: "none", paddingBlock: 0 },
	},
});

export const layout = style({
	display: "grid",
	gridTemplateColumns: "176px minmax(0, 1fr)",
	alignItems: "start",
	gap: 32,
});

export const tabList = style({
	position: "sticky",
	top: 16,
	display: "flex",
	flexDirection: "column",
	gap: 4,
});

export const tab = style({
	boxSizing: "border-box",
	width: "100%",
	minHeight: 44,
	padding: "10px 14px",
	border: "none",
	borderRadius: 10,
	background: "none",
	color: "var(--color-text-muted)",
	font: "inherit",
	fontWeight: "var(--font-weight-semibold)",
	textAlign: "start",
	cursor: "pointer",
	selectors: {
		"&:hover": {
			background: "var(--color-surface-muted)",
			color: "var(--color-text)",
		},
		"&:focus-visible": {
			outline: "3px solid var(--color-focus)",
			outlineOffset: -3,
		},
		'&[aria-selected="true"]': {
			background: "var(--color-primary-soft)",
			color: "var(--color-text)",
			fontWeight: "var(--font-weight-extrabold)",
		},
	},
});

export const panel = style({
	display: "grid",
	gridTemplateColumns: "minmax(0, 1fr)",
	gap: 24,
	minWidth: 0,
});

export const title = style({
	margin: 0,
	fontSize: "var(--font-size-xl)",
	fontWeight: "var(--font-weight-extrabold)",
	lineHeight: "var(--line-height-tight)",
});

export const backRow = style({
	display: "flex",
	alignItems: "center",
	gap: 4,
	marginInlineStart: -12,
});

export const section = style({
	display: "grid",
	gap: 12,
});

export const sectionTitle = style({
	margin: 0,
	fontSize: "var(--font-size-lg)",
	fontWeight: "var(--font-weight-bold)",
});

export const sectionHead = style({
	display: "flex",
	flexWrap: "wrap",
	alignItems: "baseline",
	justifyContent: "space-between",
	gap: 8,
});

export const sectionNote = style({
	margin: 0,
	color: "var(--color-text-muted)",
	fontSize: "var(--font-size-sm)",
});
