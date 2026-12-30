import { cloudflare } from "@cloudflare/vite-plugin";

import { tanstackRouter } from "@tanstack/router-plugin/vite";
import { vanillaExtractPlugin } from "@vanilla-extract/vite-plugin";
import viteReact from "@vitejs/plugin-react";
import { build, defineConfig, type Plugin } from "vite";

// 起動中の表示を動かす小さなスクリプトを、index.html に埋め込む（アプリ本体の JS を待たずに動かすため）。
function inlineLaunchMascot(): Plugin {
	return {
		name: "inline-launch-mascot",
		async transformIndexHtml() {
			const result = await build({
				configFile: false,
				logLevel: "silent",
				publicDir: false,
				build: {
					write: false,
					minify: true,
					lib: {
						entry: "src/launch-mascot.ts",
						formats: ["iife"],
						name: "launchMascot",
					},
				},
			});
			const [first] = Array.isArray(result) ? result : [result];

			if (!first || !("output" in first)) {
				throw new Error("起動中の表示のスクリプトをビルドできませんでした");
			}

			return [
				{ tag: "script", children: first.output[0].code, injectTo: "body" },
			];
		},
	};
}

const config = defineConfig(({ isPreview }) => ({
	resolve: { tsconfigPaths: true },
	environments: {
		// scripts/postbuild-app-shell.ts が、今回のビルドが出したファイルの一覧として読む。
		client: { build: { manifest: true } },
	},
	plugins: [
		cloudflare({
			// プレビューでは、リモートのバインディング（Workers AI は、常にリモート）を使わない（公式のオプション）。
			// 使うと、Cloudflare との接続が残って、Node のプロセスが終了せず、ビルドの後処理（scripts/postbuild-app-shell.ts）が終わらなくなる。
			// 開発サーバー（vite dev）は、既定のまま（リモートの Workers AI を使う）。デプロイされる設定には、影響しない。
			remoteBindings: !isPreview,
		}),
		// TanStack Router の公式の手順：@vitejs/plugin-react より先に置く。
		tanstackRouter({ target: "react", autoCodeSplitting: true }),
		viteReact(),
		vanillaExtractPlugin(),
		inlineLaunchMascot(),
	],
}));

export default config;
