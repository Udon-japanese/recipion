import { Link, useRouterState } from "@tanstack/react-router";
import type { ReactNode } from "react";
import { ButtonLink } from "#/components/button/button-link";
import { Icon } from "#/components/icon/icon";
import type { IconName } from "#/components/icon/icon-definitions";
import { START_PATH } from "#/config/app";
import { UserAvatar } from "#/features/avatar/components/user-avatar";
import { AppWordmark } from "#/features/mascot/components/app-wordmark";
import { MascotScene } from "#/features/mascot/components/mascot-scene";
import type { MascotSceneId } from "#/features/mascot/domain/mascot-scene-id";
import { PullRefresh } from "#/features/pull-refresh/components/pull-refresh";
import { useAppSession } from "#/integrations/better-auth/use-app-session";
import { getShellLayout } from "../domain/shell-layout";
import * as styles from "./app-shell.css";

type NavItem = {
	to: "/shopping" | "/inventory" | "/recipes";
	label: string;
	icon: IconName;
	activeIcon: IconName;
};

const navItems: readonly NavItem[] = [
	{
		to: "/shopping",
		label: "買い物メモ",
		icon: "shopping-bag",
		activeIcon: "shopping-bag-fill",
	},
	{
		to: "/inventory",
		label: "在庫",
		icon: "inventory-box",
		activeIcon: "inventory-box-fill",
	},
	{
		to: "/recipes",
		label: "レシピ",
		icon: "book",
		activeIcon: "book-fill",
	},
];

// アプリの枠：スマホは上のヘッダー（ロゴ・アカウント）と下のナビ、PC は左のナビ。
// ログイン状態の確認中は、アカウントの所を空けておく（静的なページに、誰の情報も焼き込まないため）。
// onRefresh は、引っ張り更新の中身（枠の中の画面だけで、引っ張れる）。
export function AppShell({
	children,
	onRefresh,
}: {
	children: ReactNode;
	onRefresh: () => Promise<unknown>;
}) {
	const pathname = useRouterState({
		select: (state) => state.location.pathname,
	});
	const layout = getShellLayout(pathname);

	if (!layout.frame) {
		return <>{children}</>;
	}

	return (
		<div className={styles.root}>
			<PullRefresh onRefresh={onRefresh} />
			<SideNav logoScene={layout.logoScene} />

			<header className={styles.header}>
				<Link to={START_PATH} className={styles.logo}>
					<MascotScene scene={layout.logoScene} height={44} />
					<AppWordmark height={17} />
				</Link>
				<Link
					to="/settings"
					className={styles.headerIconLink}
					aria-label="設定"
				>
					<Icon name="settings" size={24} />
				</Link>
				<HeaderAccount />
			</header>

			<main className={styles.main}>
				<div className={styles.content}>{children}</div>
			</main>

			{layout.bottomNav ? <BottomNav /> : null}
		</div>
	);
}

function HeaderAccount() {
	const { data: session, isPending } = useAppSession();

	return (
		<div className={styles.accountSlot}>
			{isPending ? null : session ? (
				<Link
					to="/profile"
					className={styles.avatarLink}
					aria-label="プロフィール"
				>
					<UserAvatar
						userId={session.user.id}
						avatar={session.user.avatar}
						size={36}
					/>
				</Link>
			) : (
				<ButtonLink to="/login" size="sm">
					ログイン
				</ButtonLink>
			)}
		</div>
	);
}

function BottomNav() {
	return (
		<nav className={styles.bottomNav} aria-label="機能">
			{navItems.map((item) => (
				<Link key={item.to} to={item.to} className={styles.bottomItem}>
					{({ isActive }) => (
						<>
							<Icon name={isActive ? item.activeIcon : item.icon} size={24} />
							{item.label}
						</>
					)}
				</Link>
			))}
		</nav>
	);
}

function SideNav({ logoScene }: { logoScene: MascotSceneId }) {
	const { data: session, isPending } = useAppSession();

	return (
		<aside className={styles.side}>
			<Link to={START_PATH} className={styles.brand}>
				<MascotScene scene={logoScene} height={46} />
				<AppWordmark height={18} />
			</Link>

			<nav className={styles.sideNav} aria-label="機能">
				{navItems.map((item) => (
					<Link key={item.to} to={item.to} className={styles.sideItem}>
						{({ isActive }) => (
							<>
								<Icon name={isActive ? item.activeIcon : item.icon} size={24} />
								{item.label}
							</>
						)}
					</Link>
				))}
			</nav>

			<Link
				to="/settings"
				className={`${styles.sideItem} ${styles.sideSettings}`}
			>
				<Icon name="settings" size={24} />
				設定
			</Link>

			{isPending ? null : session ? (
				<Link to="/profile" className={styles.me}>
					<UserAvatar
						userId={session.user.id}
						avatar={session.user.avatar}
						size={36}
					/>
					<span className={styles.meName}>{session.user.name}</span>
				</Link>
			) : (
				<div className={styles.guestSlot}>
					<ButtonLink to="/login" fullWidth>
						ログイン
					</ButtonLink>
				</div>
			)}
		</aside>
	);
}
