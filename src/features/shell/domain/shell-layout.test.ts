import { describe, expect, it } from "vitest";
import { getShellLayout } from "./shell-layout";

describe("getShellLayout", () => {
	it.each([
		["/shopping", true, "bag"],
		["/inventory", true, "fridge"],
		["/recipes", true, "bowl"],
		["/recipes/new", true, "bowl"],
		["/recipes/abc/edit", true, "bowl"],
		["/profile", false, "chef"],
		["/terms", false, "chef"],
		["/admin/reports", false, "chef"],
	])("%s：下部ナビ = %s、ロゴの絵 = %s", (pathname, bottomNav, logoScene) => {
		expect(getShellLayout(pathname)).toEqual({
			frame: true,
			bottomNav,
			logoScene,
		});
	});

	it.each(["/login", "/account-deleted", "/dev/ui"])(
		"%s：枠なし",
		(pathname) => {
			expect(getShellLayout(pathname)).toMatchObject({
				frame: false,
				bottomNav: false,
			});
		},
	);

	it("名前が似ているだけのパスは、別のものとして扱う", () => {
		expect(getShellLayout("/recipes-old")).toEqual({
			frame: true,
			bottomNav: false,
			logoScene: "chef",
		});
	});
});
