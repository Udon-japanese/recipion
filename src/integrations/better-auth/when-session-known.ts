import { authClient } from "./auth-client";

// ログインしているかどうかが、最初に分かったとき（確かめられなかったときも含む）に終わる。
export function whenSessionKnown(): Promise<void> {
	return new Promise((resolve) => {
		const unsubscribe = authClient.$store.atoms.session.listen(
			({ isPending }: { isPending: boolean }) => {
				if (isPending) return;

				unsubscribe();
				resolve();
			},
		);
	});
}
