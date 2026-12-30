import {
	createFileRoute,
	useNavigate,
	useRouter,
} from "@tanstack/react-router";
import { type ReactNode, useMemo } from "react";
import * as v from "valibot";
import { ButtonLink } from "#/components/button/button-link";
import {
	SettingButton,
	SettingLink,
	SettingRow,
	SettingValue,
} from "#/components/setting-list/setting-list";
import { wide } from "#/components/setting-list/setting-list.css";
import { useMediaQuery } from "#/components/use-media-query";
import { pageTitle } from "#/config/app";
import { SignOutButton } from "#/features/auth/components/sign-out-button";
import { UserAvatar } from "#/features/avatar/components/user-avatar";
import type {
	BackupExportDependencies,
	BackupImportDependencies,
} from "#/features/backup/application/backup-transfer";
import { BackupSection } from "#/features/backup/components/backup-section";
import {
	backupExportApi,
	backupImportApi,
} from "#/features/backup/infrastructure/backup-api";
import {
	readShoppingData,
	replaceShoppingData,
} from "#/features/backup/infrastructure/dexie-shopping-backup";
import { IngredientDictionarySection } from "#/features/ingredients/components/ingredient-dictionary-section";
import { useEditableIngredientDictionary } from "#/features/ingredients/hooks/use-editable-ingredient-dictionary";
import { createIngredientDictionaryStore } from "#/features/ingredients/infrastructure/ingredient-dictionary-store";
import { userIdOfOwnerScope } from "#/features/inventory/application/inventory-purchase-outbox";
import { createDexieInventoryPurchaseOutboxRepository } from "#/features/inventory/infrastructure/dexie-inventory-purchase-outbox-repository";
import { syncDexieInventoryPurchaseOutbox } from "#/features/inventory/infrastructure/sync-dexie-inventory-purchase-outbox";
import { AccountDeletionSection } from "#/features/profile/components/account-deletion-section";
import { HouseholdSizeSetting } from "#/features/recipes/components/household-size-setting";
import { useHouseholdSize } from "#/features/recipes/hooks/use-household-size";
import * as recipesApi from "#/features/recipes/infrastructure/recipes-api";
import { AccountSettingsSection } from "#/features/settings/components/account-settings-section";
import {
	SettingsPage,
	type SettingsTab,
	settingsTabs,
} from "#/features/settings/components/settings-page";
import * as settingsStyles from "#/features/settings/components/settings-page.css";
import { useShoppingOwnerScope } from "#/features/shopping/hooks/use-shopping-owner-scope";
import { signedInOwnerStorage } from "#/features/shopping/infrastructure/signed-in-owner-storage";
import { syncDexieShoppingMemo } from "#/features/shopping/infrastructure/sync-dexie-shopping-memo";
import { authClient } from "#/integrations/better-auth/auth-client";
import { useAppSession } from "#/integrations/better-auth/use-app-session";
import { useStorageItem } from "#/local-storage/use-storage-item";

export const Route = createFileRoute("/settings")({
	head: () => ({ meta: [{ title: pageTitle("設定") }] }),
	// tab：開いている分類（なければ、狭い画面は一覧、広い画面は最初の分類）。知らない値は、なしとして開く。
	validateSearch: v.object({
		tab: v.fallback(v.optional(v.picklist(settingsTabs)), undefined),
	}),
	component: SettingsRoute,
});

// うちの人数（画面の外に置く：いつも同じ関数にして、開いたときに1回だけ読む）。
function loadHouseholdSize() {
	return recipesApi.getHouseholdSize();
}

function saveHouseholdSize(householdSize: number | null) {
	return recipesApi.updateHouseholdSize(householdSize);
}

const exportDependencies: BackupExportDependencies = backupExportApi;

function createImportDependencies(userId: string): BackupImportDependencies {
	return {
		...backupImportApi,
		countPendingPurchases: async () =>
			(
				await createDexieInventoryPurchaseOutboxRepository().list(
					`user:${userId}`,
				)
			).length,
	};
}

function UserHouseholdSize({ userId }: { userId: string }) {
	const householdSize = useHouseholdSize({
		userId,
		load: loadHouseholdSize,
		save: saveHouseholdSize,
	});

	return <HouseholdSizeSetting {...householdSize} />;
}

function LoginRequired({ children }: { children: ReactNode }) {
	return (
		<section className={settingsStyles.section}>
			<p className={settingsStyles.sectionNote}>{children}</p>
			<div>
				<ButtonLink to="/login">ログイン</ButtonLink>
			</div>
		</section>
	);
}

