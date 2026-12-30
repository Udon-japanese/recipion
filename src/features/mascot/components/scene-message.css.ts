import { style } from "@vanilla-extract/css";

export const root = style({
	display: "flex",
	flexDirection: "column",
	alignItems: "center",
	paddingBlock: 48,
	textAlign: "center",
});

// 枠（app-shell.css.ts の content）の高さいっぱいに広げて、真ん中に置く。
export const fullPage = style([
	root,
	{
		boxSizing: "border-box",
		justifyContent: "center",
		minHeight: "100%",
		paddingBlock: 24,
	},
]);

export const title = style({
	margin: "24px 0 0",
	fontSize: "var(--font-size-xl)",
	fontWeight: "var(--font-weight-extrabold)",
	lineHeight: "var(--line-height-tight)",
	// 探した言葉が長いときも、はみ出さない。
	overflowWrap: "anywhere",
	textWrap: "balance",
	wordBreak: "auto-phrase",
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
