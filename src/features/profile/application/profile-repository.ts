import type { Profile } from "../domain/profile";

// プロフィール（公開される名前とハンドル）の保存。呼び出すユーザー本人のものだけを扱う。

export type UpdateProfileInput = {
	name: string;
	handle: string;
};

export type ProfileRepository = {
	get(): Promise<Profile | null>;
	// 表示名とハンドルを更新する。ハンドルが、ほかのユーザーと重なるときは "handle-taken"。
	update(
		input: UpdateProfileInput,
	): Promise<"updated" | "handle-taken" | "not-found">;
};
