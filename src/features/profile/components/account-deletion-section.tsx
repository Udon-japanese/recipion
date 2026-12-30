import { useState } from "react";
import { useButtonAction } from "#/components/button/use-button-action";
import { CornerSheet } from "#/components/corner-sheet/corner-sheet";
import { Field, TextInput } from "#/components/field/field";
import { Note } from "#/components/note/note";
import {
	SettingButton,
	SettingGroup,
	SettingMessage,
} from "#/components/setting-list/setting-list";
import * as styles from "./account-deletion-section.css";

type AccountDeletionSectionProps = {
	handle: string;
	// 確認のメールを送る。送れたら true。
	onRequestDeletion: () => Promise<boolean>;
};

const sendFailedMessage =
	"確認のメールを送れませんでした。時間をおいてもう一度お試しください。";

// アカウントの削除。ハンドルを入力 → 確認のメールを送る → メールのリンクを開くと、すぐに削除される。
export function AccountDeletionSection({
	handle,
	onRequestDeletion,
}: AccountDeletionSectionProps) {
	const [isOpen, setIsOpen] = useState(false);
	const [isSent, setIsSent] = useState(false);
	const [typedHandle, setTypedHandle] = useState("");
	const action = useButtonAction();
	const [errorMessage, setErrorMessage] = useState<string | null>(null);

	function close() {
		setIsOpen(false);
		setTypedHandle("");
		setErrorMessage(null);
	}

	async function send() {
		setErrorMessage(null);

		if (await onRequestDeletion().catch(() => false)) {
			setIsSent(true);
			close();

			return true;
		}

		setErrorMessage(sendFailedMessage);

		return false;
	}

	return (
		<SettingGroup>
			<SettingButton
				label="アカウントを削除"
				note="レシピと在庫も消えます。取り消せません"
				tone="danger"
				aria-haspopup="dialog"
				onClick={() => {
					setIsSent(false);
					setIsOpen(true);
				}}
			/>
			{isSent ? (
				<SettingMessage>
					<Note tone="success">
						確認のメールを送りました。メールのリンクをこのブラウザで開くと、アカウントが削除されます（1時間以内）。メールが届かないときは、しばらく待ってからもう一度お試しください。リンクを開かなければ、何も削除されません。
					</Note>
				</SettingMessage>
			) : null}

			<CornerSheet
				open={isOpen}
				role="alertdialog"
				title="アカウントを削除しますか"
				actions="inline"
				onDismiss={action.isPending ? undefined : close}
				left={{
					label: "やめる",
					icon: "close",
					disabled: action.isPending,
					onClick: close,
				}}
				right={{
					label: "メールを送る",
					icon: "check",
					danger: true,
					status: action.status,
					errorLabel: "送れませんでした",
					disabled: typedHandle.trim() !== handle,
					onClick: () => void action.run(send),
				}}
			>
				<div className={styles.sheet}>
					<ul className={styles.list}>
						<li>
							削除されるもの：レシピ（公開したものを含む）、在庫、食材の設定、表示名・ハンドル、ログインの状態。
						</li>
						<li>
							公開していたレシピへの他の人のリンクは、「見つからない」になります。
						</li>
						<li>
							残るもの：他の人から受けた通報の記録（あなたの情報は含みません）。
						</li>
						<li>この端末の買い物メモなどのデータも削除されます。</li>
					</ul>
					<Field
						label={`確認のメールを送ります。ハンドル（${handle}）を入力してください`}
					>
						{(control) => (
							<TextInput
								{...control}
								autoComplete="off"
								value={typedHandle}
								onChange={(event) => setTypedHandle(event.target.value)}
							/>
						)}
					</Field>
					{errorMessage ? <Note tone="error">{errorMessage}</Note> : null}
				</div>
			</CornerSheet>
		</SettingGroup>
	);
}
