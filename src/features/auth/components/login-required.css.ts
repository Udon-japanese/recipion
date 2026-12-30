import { style } from "@vanilla-extract/css";

export const root = style({
	display: "flex",
	flexDirection: "column",
	alignItems: "center",
	justifyContent: "center",
	minHeight: "60dvh",
	paddingBlock: 24,
	textAlign: "center",
});

export const title = style({
	margin: "24px 0 0",
	fontSize: "var(--font-size-xl)",
	fontWeight: "var(--font-weight-extrabold)",
});

export const description = style({
	maxWidth: 280,
	margin: "8px 0 0",
	color: "var(--color-text-muted)",
	fontSize: "var(--font-size-sm)",
	lineHeight: "var(--line-height-relaxed)",
	textWrap: "balance",
	// 対応するブラウザでは、文節で折り返す。
	wordBreak: "auto-phrase",
});

export const action = style({
	width: "100%",
	maxWidth: 280,
	marginTop: 24,
});

export const note = style({
	margin: "12px 0 0",
	color: "var(--color-text-muted)",
	fontSize: "var(--font-size-xs)",
});
