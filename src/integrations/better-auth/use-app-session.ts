import { useEffect } from "react";
import {
	keepSettledSession,
	type SettledSession,
	toAppSession,
} from "#/integrations/better-auth/app-session";
import { authClient } from "#/integrations/better-auth/auth-client";

// 最後に分かったログイン状態。どの画面から読んでも同じになるよう、画面の外に持つ。
let settled: SettledSession | null = null;

// ログイン・ログアウトをしたときは、前の状態を使わず、結果が出るまで待つ。
authClient.$store.listen("$sessionSignal", () => {
	settled = null;
});

// ログイン中のユーザー（表示の切り替え用。認可は、API が自分で確かめる）。
export function useAppSession() {
	const {
		data,
		isPending: isFetching,
		error,
		refetch,
	} = authClient.useSession();
	// ログイン状態を、サーバーに確かめられなかった（通信できないなど）。未ログイン（401）とは分ける。
	const isFailed = error !== null && error.status !== 401;
	const { isPending, isUnconfirmed } = keepSettledSession(
		{
			hasData: data !== null,
			isPending: isFetching,
			isUnconfirmed: isFailed,
		},
		settled,
	);

	useEffect(() => {
		if (!isFetching) {
			settled = { isUnconfirmed: isFailed };
		}
	}, [isFetching, isFailed]);

	return { ...toAppSession({ data, isPending }), isUnconfirmed, refetch };
}
