import { RouterProvider } from "@tanstack/react-router";
import { createRoot } from "react-dom/client";

import "./styles.css";
import { recoverFromServiceWorkerFailure } from "./features/pwa/infrastructure/service-worker-recovery";
import { whenSessionKnown } from "./integrations/better-auth/when-session-known";
import { hideLaunchScreenWhenReady } from "./launch-screen";
import { getRouter } from "./router";

// Web の画面の入口（ブラウザだけで描く SPA。HTML は index.html で、Cloudflare の静的ファイルとして配る）。
const container = document.getElementById("app");

if (!container) {
	throw new Error("index.html に #app がありません");
}

recoverFromServiceWorkerFailure();

const router = getRouter();

hideLaunchScreenWhenReady(router, whenSessionKnown());
createRoot(container).render(<RouterProvider router={router} />);
