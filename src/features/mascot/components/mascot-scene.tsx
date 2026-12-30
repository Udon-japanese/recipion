import type { ReactNode } from "react";
import { Mascot } from "#/components/mascot/mascot";
import {
	MASCOT_BASE_WIDTH,
	MASCOT_STAGE_SIZE,
} from "#/components/mascot/mascot-physics";
import { avatarPresets } from "#/features/avatar/domain/avatar-presets";
import { DishArtLayers } from "#/features/dish-art/components/dish-art";
import type { MascotSceneId } from "../domain/mascot-scene-id";
import { MascotChef } from "./mascot-chef";
import * as styles from "./mascot-scene.css";

type Scene = {
	width: number;
	height: number;
	// 足もとの中央の位置と、体の幅（場面の座標）。
	mascot: { x: number; y: number; width: number };
	back?: ReactNode;
	front?: ReactNode;
};

function Food({
	x,
	y,
	size,
	rotate = 0,
	...art
}: {
	x: number;
	y: number;
	size: number;
	rotate?: number;
} & ({ partId: string } | { presetId: string })) {
	const placements =
		"partId" in art
			? [{ partId: art.partId, x: 50, y: 50 }]
			: (avatarPresets.find((preset) => preset.id === art.presetId)
					?.placements ?? []);

	return (
		<g
			transform={`translate(${x} ${y}) rotate(${rotate}) scale(${size / 100}) translate(-50 -50)`}
		>
			<DishArtLayers placements={placements} />
		</g>
	);
}

function OpenFridge() {
	return (
		<>
			<rect x="16" y="32" width="88" height="106" rx="15" fill="#8fcdf5" />
			<rect x="24" y="40" width="72" height="90" rx="9" fill="#e4f4ff" />
			<path d="M24 85H96" stroke="#8fcdf5" strokeWidth="4" />
		</>
	);
}

