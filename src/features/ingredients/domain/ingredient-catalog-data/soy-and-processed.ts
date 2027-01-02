import type { IngredientCatalogEntry } from "../ingredient-catalog";
import {
	entry,
	presetsFor,
	withDefaultCategory,
} from "../ingredient-catalog-entry";
// 大豆製品・練り物（豆腐、油揚げ、納豆、豆乳、ちくわ、かまぼこ、こんにゃく）。出典と `approximate` の意味は、index.ts を参照。
export const soyAndProcessedEntries: readonly IngredientCatalogEntry[] =
	withDefaultCategory("chilled", [
		entry({
			id: "tofu-momen",
			name: "木綿豆腐",
			aliases: ["木綿豆腐", "もめん豆腐"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1丁", quantity: 1, unit: "丁", per: 1 },
				{
					label: "3個パック",
					quantity: 1,
					unit: "パック",
					per: 3,
				},
			]),
			unitWeights: [{ unit: "丁", grams: 300, approximate: true }],
		}),
		entry({
			id: "tofu-kinu",
			name: "絹ごし豆腐",
			aliases: ["絹ごし豆腐", "絹豆腐", "絹ごし"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1丁", quantity: 1, unit: "丁", per: 1 },
				{
					label: "3個パック",
					quantity: 1,
					unit: "パック",
					per: 3,
				},
			]),
			unitWeights: [{ unit: "丁", grams: 300, approximate: true }],
		}),
		entry({
			id: "fried-tofu-thin",
			name: "油揚げ",
			aliases: ["油揚げ", "薄揚げ"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "3枚入り", quantity: 1, unit: "袋", per: 3 },
				{ label: "5枚入り", quantity: 1, unit: "袋", per: 5 },
			]),
			unitWeights: [{ unit: "枚", grams: 30, approximate: true }],
		}),
		entry({
			id: "fried-tofu-thick",
			name: "厚揚げ",
			aliases: ["厚揚げ", "生揚げ"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "2枚入り", quantity: 1, unit: "パック", per: 2 },
			]),
			// 出典によって、135〜200g。
			unitWeights: [{ unit: "枚", grams: 150, approximate: true }],
		}),
		entry({
			id: "natto",
			name: "納豆",
			aliases: ["納豆"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{
					label: "3個パック",
					quantity: 1,
					unit: "パック",
					per: 3,
				},
			]),
			unitWeights: [{ unit: "パック", grams: 50, approximate: true }],
		}),
		entry({
			id: "soy-milk",
			name: "豆乳",
			aliases: ["豆乳", "無調整豆乳"],
			stockUnitCode: "ml",
			presets: presetsFor("ml", [
				{ label: "200ml", quantity: 200, unit: "ml", per: 1 },
				{ label: "1L", quantity: 1, unit: "L", per: 1000 },
			]),
			categoryId: "dairy",
			// 大さじ1が15g（ユーザー提供の換算表）。
			density: { gramsPerMl: 1, approximate: true },
		}),
		entry({
			id: "chikuwa",
			name: "ちくわ",
			aliases: ["ちくわ", "竹輪"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "4本入り", quantity: 1, unit: "袋", per: 4 },
				{ label: "5本入り", quantity: 1, unit: "袋", per: 5 },
			]),
			unitWeights: [{ unit: "本", grams: 30, approximate: true }],
		}),
		entry({
			id: "kamaboko",
			name: "かまぼこ",
			aliases: ["かまぼこ", "蒲鉾"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1本", quantity: 1, unit: "本", per: 1 },
			]),
			// 板つき1本。商品によって、100〜150g。
			unitWeights: [{ unit: "本", grams: 145, approximate: true }],
		}),
		entry({
			id: "konnyaku",
			name: "こんにゃく",
			aliases: ["こんにゃく", "コンニャク", "板こんにゃく"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1枚", quantity: 1, unit: "枚", per: 1 },
			]),
			// 出典によって、250〜300g。
			unitWeights: [{ unit: "枚", grams: 250, approximate: true }],
		}),
		entry({
			id: "shirataki",
			name: "しらたき",
			aliases: ["しらたき", "白滝", "糸こんにゃく"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1袋", quantity: 1, unit: "袋", per: 1 },
			]),
			unitWeights: [{ unit: "袋", grams: 200, approximate: true }],
		}),
		entry({
			id: "grilled-tofu",
			name: "焼き豆腐",
			aliases: ["焼き豆腐", "焼豆腐"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1丁", quantity: 1, unit: "丁", per: 1 },
			]),
			// 木綿豆腐の値を仮置きしている。
			unitWeights: [{ unit: "丁", grams: 300, approximate: true }],
		}),
		entry({
			id: "freeze-dried-tofu",
			name: "高野豆腐",
			aliases: ["高野豆腐", "凍り豆腐"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "5個入り", quantity: 1, unit: "袋", per: 5 },
			]),
			categoryId: "pantry",
			// 出典未確認（売り場でよく見る大きさ）。
			unitWeights: [{ unit: "個", grams: 17, approximate: true }],
		}),
		entry({
			id: "hanpen",
			name: "はんぺん",
			aliases: ["はんぺん"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1枚", quantity: 1, unit: "袋", per: 1 },
			]),
			// 出典未確認（売り場でよく見る大きさ）。
			unitWeights: [{ unit: "枚", grams: 100, approximate: true }],
		}),
		entry({
			id: "satsuma-age",
			name: "さつま揚げ",
			aliases: ["さつま揚げ", "薩摩揚げ"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "5枚入り", quantity: 1, unit: "袋", per: 5 },
			]),
		}),
		entry({
			id: "crab-stick",
			name: "カニカマ",
			aliases: ["カニカマ", "かに風味かまぼこ"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "10本パック", quantity: 1, unit: "パック", per: 10 },
			]),
		}),
		entry({
			id: "umeboshi",
			name: "梅干し",
			aliases: ["梅干し", "梅干", "うめぼし"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "10個パック", quantity: 1, unit: "パック", per: 10 },
			]),
			categoryId: "pantry",
		}),
		entry({
			id: "boiled-soybeans",
			name: "大豆水煮",
			aliases: ["大豆水煮", "大豆の水煮"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "150g袋", quantity: 1, unit: "袋", per: 150 },
			]),
			categoryId: "pantry",
		}),
	]);
