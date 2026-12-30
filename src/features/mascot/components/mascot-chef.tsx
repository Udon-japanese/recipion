import { useId } from "react";
import { DishArtLayers } from "#/features/dish-art/components/dish-art";
import * as styles from "./mascot-scene.css";

const BODY =
	"M0 329.7A282 329.7 0 0 1 282 0A318 329.7 0 0 1 600 329.7A228 238.7 0 0 1 372 568.4H228A228 238.7 0 0 1 0 329.7Z";
const INK = "var(--color-text)";
const SKIN = "var(--color-mascot)";

// 料理の部品を、中心 (x, y)・大きさ size で置く。
function Part({
	id,
	x,
	y,
	size,
	rotate,
}: {
	id: string;
	x: number;
	y: number;
	size: number;
	rotate: number;
}) {
	return (
		<g
			transform={`translate(${x} ${y}) rotate(${rotate}) scale(${size / 100}) translate(-50 -50)`}
		>
			<DishArtLayers placements={[{ partId: id, x: 50, y: 50 }]} />
		</g>
	);
}

// コック帽をかぶり、フォークとスプーンを持って、斜め前に飛び出すれしぽよ（紹介動画の決めの場面と同じ形）。
export function MascotChef() {
	const clipId = useId();

	return (
		<svg
			viewBox="-250 -340 1060 1000"
			width="100%"
			height="100%"
			aria-hidden="true"
		>
			<g transform="rotate(-11 300 455)">
				<Part id="spoon" x={698} y={184} size={560} rotate={-40} />
				<clipPath id={clipId}>
					<path d={BODY} />
				</clipPath>
				<path d={BODY} fill={SKIN} />
				<path
					d={`${BODY}M-900 -900H1500V1500H-900Z`}
					transform="translate(-34 -26)"
					clipPath={`url(#${clipId})`}
					fill={INK}
					fillRule="evenodd"
					opacity="0.07"
				/>
				<rect x="90" y="176" width="63" height="148" rx="32" fill={INK} />
				<rect x="258" y="170" width="81" height="160" rx="40" fill={INK} />
				<g className={styles.chefHat} transform="rotate(-4 266 46)">
					<rect x="193" y="-110" width="146" height="94" fill="#fff" />
					<Part id="chef-hat" x={266} y={-58} size={520} rotate={0} />
				</g>
				<Part id="fork" x={-17} y={272} size={560} rotate={-101} />
				<ellipse cx="12" cy="421" rx="62" ry="56" fill={SKIN} />
				<ellipse cx="600" cy="330" rx="62" ry="56" fill={SKIN} />
			</g>
		</svg>
	);
}