function SettingsRoute() {
	const { data: session } = useAppSession();
	// 書き出す・置き換える買い物メモの持ち主（買い物メモの画面と同じ決め方）。
	const shoppingOwner = useShoppingOwnerScope();
	const [signedInOwner] = useStorageItem(signedInOwnerStorage);
	// ログイン状態を確かめている間は、この端末でログインしている人の設定を先に見せる
	// （サーバーは、読み書きのたびに本人かを確かめる）。それも分からなければ null。
	const owner = shoppingOwner ?? signedInOwner;
	const userId = owner && owner !== "guest" ? userIdOfOwnerScope(owner) : null;
	const ingredientStore = useMemo(
		() => (userId ? createIngredientDictionaryStore(userId) : null),
		[userId],
	);
	const ingredients = useEditableIngredientDictionary(ingredientStore);
	const { tab } = Route.useSearch();
	const navigate = useNavigate({ from: "/settings" });
	const router = useRouter();
	const isWide = useMediaQuery(wide);

	function openTab(next: SettingsTab) {
		void navigate({
			search: { tab: next },
			replace: isWide,
			state: isWide ? {} : { openedFromSettingsList: true },
		});
	}

	function backToList() {
		if (router.state.location.state.openedFromSettingsList) {
			router.history.back();
		} else {
			void navigate({ search: {}, replace: true });
		}
	}

	return (
		<SettingsPage
			tab={tab}
			onOpenTab={openTab}
			onBack={backToList}
			accountEntry={
				session ? (
					<SettingButton
						leading={
							<UserAvatar
								userId={session.user.id}
								avatar={session.user.avatar}
								size={44}
							/>
						}
						label={session.user.name}
						note={session.user.email}
						onClick={() => openTab("account")}
					/>
				) : userId || shoppingOwner === null ? (
					<SettingRow
						icon="users"
						label={<SettingValue>{undefined}</SettingValue>}
					/>
				) : (
					<SettingLink
						to="/login"
						icon="users"
						label="ログイン"
						note="在庫とレシピを使えるようになります"
					/>
				)
			}
			householdSize={
				userId ? <UserHouseholdSize key={userId} userId={userId} /> : undefined
			}
			ingredientSummary={
				userId ? { count: ingredients.entries?.length } : undefined
			}
			ingredients={
				userId ? (
					<IngredientDictionarySection {...ingredients} />
				) : (
					<LoginRequired>
						ログインすると、自分の材料と呼び名を登録できます。
					</LoginRequired>
				)
			}
			data={
				<BackupSection
					// 人が変わったら、開いている確認や結果を残さない。
					key={shoppingOwner}
					account={
						userId
							? {
									exportDependencies,
									importDependencies: createImportDependencies(userId),
								}
							: null
					}
					login={
						shoppingOwner === "guest" ? (
							<ButtonLink to="/login" variant="secondary" size="sm">
								ログイン
							</ButtonLink>
						) : undefined
					}
					shopping={
						shoppingOwner
							? {
									loadData: () => readShoppingData(shoppingOwner),
									replaceData: (data) =>
										replaceShoppingData(shoppingOwner, data),
								}
							: null
					}
					onAccountRestored={ingredients.reload}
				/>
			}
			account={
				session ? (
					<AccountSettingsSection
						email={session.user.email}
						profile={
							<SettingLink
								to="/profile"
								leading={
									<UserAvatar
										userId={session.user.id}
										avatar={session.user.avatar}
										size={44}
									/>
								}
								label="プロフィール"
								note="表示名・ハンドル・アバター"
							/>
						}
						signOut={
							<SignOutButton
								syncBeforeSignOut={(ownerScope) =>
									Promise.allSettled([
										syncDexieShoppingMemo(ownerScope, "write"),
										syncDexieInventoryPurchaseOutbox(ownerScope),
									])
								}
							/>
						}
						deletion={
							session.user.handle ? (
								<AccountDeletionSection
									handle={session.user.handle}
									onRequestDeletion={async () => {
										// 確認のメールを送る。メールのリンクを開くと、削除されて、/account-deleted に移る。
										const { error } = await authClient.deleteUser({
											callbackURL: "/account-deleted",
										});

										return error === null;
									}}
								/>
							) : null
						}
					/>
				) : undefined
			}
		/>
	);
}
