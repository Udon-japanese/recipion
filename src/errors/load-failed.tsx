import { Button } from "#/components/button/button";
import { SceneMessage } from "#/features/mascot/components/scene-message";

// 画面の中身を読み込めず、ほかに見せるものがないときの、共通の案内。
// 中身は見えていて、操作だけが失敗したときは、Note で添える。
export function LoadFailed({
	title,
	description = navigator.onLine
		? "時間をおいてもう一度お試しください。"
		: "インターネットにつながっていないようです。",
	fullPage = false,
	onRetry,
}: {
	title: string;
	description?: string;
	fullPage?: boolean;
	onRetry: () => void;
}) {
	return (
		<SceneMessage
			scene="spilled-bag"
			title={title}
			fullPage={fullPage}
			alert
			description={description}
			action={
				<Button variant="secondary" fullWidth onClick={onRetry}>
					もう一度読み込む
				</Button>
			}
		/>
	);
}
