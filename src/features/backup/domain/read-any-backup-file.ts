import * as v from "valibot";
import { APP_DISPLAY_NAME } from "#/config/app";
import { UserFacingError } from "#/errors/user-facing-error";
import {
	type BackupFile,
	backupFormat,
	backupLimits,
	parseBackupFile,
} from "./backup-file";
import {
	parseShoppingBackupFile,
	type ShoppingBackupFile,
	shoppingBackupFormat,
	shoppingBackupLimits,
} from "./shopping-backup-file";

export type AnyBackupFile =
	| { kind: "account"; file: BackupFile }
	| { kind: "shopping"; file: ShoppingBackupFile };

const formatSchema = v.object({
	format: v.picklist([backupFormat, shoppingBackupFormat]),
});

function invalid(message: string, cause?: unknown): UserFacingError {
	return new UserFacingError(message, { code: "INVALID_INPUT", cause });
}

function readFormat(text: string) {
	let json: unknown;

	try {
		json = JSON.parse(text);
	} catch (error) {
		throw invalid(`${APP_DISPLAY_NAME}で保存したファイルではありません`, error);
	}

	const parsed = v.safeParse(formatSchema, json);

	if (!parsed.success) {
		throw invalid(`${APP_DISPLAY_NAME}で保存したファイルではありません`);
	}

	return parsed.output.format;
}

function assertSize(bytes: number, maxBytes: number) {
	if (bytes > maxBytes) {
		throw invalid(`ファイルが大きすぎます（${maxBytes / 1024 / 1024}MB まで）`);
	}
}

// 保存したファイルを読み、在庫とレシピか、買い物メモかを見分ける。読めないときは、利用者に見せる文で例外を投げる。
export async function readAnyBackupFile(file: File): Promise<AnyBackupFile> {
	// 種類は中を読むまで分からないので、先に、大きいほうの上限で止める。
	assertSize(
		file.size,
		Math.max(backupLimits.maxFileBytes, shoppingBackupLimits.maxFileBytes),
	);

	const text = await file.text();

	if (readFormat(text) === shoppingBackupFormat) {
		assertSize(file.size, shoppingBackupLimits.maxFileBytes);

		return { kind: "shopping", file: parseShoppingBackupFile(text) };
	}

	assertSize(file.size, backupLimits.maxFileBytes);

	return { kind: "account", file: parseBackupFile(text) };
}
