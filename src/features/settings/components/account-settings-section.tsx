import type { ReactNode } from "react";
import {
	SettingGroup,
	SettingRow,
} from "#/components/setting-list/setting-list";

type AccountSettingsSectionProps = {
	email: string;
	// プロフィールの画面へのリンク（行）。
	profile: ReactNode;
	// ログアウトのボタン。
	signOut: ReactNode;
	// アカウントの削除の行。
	deletion: ReactNode;
};

// 設定の「アカウント」。プロフィールへのリンク・ログイン中のメールアドレスとログアウト・アカウントの削除。
export function AccountSettingsSection({
	email,
	profile,
	signOut,
	deletion,
}: AccountSettingsSectionProps) {
	return (
		<>
			<SettingGroup>{profile}</SettingGroup>
			<SettingGroup title="ログイン中のメールアドレス">
				<SettingRow label={email} note="ほかの人には見えません" wrap>
					{signOut}
				</SettingRow>
			</SettingGroup>
			{deletion}
		</>
	);
}
