import { type KeyboardEvent, type ReactNode, useRef } from "react";
import { IconButton } from "#/components/icon-button/icon-button";
import {
	SettingButton,
	SettingGroup,
} from "#/components/setting-list/setting-list";
import { wide } from "#/components/setting-list/setting-list.css";
import { useMediaQuery } from "#/components/use-media-query";
import { ExpiryEstimateSetting } from "#/features/inventory/components/expiry-estimate-setting";
import { LotRoundingSetting } from "#/features/inventory/components/lot-rounding-setting";
import { useExpiryEstimateLevel } from "#/features/inventory/hooks/use-expiry-estimate-level";
import { lotRoundingItem } from "#/features/inventory/infrastructure/lot-rounding-storage";
import { InstallEntry } from "#/features/pwa/components/install-entry";
import { StandInModeSetting } from "#/features/recipes/components/stand-in-mode-setting";
import { standInModeItem } from "#/features/recipes/infrastructure/stand-in-mode-storage";
import { useStorageItem } from "#/local-storage/use-storage-item";
import * as styles from "./settings-page.css";

export const settingsTabs = [
	"inventory",
	"ingredients",
	"data",
	"account",
] as const;

export type SettingsTab = (typeof settingsTabs)[number];

const tabLabels: Record<SettingsTab, string> = {
	inventory: "料理と在庫",
	ingredients: "材料と呼び名",
	data: "バックアップ",
	account: "アカウント",
};

type SettingsPageProps = {
	// 開いている分類（undefined は、狭い画面では一覧、広い画面では最初の分類）。
	tab: SettingsTab | undefined;
	onOpenTab: (tab: SettingsTab) => void;
	// 狭い画面で、分類から一覧へ戻る。
	onBack: () => void;
	// 狭い画面の一覧の一番上（ログインしている人、またはログインへの案内）。
	accountEntry: ReactNode;
	// うちの人数の行（ログインしているときだけ渡す）。
	householdSize?: ReactNode;
	// 材料の数（ログインしているときだけ渡す。count が undefined なら、読み込み中）。
	ingredientSummary?: { count: number | undefined };
	ingredients: ReactNode;
	data: ReactNode;
	// アカウントの中身（ログインしているときだけ渡す）。
	account?: ReactNode;
};

// 設定の画面。広い画面は、左に分類・右に内容。狭い画面は、いまの値が見える一覧で、多いものは別の画面に分ける。
// 在庫の設定は、この端末だけに保存する（ログインしていなくても使える）。
export function SettingsPage(props: SettingsPageProps) {
	const isWide = useMediaQuery(wide);
	const tab =
		props.tab === "account" && props.account === undefined
			? undefined
			: props.tab;

	return isWide ? (
		<WideSettings {...props} tab={tab ?? "inventory"} />
	) : (
		<NarrowSettings {...props} tab={tab === "inventory" ? undefined : tab} />
	);
}

function NarrowSettings({
	tab,
	onOpenTab,
	onBack,
	accountEntry,
	householdSize,
	ingredientSummary,
	...panels
}: SettingsPageProps & { tab: Exclude<SettingsTab, "inventory"> | undefined }) {
	if (tab) {
		return (
			<div className={styles.page}>
				<div className={styles.backRow}>
					<IconButton
						icon="chevron-left"
						label="設定の一覧に戻る"
						size="std"
						tone="plain"
						onClick={onBack}
					/>
					<h1 className={styles.title}>{tabLabels[tab]}</h1>
				</div>
				{panels[tab]}
			</div>
		);
	}

	return (
		<div className={styles.page}>
			<h1 className={styles.title}>設定</h1>
			<SettingGroup>{accountEntry}</SettingGroup>
			<SettingGroup title={tabLabels.inventory}>
				<KitchenSettings householdSize={householdSize} />
			</SettingGroup>
			<SettingGroup title="データ">
				<SettingButton
					icon="book"
					label={tabLabels.ingredients}
					note="「とりむね」を「鶏むね肉」として扱う"
					value={
						ingredientSummary?.count === undefined
							? undefined
							: `${ingredientSummary.count}件`
					}
					hasValue={ingredientSummary !== undefined}
					onClick={() => onOpenTab("ingredients")}
				/>
				<SettingButton
					icon="arrow-down"
					label={tabLabels.data}
					note="ファイルに保存・ファイルから戻す"
					onClick={() => onOpenTab("data")}
				/>
			</SettingGroup>
			<InstallEntry />
		</div>
	);
}

