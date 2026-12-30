import type { ReactNode } from "react";
import type { MascotSceneId } from "../domain/mascot-scene-id";
import { MascotScene } from "./mascot-scene";
import * as styles from "./scene-message.css";

// 絵と一言の案内（まだ何もない・見つからない・ログインが必要 など、画面の中身がないとき）。
export function SceneMessage({
	scene,
	title,
	titleAs: Title = "p",
	description,
	action,
	note,
}: {
	scene: MascotSceneId;
	title: string;
	// 画面にほかの見出しがなく、この一言が画面の見出しになるときは h1。
	titleAs?: "p" | "h1";
	description?: string;
	action?: ReactNode;
	note?: string;
}) {
	return (
		<div className={styles.root}>
			<MascotScene scene={scene} height={152} />
			<Title className={styles.title}>{title}</Title>
			{description ? <p className={styles.description}>{description}</p> : null}
			{action ? <div className={styles.action}>{action}</div> : null}
			{note ? <p className={styles.note}>{note}</p> : null}
		</div>
	);
}