// れしぽよの形は、どの場面でも同じ（共通の Mascot）。まわりの物だけを変える。
const scenes: Record<Exclude<MascotSceneId, "chef">, Scene> = {
	bag: {
		width: 86,
		height: 78,
		mascot: { x: 32, y: 52, width: 46 },
		back: <Food partId="carrot" x={61} y={24} size={50} rotate={42} />,
		front: (
			<>
				<path d="M12 38H68V66Q68 76 58 76H22Q12 76 12 66Z" fill="#e9bd84" />
				<rect x="10" y="35" width="60" height="9" rx="3" fill="#f6d6a6" />
			</>
		),
	},
	"spilled-bag": {
		width: 136,
		height: 72,
		mascot: { x: 82, y: 68, width: 54 },
		front: (
			<>
				<path d="M46 32H18Q6 32 6 42V60Q6 70 18 70H46Z" fill="#e9bd84" />
				<ellipse cx="46" cy="51" rx="9" ry="20" fill="#f6d6a6" />
				<ellipse cx="47" cy="51" rx="5.5" ry="15" fill="#b98a52" />
				<Food partId="carrot" x={61} y={62} size={38} rotate={135} />
				<Food presetId="tomato" x={96} y={59} size={25} />
				<Food presetId="egg" x={121} y={59} size={25} rotate={24} />
			</>
		),
	},
	fridge: {
		width: 86,
		height: 78,
		mascot: { x: 40, y: 45, width: 46 },
		front: (
			<>
				<rect x="12" y="30" width="56" height="48" rx="10" fill="#8fcdf5" />
				<path d="M12 54H68" stroke="#fff" strokeWidth="3" />
				<rect x="19" y="37" width="4.5" height="11" rx="2.2" fill="#fff" />
				<rect x="19" y="60" width="4.5" height="11" rx="2.2" fill="#fff" />
			</>
		),
	},
	bowl: {
		width: 86,
		height: 78,
		mascot: { x: 40, y: 60, width: 50 },
		front: (
			<>
				<path d="M5 40H75Q74 64 54 71V76H26V71Q6 64 5 40Z" fill="#e0523b" />
				<path d="M5 40H75Q75 44 74 47H6Q5 44 5 40Z" fill="#b83d29" />
			</>
		),
	},
	"open-fridge": {
		width: 120,
		height: 140,
		mascot: { x: 60, y: 47, width: 44 },
		front: (
			<>
				<OpenFridge />
				<Food presetId="egg" x={43} y={64} size={36} />
				<Food presetId="tomato" x={77} y={64} size={36} />
				<Food presetId="onion" x={43} y={109} size={38} />
				<Food presetId="eggplant" x={77} y={109} size={36} />
			</>
		),
	},
	"empty-fridge": {
		width: 120,
		height: 140,
		mascot: { x: 60, y: 47, width: 44 },
		front: <OpenFridge />,
	},
	pan: {
		width: 92,
		height: 72,
		mascot: { x: 36, y: 56, width: 50 },
		front: (
			<>
				<rect x="60" y="45" width="30" height="8" rx="4" fill="#292720" />
				<path d="M4 42H68Q67 68 48 70H24Q5 68 4 42Z" fill="#4b4943" />
				<rect x="2" y="39" width="68" height="7" rx="3.5" fill="#63605a" />
			</>
		),
	},
	search: {
		width: 100,
		height: 86,
		mascot: { x: 46, y: 74, width: 50 },
		front: (
			<g transform="translate(13 20) scale(0.87)">
				<path
					d="M73 55L81 63"
					stroke="#c98f58"
					strokeWidth="6"
					strokeLinecap="round"
				/>
				<circle
					cx="64"
					cy="46"
					r="11"
					fill="#e4f4ff"
					stroke="#63605a"
					strokeWidth="4"
				/>
				<path
					d="M58 44Q59 40 63 39"
					stroke="#fff"
					strokeWidth="2.5"
					strokeLinecap="round"
					fill="none"
				/>
			</g>
		),
	},
	icons: {
		width: 200,
		height: 120,
		mascot: { x: 100, y: 87, width: 58 },
		back: (
			<>
				<circle cx="32" cy="70" r="24" fill="#bfe8c9" />
				<Food presetId="onigiri" x={32} y={70} size={38} />
				<circle cx="168" cy="70" r="24" fill="#ffc4d2" />
				<Food presetId="egg" x={168} y={70} size={38} />
				<circle cx="100" cy="60" r="48" fill="var(--color-primary-soft)" />
			</>
		),
	},
};

// れしぽよと、まわりの物の絵。飾りなので、読み上げない。height は px。
export function MascotScene({
	scene,
	height,
}: {
	scene: MascotSceneId;
	height: number;
}) {
	if (scene === "chef") {
		return (
			<span className={styles.root} style={{ width: height, height }}>
				<MascotChef />
			</span>
		);
	}

	const { width, height: sceneHeight, mascot, back, front } = scenes[scene];
	const unit = height / sceneHeight;
	const size = mascot.width * unit;
	const stage = (size / MASCOT_BASE_WIDTH) * MASCOT_STAGE_SIZE;
	// 体は舞台の真ん中にあり、高さは幅の 18/19（mascot.css.ts）。
	const halfBody = (size * 18) / 19 / 2;
	const viewBox = `0 0 ${width} ${sceneHeight}`;

	return (
		<span
			className={styles.root}
			style={{ width: width * unit, height }}
			aria-hidden="true"
		>
			{back ? (
				<svg className={styles.layer} viewBox={viewBox} aria-hidden="true">
					{back}
				</svg>
			) : null}
			<span
				className={styles.mascot}
				style={{
					left: mascot.x * unit - stage / 2,
					top: mascot.y * unit - halfBody - stage / 2,
				}}
			>
				<Mascot size={size} />
			</span>
			{front ? (
				<svg className={styles.front} viewBox={viewBox} aria-hidden="true">
					{front}
				</svg>
			) : null}
		</span>
	);
}
