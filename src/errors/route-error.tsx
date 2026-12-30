import type { ErrorComponentProps } from "@tanstack/react-router";
import { useRouter } from "@tanstack/react-router";
import {
	LoginRequired,
	type LoginRequiredFeature,
} from "#/features/auth/components/login-required";
import { LoadFailed } from "./load-failed";
import {
	describeError,
	GENERIC_ERROR_MESSAGE,
	isAuthRequiredError,
} from "./user-facing-error";

// 画面の JS・CSS を読み込めなかったときの文（JS は Chrome・Firefox／Safari、CSS は Vite）。
const moduleLoadErrorPattern =
	/dynamically imported module|importing a module script failed|unable to preload css/iu;

type RouteErrorProps = ErrorComponentProps & {
	// 何を表示できなかったか（例：「レシピ」）。
	subject?: string;
	// ログインしていないとき（認証が必要なとき）の案内。読み込み直しても、見られないので、ログインへの案内を出す。
	loginFeature?: LoginRequiredFeature;
};

// 画面の読み込みに失敗したときの表示。内部の事情（SQL・接続の失敗など）は出さず、利用者向けの文だけにする。
export function RouteError({
	error,
	reset,
	subject,
	loginFeature = "other",
}: RouteErrorProps) {
	const router = useRouter();

	if (isAuthRequiredError(error)) {
		return <LoginRequired feature={loginFeature} />;
	}

	const detail = describeError(error);

	function retry() {
		// 読み込みに失敗した JS・CSS は、画面を開き直さないと、読み直されないことがある。
		if (error instanceof Error && moduleLoadErrorPattern.test(error.message)) {
			window.location.reload();

			return;
		}

		reset();
		void router.invalidate();
	}

	return (
		<LoadFailed
			title={
				subject
					? `${subject}を表示できませんでした。`
					: "表示できませんでした。"
			}
			// 利用者に伝えてよい原因（入力の誤りなど）があるときだけ、それを出す。
			description={detail === GENERIC_ERROR_MESSAGE ? undefined : detail}
			fullPage
			onRetry={retry}
		/>
	);
}
