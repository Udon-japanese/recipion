import {
	createMemoryHistory,
	createRootRoute,
	createRoute,
	createRouter,
	Outlet,
	RouterProvider,
} from "@tanstack/react-router";
import { act, cleanup, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { PENDING_MIN_MS } from "./components/route-pending/pending-timing";
import {
	RoutePending,
	routePendingOptions,
} from "./components/route-pending/route-pending";
import {
	hideLaunchScreenWhenReady,
	SESSION_WAIT_LIMIT_MS,
} from "./launch-screen";

afterEach(() => {
	cleanup();
	document.getElementById("launch")?.remove();
});

const launchScreen = () => document.getElementById("launch");

function setup(
	loader: () => Promise<void>,
	sessionKnown: Promise<void> = Promise.resolve(),
) {
	const launch = document.createElement("div");
	launch.id = "launch";
	document.body.appendChild(launch);

	const rootRoute = createRootRoute({ component: () => <Outlet /> });
	const router = createRouter({
		routeTree: rootRoute.addChildren([
			createRoute({
				getParentRoute: () => rootRoute,
				path: "/",
				loader,
				component: () => <p>ホーム</p>,
				errorComponent: () => <p>読み込めませんでした</p>,
			}),
			createRoute({
				getParentRoute: () => rootRoute,
				path: "/slow",
				loader: () => new Promise<void>(() => {}),
				component: () => <p>遅い画面</p>,
			}),
		]),
		history: createMemoryHistory({ initialEntries: ["/"] }),
		defaultPendingComponent: RoutePending,
		...routePendingOptions,
	});

	hideLaunchScreenWhenReady(router, sessionKnown);
	render(<RouterProvider router={router} />);

	return router;
}

describe("hideLaunchScreenWhenReady", () => {
	it("最初の画面が描けるまで残し、描けたらすぐ消す。そのあとの移動では、読み込み中の表示を出す", async () => {
		let finishLoad = () => {};
		const router = setup(
			() =>
				new Promise<void>((resolve) => {
					finishLoad = resolve;
				}),
		);

		await act(async () => {
			await new Promise((resolve) =>
				setTimeout(resolve, routePendingOptions.defaultPendingMs + 100),
			);
		});
		expect(launchScreen()).not.toBeNull();
		expect(screen.queryByRole("status")).toBeNull();

		await act(async () => finishLoad());
		await waitFor(() => expect(launchScreen()).toBeNull(), {
			timeout: routePendingOptions.defaultPendingMinMs - 100,
		});
		expect(screen.getByText("ホーム")).toBeTruthy();

		router.history.push("/slow");
		expect(await screen.findByRole("status")).toBeTruthy();
	});

	it("画面が描けても、ログイン状態が分かるまでは残す（中身が空の画面を見せない）", async () => {
		let settleSession = () => {};
		setup(
			() => Promise.resolve(),
			new Promise<void>((resolve) => {
				settleSession = resolve;
			}),
		);

		expect(await screen.findByText("ホーム")).toBeTruthy();
		await act(async () => {
			await new Promise((resolve) => setTimeout(resolve, 100));
		});
		expect(launchScreen()).not.toBeNull();

		settleSession();
		await waitFor(() => expect(launchScreen()).toBeNull());
	});

	it("ログイン状態が分からないままでも、上限の時間で消す", async () => {
		setup(() => Promise.resolve(), new Promise<void>(() => {}));

		await waitFor(() => expect(launchScreen()).toBeNull(), {
			timeout: SESSION_WAIT_LIMIT_MS + 1000,
		});
	});

	it("れしぽよを出したばかりなら、少し見せてから消す（一瞬だけ出して、ちらつかせない）", async () => {
		setup(() => Promise.resolve());
		const shownAt = performance.now();
		const launch = launchScreen();
		if (!launch) throw new Error("#launch がありません");
		launch.dataset.shownAt = String(shownAt);

		await waitFor(() => expect(launchScreen()).toBeNull());
		expect(performance.now() - shownAt).toBeGreaterThanOrEqual(
			PENDING_MIN_MS - 5,
		);
	});

	it("最初の読み込みに失敗しても消し、エラーの画面を見せる", async () => {
		setup(() => Promise.reject(new Error("失敗")));

		await waitFor(() => expect(launchScreen()).toBeNull());
		expect(screen.getByText("読み込めませんでした")).toBeTruthy();
	});
});
