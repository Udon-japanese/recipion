import { DragDropProvider } from "@dnd-kit/react";
import { isSortable } from "@dnd-kit/react/sortable";
import { type ReactNode, type Ref, useEffect, useMemo, useState } from "react";
import { Button } from "#/components/button/button";
import { ConfirmDialog } from "#/components/dialog/confirm-dialog";
import { Field, SelectBox } from "#/components/field/field";
import { Icon } from "#/components/icon/icon";
import { IconButton } from "#/components/icon-button/icon-button";
import { Menu, type MenuItem } from "#/components/menu/menu";
import { SegmentedControl } from "#/components/segmented-control/segmented-control";
import { useExitPresence } from "#/components/sheet/use-exit-presence";
import { Tag } from "#/components/tag/tag";
import {
	dismissPendingToast,
	dismissToast,
	showToast,
} from "#/components/toast/toast-store";
import { useDelayedFlag } from "#/components/use-delayed-flag";
import { useMediaQuery } from "#/components/use-media-query";
import { LoadFailed } from "#/errors/load-failed";
import type { InventoryPurchaseOwnerScope } from "#/features/inventory/application/inventory-purchase-outbox";
import { inferItemCategory } from "#/features/item-category/domain/infer-item-category";
import { SceneMessage } from "#/features/mascot/components/scene-message";
import { useStorageItem } from "#/local-storage/use-storage-item";
import type { ShoppingBranchRepository } from "../application/shopping-branch-repository";
import type { ShoppingConversionDefaultRepository } from "../application/shopping-conversion-default-repository";
import type { ShoppingItemMemoryRepository } from "../application/shopping-item-memory-repository";
import type { ShoppingRepository } from "../application/shopping-repository";
import type { ShoppingStoreRepository } from "../application/shopping-store-repository";
import type { ParsedShoppingMemoLine } from "../domain/parse-shopping-memo";
import {
	getShoppingBranchConditionItem,
	type ShoppingBranchSide,
} from "../domain/shopping-branch";
import {
	type CreateShoppingItemInput,
	type ShoppingItem,
	toggleShoppingItem,
} from "../domain/shopping-item";
import { findShoppingItemMemory } from "../domain/shopping-item-memory";
import { groupShoppingByStore } from "../domain/shopping-store";
import { useShoppingBranches } from "../hooks/use-shopping-branches";
import { useShoppingConversionDefaults } from "../hooks/use-shopping-conversion-defaults";
import { useShoppingItemMemories } from "../hooks/use-shopping-item-memories";
import { useShoppingItems } from "../hooks/use-shopping-items";
import {
	type ConfirmPurchases,
	type SyncPurchases,
	useShoppingPurchase,
} from "../hooks/use-shopping-purchase";
import { useShoppingStores } from "../hooks/use-shopping-stores";
import { confirmCheckedShoppingItemsPurchase } from "../infrastructure/dexie-shopping-purchase";
import { createDexieShoppingRepositories } from "../infrastructure/dexie-shopping-repositories";
import { shoppingViewStorage } from "../infrastructure/shopping-view-storage";
import { PurchaseConversionSheet } from "./purchase-conversion-sheet";
import type { RenderRecipePicker } from "./recipe-picker-slot";
import { ShoppingAddSheet } from "./shopping-add-sheet";
import {
	ShoppingBranchCards,
	type ShoppingBranchCardsContext,
} from "./shopping-branch-cards";
import { ShoppingBranchCreate } from "./shopping-branch-create";
import { ShoppingBulkAdd } from "./shopping-bulk-add";
import { ShoppingClock } from "./shopping-clock";
import { ShoppingItemEditSheet } from "./shopping-item-edit-sheet";
import { ShoppingItemRow } from "./shopping-item-row";
import * as styles from "./shopping-page.css";
import { ShoppingPurchasedSection } from "./shopping-purchased-section";
import { ShoppingStoreManager } from "./shopping-store-manager";
import {
	type DragHandleRef,
	SortableShoppingItem,
	shoppingSortSensors,
} from "./sortable-shopping-item";

// 既定の購入確定（ローカルの DB に保存する）。期限・保存方法のオプションを渡せるようにする。
const defaultConfirmPurchases: ConfirmPurchases = (ownerScope, options) =>
	confirmCheckedShoppingItemsPurchase(
		ownerScope,
		undefined,
		undefined,
		options,
	);

