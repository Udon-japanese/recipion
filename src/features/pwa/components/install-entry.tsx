import { useState, useSyncExternalStore } from "react";
import { Button } from "#/components/button/button";
import {
	SettingGroup,
	SettingRow,
} from "#/components/setting-list/setting-list";
import { useMediaQuery } from "#/components/use-media-query";
import { decideInstallGuide, type InstallGuide } from "../domain/install-guide";
import {
	type InstallPromptStore,
	installPromptStore,
} from "../infrastructure/install-prompt";

const noSubscribe = () => () => {};

// iOS のホーム画面のアプリかどうか（iOS 独自の navigator.standalone）。
function readIosStandalone(): boolean {
	return "standalone" in navigator && navigator.standalone === true;
}

// 今の環境で、どの案内を出すか。サーバー描画と最初の描画は none（ブラウザで切り替わる）。
export function useInstallGuide(
	store: InstallPromptStore = installPromptStore,
): InstallGuide {
	const promptAvailable = useSyncExternalStore(
		store.subscribe,
		store.isAvailable,
		() => false,
	);
	const displayStandalone = useMediaQuery("(display-mode: standalone)");
	const iosStandalone = useSyncExternalStore(
		noSubscribe,
		readIosStandalone,
		() => false,
	);
	const userAgent = useSyncExternalStore(
		noSubscribe,
		() => navigator.userAgent,
		() => "",
	);
	const maxTouchPoints = useSyncExternalStore(
		noSubscribe,
		() => navigator.maxTouchPoints,
		() => 0,
	);

	return decideInstallGuide({
		standalone: displayStandalone || iosStandalone,
		promptAvailable,
		userAgent,
		maxTouchPoints,
	});
}

// 「アプリとして使う」の案内（設定の一覧の下）。出せる案内がなければ、何も出さない。
export function InstallEntry({
	store = installPromptStore,
}: {
	store?: InstallPromptStore;
}) {
	const guide = useInstallGuide(store);
	const [prompting, setPrompting] = useState(false);

	if (guide === "none") {
		return null;
	}

	async function handleInstall() {
		setPrompting(true);

		try {
			await store.prompt();
		} finally {
			setPrompting(false);
		}
	}

	return (
		<SettingGroup title="アプリとして使う">
			{guide === "prompt" ? (
				<SettingRow
					icon="arrow-down"
					label="ホーム画面に追加"
					note="アプリのように全画面で開けます"
				>
					<Button
						variant="secondary"
						size="sm"
						aria-label="ホーム画面に追加"
						onClick={() => void handleInstall()}
						disabled={prompting}
					>
						追加
					</Button>
				</SettingRow>
			) : (
				<SettingRow
					icon="arrow-down"
					label="共有ボタンから「ホーム画面に追加」を選ぶ"
					note="アプリのように全画面で開けます。追加したアプリでは、もう一度ログインが必要です。ログインしていないときの買い物メモは、引き継がれません"
				/>
			)}
		</SettingGroup>
	);
}
