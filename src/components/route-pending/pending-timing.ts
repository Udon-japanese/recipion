// 読み込み中の表示を出すまでの時間と、出したら最低限出しておく時間（速い読み込みで、ちらつかせない）。
// 画面の移動（route-pending.tsx）と、起動中の表示（launch-mascot.ts・launch-screen.ts）で共通。
export const PENDING_DELAY_MS = 300;
export const PENDING_MIN_MS = 500;
