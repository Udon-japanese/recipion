import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState } from "react";
import { describe, expect, it } from "vitest";
import { buildShoppingItem } from "#/test/builders/build-shopping-item";
import { initialAmountDraft } from "../domain/amount-draft";
import { PurchaseRowQuantity } from "./purchase-row-quantity";

const chicken = buildShoppingItem({
	name: "鶏もも肉",
	unitLabel: "パック",
	inventoryConversion: null,
});

function Harness({ stockUnitLabel }: { stockUnitLabel: string }) {
	const [draft, setDraft] = useState(() =>
		initialAmountDraft(chicken, undefined, {
			stockUnitCode: "count",
			stockUnitLabel,
		}),
	);

	return (
		<PurchaseRowQuantity
			item={chicken}
			draft={draft}
			onChange={setDraft}
			error={undefined}
			disabled={false}
		/>
	);
}

describe("PurchaseRowQuantity", () => {
	it.each([
		{ stockUnitLabel: "枚", shown: "枚" },
		{ stockUnitLabel: "玉", shown: "その他" },
	])(
		"g の食材でも、在庫が$stockUnitLabelなら、欄に「$shown」と出し、g に変えたあとも戻せる",
		async ({ stockUnitLabel, shown }) => {
			const user = userEvent.setup();

			render(<Harness stockUnitLabel={stockUnitLabel} />);

			const select = screen.getByRole("combobox", {
				name: "鶏もも肉の在庫で使う単位",
			});

			expect(select).toHaveDisplayValue(shown);

			await user.selectOptions(select, "g");
			expect(select).toHaveDisplayValue("g");

			await user.selectOptions(select, shown);
			expect(select).toHaveDisplayValue(shown);
		},
	);
});