function WideSettings({
	tab: activeTab,
	onOpenTab,
	householdSize,
	ingredients,
	data,
	account,
}: SettingsPageProps & { tab: SettingsTab }) {
	const tabs = settingsTabs.filter(
		(candidate) => candidate !== "account" || account !== undefined,
	);
	const tabRefs = useRef(new Map<SettingsTab, HTMLButtonElement>());

	// 矢印キーで隣の分類へ。Home・End で端へ。
	function handleKeyDown(event: KeyboardEvent<HTMLButtonElement>) {
		const index = tabs.indexOf(activeTab);
		const nextIndex =
			event.key === "ArrowRight" || event.key === "ArrowDown"
				? (index + 1) % tabs.length
				: event.key === "ArrowLeft" || event.key === "ArrowUp"
					? (index - 1 + tabs.length) % tabs.length
					: event.key === "Home"
						? 0
						: event.key === "End"
							? tabs.length - 1
							: null;

		if (nextIndex === null) {
			return;
		}

		event.preventDefault();

		const next = tabs[nextIndex];

		if (next !== undefined) {
			onOpenTab(next);
			tabRefs.current.get(next)?.focus();
		}
	}

	return (
		<div className={styles.page}>
			<h1 className={styles.title}>設定</h1>
			<div className={styles.layout}>
				<div
					className={styles.tabList}
					role="tablist"
					aria-label="設定の分類"
					aria-orientation="vertical"
				>
					{tabs.map((candidate) => (
						<button
							className={styles.tab}
							type="button"
							role="tab"
							key={candidate}
							id={`settings-tab-${candidate}`}
							aria-selected={candidate === activeTab}
							aria-controls={
								candidate === activeTab
									? `settings-panel-${candidate}`
									: undefined
							}
							tabIndex={candidate === activeTab ? 0 : -1}
							ref={(node) => {
								if (node) {
									tabRefs.current.set(candidate, node);
								} else {
									tabRefs.current.delete(candidate);
								}
							}}
							onClick={() => onOpenTab(candidate)}
							onKeyDown={handleKeyDown}
						>
							{tabLabels[candidate]}
						</button>
					))}
				</div>

				<div
					className={styles.panel}
					role="tabpanel"
					id={`settings-panel-${activeTab}`}
					aria-labelledby={`settings-tab-${activeTab}`}
				>
					{activeTab === "inventory" ? (
						<>
							<SettingGroup>
								<KitchenSettings householdSize={householdSize} />
							</SettingGroup>
							<InstallEntry />
						</>
					) : null}
					{activeTab === "ingredients" ? ingredients : null}
					{activeTab === "data" ? data : null}
					{activeTab === "account" ? account : null}
				</div>
			</div>
		</div>
	);
}

function KitchenSettings({ householdSize }: { householdSize: ReactNode }) {
	const [expiryEstimateLevel, setExpiryEstimateLevel] =
		useExpiryEstimateLevel();
	const [standInMode, setStandInMode] = useStorageItem(standInModeItem);
	const [lotRounding, setLotRounding] = useStorageItem(lotRoundingItem);

	return (
		<>
			{householdSize}
			<ExpiryEstimateSetting
				level={expiryEstimateLevel}
				onChange={setExpiryEstimateLevel}
			/>
			<StandInModeSetting mode={standInMode} onChange={setStandInMode} />
			<LotRoundingSetting rounding={lotRounding} onChange={setLotRounding} />
		</>
	);
}
