import type { ReactNode } from "react";
import type { MascotSceneId } from "../domain/mascot-scene-id";
import { MascotScene } from "./mascot-scene";
import * as styles from "./scene-message.css";

// 絵と一言の案内（まだ何もない・見つからない・ログインが必要 など、画面の中身がないとき）。
export function SceneMessage({
	scene,
	title,
	fullPage = false,
	description,
	action,
	note,
}: {
	scene: MascotSceneId;
	title: string;
	// この案内だけの画面（上下も真ん中に置き、一言を見出しにする）。
	fullPage?: boolean;
	description?: string;
	action?: ReactNode;
	note?: string;
}) {
	const Title = fullPage ? "h1" : "p";

	return (
		<div className={fullPage ? styles.fullPage : styles.root}>
			<MascotScene scene={scene} height={152} />
			<Title className={styles.title}>{title}</Title>
			{description ? <p className={styles.description}>{description}</p> : null}
			{action ? <div className={styles.action}>{action}</div> : null}
			{note ? <p className={styles.note}>{note}</p> : null}
		</div>
	);
}