type ShoppingListProps = {
	repository?: ShoppingRepository;
	storeRepository?: ShoppingStoreRepository;
	conversionDefaultRepository?: ShoppingConversionDefaultRepository;
	itemMemoryRepository?: ShoppingItemMemoryRepository;
	branchRepository?: ShoppingBranchRepository;
	confirmPurchases?: ConfirmPurchases;
	syncPurchases?: SyncPurchases;
	ownerScope?: InventoryPurchaseOwnerScope | null;
	// 「レシピから入れる」の部品。渡されたとき（ログイン中）だけ、ボタンを出す。
	renderRecipePicker?: RenderRecipePicker;
	// 見出しの下に出すお知らせ（在庫への同期・ゲスト購入の引き継ぎなど）。
	notices?: ReactNode;
};

const loadingToastId = "shopping-loading";

export function ShoppingList({
	confirmPurchases = defaultConfirmPurchases,
	syncPurchases,
	ownerScope = "guest",
	renderRecipePicker,
	notices,
	...injected
}: ShoppingListProps) {
	// 保存先は、持ち主（ゲスト／ログインした人）ごと。持ち主が変わるときは、画面ごと作り直す（routes/shopping.tsx の key）。
	const [dexieRepositories] = useState(() =>
		createDexieShoppingRepositories(ownerScope ?? "guest"),
	);
	const repository = injected.repository ?? dexieRepositories.items;
	const storeRepository = injected.storeRepository ?? dexieRepositories.stores;
	const conversionDefaultRepository =
		injected.conversionDefaultRepository ??
		dexieRepositories.conversionDefaults;
	const branchRepository =
		injected.branchRepository ?? dexieRepositories.branches;
	const itemMemoryRepository =
		injected.itemMemoryRepository ?? dexieRepositories.itemMemories;
	const itemMemoryState = useShoppingItemMemories({
		repository: itemMemoryRepository,
	});
	// 追加した・直した項目は、その食材のいつもの買い方として覚える（購入確定でも、覚え直す）。
	const shopping = useShoppingItems(repository, {
		onItemsSaved: (saved) => void itemMemoryState.rememberItems(saved),
	});
	const { items, isLoading, isReordering, errorMessage, setErrorMessage } =
		shopping;
	// 読み込みに時間がかかるときだけ、画面の上のお知らせで伝える。
	// すぐ終わるとき（ふつうは一瞬）は出さない（一瞬だけ出て、ちらつかないように）。
	const isLoadingSlowly = useDelayedFlag(isLoading);

	useEffect(() => {
		if (isLoadingSlowly) {
			showToast({
				id: loadingToastId,
				message: "買い物メモを読み込んでいます…",
				spinning: true,
				duration: null,
			});
		} else {
			dismissToast(loadingToastId);
		}
	}, [isLoadingSlowly]);

	// 画面を離れたら、読み込み中のお知らせは消す。
	useEffect(() => () => dismissPendingToast(loadingToastId), []);
	const [editingItemId, setEditingItemId] = useState<string | null>(null);
	// 直している項目（条件つきのメモの中の項目も、直せる）。消された・購入済みになったときは、閉じる。
	const editingItem =
		shopping.allItems.find((item) => item.id === editingItemId) ?? null;
	const [view, setView] = useStorageItem(shoppingViewStorage);
	const [isPickingRecipe, setIsPickingRecipe] = useState(false);
	const [isBulkAdding, setIsBulkAdding] = useState(false);
	// シートは、閉じる動きのあいだも描く。
	const bulkAdd = useExitPresence(isBulkAdding || null);
	const recipePicker = useExitPresence(isPickingRecipe || null);
	const isDesktop = useMediaQuery("(min-width: 768px)");
	const [isAddingItem, setIsAddingItem] = useState(false);
	const [isCreatingBranch, setIsCreatingBranch] = useState(false);
	// チェックしたものを、購入確定せずに消す（買わないことにしたもの）。数と対象は、購入確定と同じ。
	const checkedItems = items.filter((item) => item.status === "checked");
	const [isAskingRemoveChecked, setIsAskingRemoveChecked] = useState(false);
	const [isRemovingChecked, setIsRemovingChecked] = useState(false);

	async function removeCheckedItems() {
		setIsRemovingChecked(true);

		try {
			await shopping.removeItems(checkedItems.map((item) => item.id));
		} finally {
			setIsRemovingChecked(false);
			setIsAskingRemoveChecked(false);
		}
	}

	// レシピの材料を入れたあと、保存済みの一覧を読み直す（購読できない保存先でも、画面に反映する）。
	async function reloadItems() {
		try {
			shopping.setItems(await repository.list());
		} catch {
			setErrorMessage("買い物メモを読み込めませんでした");
		}
	}
	// 店ごとの表示で、今いる店（その店と「どこでも」の項目だけを出す）。null はすべて。
	const [currentStoreId, setCurrentStoreId] = useState<string | null>(null);
	function handleStoreRemoved(storeId: string) {
		shopping.clearStore(storeId);
		setCurrentStoreId((current) => (current === storeId ? null : current));
	}

	const storeState = useShoppingStores({
		repository: storeRepository,
		onError: setErrorMessage,
		onStoreRemoved: handleStoreRemoved,
	});
	const { stores } = storeState;
	const conversionState = useShoppingConversionDefaults({
		repository: conversionDefaultRepository,
	});
	const branchState = useShoppingBranches({
		repository: branchRepository,
		allItems: shopping.allItems,
		setItems: shopping.setItems,
		onError: setErrorMessage,
	});
	const storeNamesById = new Map(stores.map((store) => [store.id, store.name]));

	const purchase = useShoppingPurchase({
		items,
		ownerScope,
		confirmPurchases,
		syncPurchases,
		setErrorMessage,
		applyPurchasedItems: (purchasedItems) => {
			const purchasedItemsById = new Map(
				purchasedItems.map((item) => [item.id, item]),
			);

			for (const purchasedItem of purchasedItemsById.values()) {
				shopping.replaceItem(purchasedItem);
			}

			void itemMemoryState.rememberItems([...purchasedItemsById.values()]);
		},
		saveConversion: shopping.changeItem,
		conversionMemory: conversionState,
	});
	// 量を聞く画面は、閉じる動きのあいだも描く。
	const conversionReview = useExitPresence(
		purchase.isReviewingConversion || null,
	);

	// 1 項目の中身（編集中は編集フォーム）。一覧（並び替えあり）と店ごと（並び替えなし）で共通。
	function renderItem(
		item: ShoppingItem,
		position: {
			rowRef?: Ref<HTMLLIElement>;
			dragHandleRef?: DragHandleRef;
			isDragging?: boolean;
			isFirst?: boolean;
			isLast?: boolean;
		} = {},
	) {
		return (
			<ShoppingItemRow
				item={item}
				key={item.id}
				rowRef={position.rowRef}
				dragHandleRef={position.dragHandleRef}
				isDragging={position.isDragging}
				storeName={
					position.dragHandleRef && item.storeId
						? storeNamesById.get(item.storeId)
						: undefined
				}
				isFirst={position.isFirst ?? true}
				isLast={position.isLast ?? true}
				isReordering={isReordering}
				onToggle={(target) =>
					void shopping.changeItem(() => toggleShoppingItem(target))
				}
				onMove={(itemId, direction) =>
					void shopping.moveItem(itemId, direction)
				}
				onStartEditing={(target) => {
					setErrorMessage(null);
					setEditingItemId(target.id);
				}}
				onRemove={(itemId) => void shopping.removeItem(itemId)}
			/>
		);
	}

	// 追加のシートで換算を決めた（チップで選んだ）ときは、その食材×単位の換算の記憶にする（最後に使った換算になる）。
	async function rememberChosenConversion(input: CreateShoppingItemInput) {
		if (input.inventoryConversion) {
			await conversionState.remember(input.name, {
				unitLabel: input.unitLabel || null,
				quantity: input.quantity,
				inventoryConversion: input.inventoryConversion,
			});
		}
	}

	// 編集のシートの単位のチップに使う、いまの記憶。
	const shoppingMemories = useMemo(
		() => ({
			itemMemories: itemMemoryState.memories,
			conversionDefaults: conversionState.defaults,
		}),
		[itemMemoryState.memories, conversionState.defaults],
	);

	// レシピから入れるときに使う、いまの記憶。
	function loadShoppingMemories() {
		return Promise.resolve({
			itemMemories: itemMemoryState.memories,
			conversionDefaults: conversionState.defaults,
		});
	}

	// 「まとめて追加」で確認した行を、順に追加する（途中で失敗したら、そこで止める）。店を指定した行は、食材ごとの「いつも買う店」にも覚える。
	// destination を渡すと、条件つきのメモの、その側に入れる。
	async function addMemoLines(
		lines: readonly ParsedShoppingMemoLine[],
		destination?: { branchId: string; side: ShoppingBranchSide },
	) {
		let added = 0;

		for (const line of lines) {
			// カテゴリは、前回のカテゴリ → 食材のカタログからの推定（追加フォームと同じ。決められなければ、未設定）。
			const memory = findShoppingItemMemory(
				itemMemoryState.memories,
				line.name,
			);
			const categoryId = memory
				? memory.categoryId
				: inferItemCategory(line.name);
			const ok = await shopping.addItem({
				categoryId,
				categoryAssignment: memory
					? memory.categoryAssignment
					: categoryId
						? "automatic"
						: null,
				name: line.name,
				quantity: line.quantity,
				unitLabel: line.unitLabel,
				inventoryConversion: line.inventoryConversion,
				storeId: line.storeId,
				...(destination
					? { branchId: destination.branchId, branchSide: destination.side }
					: {}),
			});

			if (!ok) {
				break;
			}

			if (line.storeId) {
				await storeState.rememberStore(line.name, line.storeId);
			}

			added += 1;
		}

		return added;
	}

	const branchContext: ShoppingBranchCardsContext = {
		items: shopping.allItems,
		stores,
		conversionDefaults: conversionState.defaults,
		itemMemories: itemMemoryState.memories,
		defaultStoreIdFor: storeState.defaultStoreIdFor,
		onCreateStore: storeState.addStore,
		onRemoveBranch: branchState.removeBranch,
		onDecide: branchState.decideBranch,
		onAddItem: async (branch, side, input) => {
			const added = await shopping.addItem({
				...input,
				branchId: branch.id,
				branchSide: side,
			});

			if (added) {
				await storeState.rememberStore(input.name, input.storeId ?? null);
				await rememberChosenConversion(input);
			}

			return added;
		},
		onAddItems: (branch, side, lines) =>
			addMemoLines(lines, { branchId: branch.id, side }),
		onRemoveItem: shopping.removeItem,
		onEditItem: (itemId) => {
			setErrorMessage(null);
			setEditingItemId(itemId);
		},
		onUpdateBranch: branchState.updateBranch,
		onUpdateItem: shopping.updateItem,
		onRememberConversion: conversionState.remember,
		repository,
		renderRecipePicker,
		onRecipeApplied: (branch, side, recipeName) => {
			void branchState.labelSideIfEmpty(branch.id, side, recipeName);
			void reloadItems();
		},
	};
	const branches = branchState.branches;
	// 購入済みは、1か所にまとめる（普段は閉じている）。
	const activeItems = items.filter((item) => item.status !== "purchased");
	const purchasedItems = items.filter((item) => item.status === "purchased");
	// 分類の見出しは出さない。並び順のまま、1つの一覧にする（ドラッグでも、上下でも、分類をまたいで動かせる）。
	// 「売り場順」を押すと、分類ごとに並べ直す。
	const listedItems = [...activeItems].sort(
		(left, right) => left.sortOrder - right.sortOrder,
	);

	// 条件つきのメモは、条件の材料の店で、店ごとに分ける。
	const branchPlacements = branches.map((branch) => ({
		branch,
		storeId:
			getShoppingBranchConditionItem(shopping.allItems, branch.id)?.storeId ??
			null,
	}));
	// 今いる店：その店と、店の決まっていない（「どこでも」）ものだけ。項目の順番は、一覧の並び順のまま。
	const isForCurrentStore = (storeId: string | null) =>
		!currentStoreId || !storeId || storeId === currentStoreId;
	const storeGroups = groupShoppingByStore(
		listedItems.filter((item) => isForCurrentStore(item.storeId)),
		branchPlacements.filter((placement) =>
			isForCurrentStore(placement.storeId),
		),
		stores,
	);

	// 「いつもの1つ追加」ではない、特別な入れ方。
	const otherWays: MenuItem[] = [
		{
			label: "まとめて追加",
			icon: "rows",
			onSelect: () => setIsBulkAdding(true),
		},
		...(renderRecipePicker
			? [
					{
						label: "レシピから入れる",
						icon: "book" as const,
						onSelect: () => setIsPickingRecipe(true),
					},
				]
			: []),
		{
			label: "条件つきのメモを追加",
			icon: "branch-arrow",
			onSelect: () => setIsCreatingBranch(true),
		},
	];

	return (
		<main
			className={styles.page}
			data-fab-lifted={purchase.checkedItemCount > 0 && !isLoading}
		>
			<div className={styles.titleRow}>
				<h1 className={styles.title}>買い物メモ</h1>

				{/* PC：マウスが届きやすい、右上。短い文字つきのボタン。 */}
				{isDesktop ? (
					<div className={styles.headActions}>
						<Menu
							label="ほかの入れ方"
							icon="plus-stack"
							disabled={isLoading}
							items={otherWays}
							trigger={(props) => (
								<button
									{...props}
									type="button"
									className={styles.headMenuButton}
									disabled={isLoading}
								>
									<Icon name="plus-stack" size={20} />
									ほかの入れ方
								</button>
							)}
						/>

						<Button
							leadingIcon={<Icon name="plus" size={20} />}
							onClick={() => setIsAddingItem(true)}
						>
							追加
						</Button>
					</div>
				) : null}

				<div className={styles.toolbar}>
					<div className={styles.toolbarSegment}>
						<SegmentedControl
							label="表示の切り替え"
							value={view}
							onChange={setView}
							options={[
								{ value: "aisle", label: "一覧", icon: "list" },
								{ value: "store", label: "店ごと", icon: "store" },
							]}
						/>
					</div>

					<Menu
						label="並べ替え"
						icon="swap"
						disabled={activeItems.length < 2 || isReordering}
						items={[
							{
								label: "売り場順",
								icon: "arrow-down",
								onSelect: () => void shopping.sortByCategory("forward"),
							},
							{
								label: "逆回り",
								icon: "arrow-up",
								onSelect: () => void shopping.sortByCategory("reverse"),
							},
						]}
						trigger={(props) => (
							<IconButton
								{...props}
								icon="swap"
								label="並べ替え"
								size="std"
								disabled={activeItems.length < 2 || isReordering}
							/>
						)}
					/>
				</div>
			</div>

			{/* いまの日時は、1行に分ける（切り替えのボタンの行を、窮屈にしない）。 */}
			<ShoppingClock />

			{notices ? <div className={styles.notices}>{notices}</div> : null}

			{/* 追加のシートを開いているときは、シートの中に出す。 */}
			{errorMessage && !isAddingItem && !shopping.hasLoadFailed ? (
				<p className={styles.formError} role="alert">
					<Icon name="alert-triangle" size={20} />
					{errorMessage}
				</p>
			) : null}

			{isAddingItem ? (
				<ShoppingAddSheet
					title="買うものを入れる"
					errorMessage={errorMessage}
					stores={stores}
					itemMemories={itemMemoryState.memories}
					conversionDefaults={conversionState.defaults}
					defaultStoreIdFor={storeState.defaultStoreIdFor}
					onCreateStore={storeState.addStore}
					onClose={() => {
						// 追加の途中の失敗の文は、閉じたあとの画面に残さない。
						setErrorMessage(null);
						setIsAddingItem(false);
					}}
					onAdd={async (input) => {
						const added = await shopping.addItem(input);

						if (added) {
							await storeState.rememberStore(input.name, input.storeId ?? null);
							await rememberChosenConversion(input);
						}

						return added;
					}}
				/>
			) : null}

			{editingItem ? (
				<ShoppingItemEditSheet
					// 別の項目を直すときは、入力を作り直す。
					key={editingItem.id}
					item={editingItem}
					errorMessage={errorMessage}
					stores={stores}
					onCreateStore={storeState.addStore}
					memories={shoppingMemories}
					onClose={() => setEditingItemId(null)}
					onSave={async (target, input, { isConversionEdited }) => {
						const updated = await shopping.updateItem(target, input);

						if (updated) {
							await storeState.rememberStore(updated.name, updated.storeId);

							// 換算を直したこと自体が意思表示なので、聞かずに、その食材×単位の記憶を更新する。
							if (isConversionEdited && updated.inventoryConversion) {
								await conversionState.remember(updated.name, {
									unitLabel: updated.unitLabel,
									quantity: updated.quantity,
									inventoryConversion: updated.inventoryConversion,
								});
							}

							setEditingItemId(null);
						}

						return updated !== null;
					}}
				/>
			) : null}

			{isCreatingBranch ? (
				<ShoppingBranchCreate
					stores={stores}
					memories={shoppingMemories}
					onCreateStore={storeState.addStore}
					onAddBranch={branchState.addBranch}
					onClose={() => setIsCreatingBranch(false)}
				/>
			) : null}

			{bulkAdd.value ? (
				<ShoppingBulkAdd
					open={bulkAdd.open}
					stores={stores}
					conversionDefaults={conversionState.defaults}
					itemMemories={itemMemoryState.memories}
					onClose={() => setIsBulkAdding(false)}
					onAdd={addMemoLines}
					onCreateStore={storeState.addStore}
				/>
			) : null}

			{renderRecipePicker && recipePicker.value
				? renderRecipePicker({
						repository,
						loadShoppingMemories,
						open: recipePicker.open,
						onClose: () => setIsPickingRecipe(false),
						onApplied: () => void reloadItems(),
					})
				: null}

			<ConfirmDialog
				open={purchase.isAskingPurchase}
				title="購入を確定しますか"
				cancelLabel="やめる"
				confirmLabel="購入確定"
				onCancel={purchase.cancelAskedPurchase}
				onConfirm={purchase.confirmAskedPurchase}
			>
				{ownerScope === "guest"
					? `チェックした${purchase.checkedTrackedItems.length}件を購入済みにします。ログインすると在庫に入れられます。`
					: `チェックした${purchase.checkedTrackedItems.length}件を購入済みにして、在庫に入れます。`}
			</ConfirmDialog>

			<ConfirmDialog
				open={isAskingRemoveChecked}
				title="チェックしたものを削除しますか"
				cancelLabel="やめる"
				confirmLabel="削除する"
				danger
				pending={isRemovingChecked}
				onCancel={() => setIsAskingRemoveChecked(false)}
				onConfirm={() => void removeCheckedItems()}
			>
				{`チェックした${checkedItems.length}件を、買い物メモから削除します。在庫には入りません。`}
			</ConfirmDialog>

			{conversionReview.value ? (
				<PurchaseConversionSheet
					open={conversionReview.open}
					items={purchase.conversionReviewItems.filter(
						(item) => item.id in purchase.conversionDrafts,
					)}
					drafts={purchase.conversionDrafts}
					errors={purchase.conversionErrors}
					stockUnitLabels={purchase.stockUnitLabels}
					onChangeDraft={purchase.changeAmountDraft}
					isConfirming={
						purchase.isConfirmingPurchase || purchase.isSavingConversion
					}
					onConfirm={() => void purchase.confirmWithConversions()}
					onCancel={purchase.cancelReview}
				/>
			) : null}

			{shopping.hasLoadFailed ? (
				<LoadFailed
					title="買い物メモを読み込めませんでした。"
					description="メモを保存している場所を開けませんでした。"
					onRetry={() => window.location.reload()}
				/>
			) : null}

			{!isLoading &&
			!shopping.hasLoadFailed &&
			activeItems.length === 0 &&
			branches.length === 0 ? (
				<SceneMessage
					scene="bag"
					title="買うものはまだありません。"
					description="足りないものを、思いついたときに書いておけます。"
				/>
			) : null}

			{!isLoading && view === "store" ? (
				<ShoppingStoreManager
					stores={stores}
					onAdd={storeState.addStore}
					onRename={storeState.renameStore}
					onRemove={storeState.removeStore}
				/>
			) : null}

			{!isLoading &&
			(items.length > 0 || branches.length > 0) &&
			view === "store" ? (
				stores.length > 0 ? (
					<div className={styles.storeFilter}>
						<Field label="今いる店">
							{(control) => (
								<SelectBox
									id={control.id}
									value={currentStoreId ?? ""}
									onChange={(event) =>
										setCurrentStoreId(
											event.target.value === "" ? null : event.target.value,
										)
									}
								>
									<option value="">すべての店</option>

									{stores.map((store) => (
										<option value={store.id} key={store.id}>
											{store.name}
										</option>
									))}
								</SelectBox>
							)}
						</Field>
					</div>
				) : null
			) : null}

			{!isLoading &&
			(activeItems.length > 0 || branches.length > 0) &&
			view === "store" ? (
				<div className={styles.groups}>
					{storeGroups.map((group) => (
						<section key={group.store?.id ?? "anywhere"}>
							<div className={styles.groupHeader}>
								<h2 className={styles.groupTitle}>
									{group.store?.name ?? "どこでも"}
								</h2>

								<Tag>
									残り{" "}
									{
										group.items.filter((item) => item.status === "pending")
											.length
									}
								</Tag>
							</div>

							{group.branches.length > 0 ? (
								<div className={styles.categoryCard}>
									<ShoppingBranchCards
										branches={group.branches}
										context={branchContext}
									/>
								</div>
							) : null}

							{group.items.length > 0 ? (
								<ul className={styles.listCard}>
									{group.items.map((item) => renderItem(item))}
								</ul>
							) : null}
						</section>
					))}
				</div>
			) : null}

			{!isLoading &&
			view === "aisle" &&
			(activeItems.length > 0 || branches.length > 0) ? (
				<div className={styles.categoryCard}>
					<ShoppingBranchCards branches={branches} context={branchContext} />

					{listedItems.length > 0 ? (
						<DragDropProvider
							sensors={shoppingSortSensors}
							onDragEnd={(event) => {
								if (event.canceled) {
									return;
								}

								const { source } = event.operation;

								if (!isSortable(source)) {
									return;
								}

								void shopping.dragMove(source.initialIndex, source.index);
							}}
						>
							<ul className={styles.rowList}>
								{listedItems.map((item, index) => (
									<SortableShoppingItem
										id={item.id}
										index={index}
										disabled={isReordering}
										key={item.id}
									>
										{({ rowRef, handleRef, isDragging }) =>
											renderItem(item, {
												rowRef,
												dragHandleRef: handleRef,
												isDragging,
												isFirst: index === 0,
												isLast: index === listedItems.length - 1,
											})
										}
									</SortableShoppingItem>
								))}
							</ul>
						</DragDropProvider>
					) : null}
				</div>
			) : null}

			{isLoading ? null : (
				<ShoppingPurchasedSection
					items={purchasedItems}
					renderItem={(item) => renderItem(item)}
					onClear={async (targets) => {
						await shopping.removeItems(targets.map((target) => target.id));
					}}
				/>
			)}

			{purchase.checkedItemCount > 0 && !isLoading ? (
				<div className={styles.purchaseBar}>
					<span className={styles.purchaseBarRemove}>
						<Button
							variant="secondary"
							size="lg"
							leadingIcon={<Icon name="trash" size={20} />}
							aria-label={`チェックした${checkedItems.length}件を削除`}
							disabled={purchase.isConfirmingPurchase}
							onClick={() => setIsAskingRemoveChecked(true)}
						>
							削除
						</Button>
					</span>

					<Button
						size="lg"
						fullWidth
						status={purchase.isConfirmingPurchase ? "pending" : "idle"}
						pendingLabel="購入確定中"
						disabled={ownerScope === null}
						onClick={purchase.requestPurchase}
					>
						購入を確定
						<span className={styles.purchaseCount}>
							（{purchase.checkedItemCount}件）
						</span>
					</Button>
				</div>
			) : null}

			{/* スマホ：買うものを入れる、いつも画面の隅に出る、丸い「＋」。似た動きの「ほかの入れ方」は、その真上。
			    購入確定のバーがあるときは、まとめて、その上。（PC は、上のボタン） */}
			{isDesktop ? null : (
				<div
					className={styles.fabGroup}
					data-lifted={purchase.checkedItemCount > 0 && !isLoading}
				>
					<Menu
						label="ほかの入れ方"
						icon="plus-stack"
						placement="above"
						disabled={isLoading}
						items={otherWays}
						trigger={(props) => (
							<span className={styles.fabSub}>
								<IconButton
									{...props}
									icon="plus-stack"
									label="ほかの入れ方"
									size="std"
									disabled={isLoading}
								/>
							</span>
						)}
					/>

					<button
						type="button"
						className={styles.fab}
						aria-label="買うものを入れる"
						onClick={() => setIsAddingItem(true)}
					>
						<Icon name="plus" size={24} />
					</button>
				</div>
			)}
		</main>
	);
}
