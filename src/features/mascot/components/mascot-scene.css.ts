import { style } from "@vanilla-extract/css";

export const root = style({
	position: "relative",
	display: "block",
	flex: "none",
});

export const layer = style({
	position: "absolute",
	inset: 0,
	width: "100%",
	height: "100%",
	overflow: "visible",
});

export const mascot = style({
	position: "absolute",
	display: "grid",
});

// 前の入れ物を押しても、れしぽよが跳ねるよう、押す操作は、うしろへ通す。
export const front = style([layer, { pointerEvents: "none" }]);

// 白い帽子が、明るい背景になじまないようにする。
export const chefHat = style({
	filter: "drop-shadow(0 0 14px rgba(41, 39, 32, 0.3))",
});
