import { ButtonLink } from "#/components/button/button-link";
import { START_PATH } from "#/config/app";
import { SceneMessage } from "#/features/mascot/components/scene-message";

// ページが見つからないとき。管理者の画面に管理者以外が来たときも、同じ表示にする（画面があることを知らせない）。
export function NotFoundPage() {
	return (
		<SceneMessage
			scene="search"
			title="ページが見つかりません。"
			titleAs="h1"
			action={
				<ButtonLink to={START_PATH} variant="secondary" fullWidth>
					買い物メモへ
				</ButtonLink>
			}
		/>
	);
}
