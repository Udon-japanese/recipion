import { type RefObject, useCallback, useEffect, useRef } from "react";
import { animateMascot, type MascotAnimationOptions } from "./animate-mascot";

// 返す関数は、tap のときに、跳ねさせる（それ以外では、何もしない）。
export function useMascotPhysics(
	ref: RefObject<HTMLElement | null>,
	{ motion, scale, roam }: MascotAnimationOptions,
): () => void {
	const hopRef = useRef<() => void>(() => {});

	useEffect(() => {
		if (!ref.current) {
			return;
		}

		const { hop, stop } = animateMascot(ref.current, { motion, scale, roam });
		hopRef.current = hop;

		return () => {
			stop();
			hopRef.current = () => {};
		};
	}, [ref, motion, scale, roam]);

	return useCallback(() => hopRef.current(), []);
}
