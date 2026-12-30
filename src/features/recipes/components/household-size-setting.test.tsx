import {
	cleanup,
	fireEvent,
	render,
	screen,
	waitFor,
} from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { useHouseholdSize } from "../hooks/use-household-size";
import { householdSizeItem } from "../infrastructure/household-size-storage";
import { HouseholdSizeSetting } from "./household-size-setting";

afterEach(() => {
	cleanup();
	householdSizeItem.remove();
});

function Setting(props: {
	load: () => Promise<number | null>;
	save?: (householdSize: number | null) => Promise<unknown>;
}) {
	return (
		<HouseholdSizeSetting
			{...useHouseholdSize({
				userId: "user-1",
				save: async () => {},
				...props,
			})}
		/>
	);
}

const never = () => new Promise<number | null>(() => {});
const loadThree = async () => 3;

function select() {
	return screen.getByRole("combobox", { name: "うちの人数" });
}

describe("HouseholdSizeSetting", () => {
	it("控えがあれば、サーバーの返事を待たずに見せて、変えられる", () => {
		householdSizeItem.write({ userId: "user-1", householdSize: 2 });
		render(<Setting load={never} />);

		expect(select()).toHaveValue("2");
		expect(select()).toBeEnabled();
	});

	it("控えがない・別の人の控えのときは「設定しない」と見せず、届いた値を控える", async () => {
		householdSizeItem.write({ userId: "user-2", householdSize: 5 });
		render(<Setting load={loadThree} />);

		expect(select()).not.toHaveValue("none");
		expect(select()).not.toHaveValue("5");
		expect(select()).toBeDisabled();

		await waitFor(() => expect(select()).toHaveValue("3"));
		expect(householdSizeItem.read()).toEqual({
			userId: "user-1",
			householdSize: 3,
		});
	});

	it("選ぶとすぐに保存する。「設定しない」は null で保存する", async () => {
		const save = vi.fn(async () => {});

		render(<Setting load={loadThree} save={save} />);
		await waitFor(() => expect(select()).toHaveValue("3"));

		fireEvent.change(select(), { target: { value: "none" } });

		expect(select()).toHaveValue("none");
		expect(save).toHaveBeenLastCalledWith(null);
		await waitFor(() => expect(select()).toBeEnabled());
	});

	it("保存できなかったときは、元の値に戻して知らせる", async () => {
		const save = async () => {
			throw new Error("network");
		};

		render(<Setting load={loadThree} save={save} />);
		await waitFor(() => expect(select()).toHaveValue("3"));

		fireEvent.change(select(), { target: { value: "2" } });

		expect(await screen.findByRole("alert")).toHaveTextContent(
			"保存できませんでした",
		);
		expect(select()).toHaveValue("3");
	});

	it("読んでいる間に変えたら、あとから届いた古い値で上書きしない", async () => {
		householdSizeItem.write({ userId: "user-1", householdSize: 2 });
		let resolveLoad = (_value: number | null) => {};
		const loading = new Promise<number | null>((resolve) => {
			resolveLoad = resolve;
		});
		const load = () => loading;

		render(<Setting load={load} />);
		fireEvent.change(select(), { target: { value: "4" } });
		await waitFor(() => expect(select()).toBeEnabled());
		resolveLoad(2);
		await loading;

		expect(select()).toHaveValue("4");
	});
});
