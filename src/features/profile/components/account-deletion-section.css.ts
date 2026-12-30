import { style } from "@vanilla-extract/css";

export const sheet = style({ display: "grid", gap: 16 });

export const list = style({
	margin: 0,
	paddingLeft: 20,
	color: "var(--color-text-muted)",
	fontSize: "var(--font-size-sm)",
	lineHeight: "var(--line-height-relaxed)",
});
