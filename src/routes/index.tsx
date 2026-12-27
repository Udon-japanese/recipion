import { createFileRoute, redirect } from "@tanstack/react-router";
import { START_PATH } from "#/config/app";

// 「/」は、PWA の start_url と、アプリの外からのリンクの入口。画面は持たない。
export const Route = createFileRoute("/")({
	beforeLoad: () => {
		throw redirect({ to: START_PATH });
	},
});
