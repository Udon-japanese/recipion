import { createFileRoute, useNavigate } from "@tanstack/react-router";
import { useMemo } from "react";
import * as v from "valibot";
import { ButtonLink } from "#/components/button/button-link";
import { pageTitle } from "#/config/app";
import { SignOutButton } from "#/features/auth/components/sign-out-button";
import type {
	BackupExportDependencies,
	BackupImportDependencies,
} from "#/features/backup/application/backup-transfer";
import { BackupSettingsSection } from "#/features/backup/components/backup-settings-section";
import { ShoppingBackupSection } from "#/features/backup/components/shopping-backup-section";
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
	// tab：在庫（inventory）／材料（ingredients）／レシピ（recipe）／データ（data）／アカウント（account）。
	validateSearch: v.object({
		tab: v.optional(v.picklist(settingsTabs), "inventory"),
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

	return (
		<SettingsPage
			tab={tab}
			onTabChange={(next) => navigate({ search: { tab: next }, replace: true })}
			ingredients={
				userId ? (
					<IngredientDictionarySection {...ingredients} />
				) : (
					<section
						className={settingsStyles.section}
						aria-labelledby="settings-ingredients"
					>
						<h2
							className={settingsStyles.sectionTitle}
							id="settings-ingredients"
						>
							材料
						</h2>
						<p className={settingsStyles.sectionNote}>
							ログインすると、自分の材料と呼び名を登録できます。
						</p>
						<div>
							<ButtonLink to="/login">ログイン</ButtonLink>
						</div>
					</section>
				)
			}
			recipe={
				userId ? (
					<section
						className={settingsStyles.section}
						aria-labelledby="settings-recipe"
					>
						<h2 className={settingsStyles.sectionTitle} id="settings-recipe">
							レシピ
						</h2>
						<UserHouseholdSize userId={userId} />
					</section>
				) : undefined
			}
			data={
				<>
					{shoppingOwner ? (
						<ShoppingBackupSection
							key={shoppingOwner}
							loadData={() => readShoppingData(shoppingOwner)}
							replaceData={(data) => replaceShoppingData(shoppingOwner, data)}
						/>
					) : null}
					{session ? (
						<BackupSettingsSection
							exportDependencies={exportDependencies}
							importDependencies={createImportDependencies(session.user.id)}
						/>
					) : (
						<section
							className={settingsStyles.section}
							aria-labelledby="settings-data"
						>
							<h2 className={settingsStyles.sectionTitle} id="settings-data">
								在庫とレシピ
							</h2>
							<p className={settingsStyles.sectionNote}>
								ログインすると、在庫とレシピを、ファイルに書き出したり、読み込んだりできます。
							</p>
							<div>
								<ButtonLink to="/login">ログイン</ButtonLink>
							</div>
						</section>
					)}
				</>
			}
			account={
				session ? (
					<AccountSettingsSection
						email={session.user.email}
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
