import type { IngredientCatalogEntry } from "../ingredient-catalog";
import {
	entry,
	presetsFor,
	withDefaultCategory,
} from "../ingredient-catalog-entry";
// 野菜・きのこ。出典と `approximate` の意味は、index.ts を参照。
export const vegetablesEntries: readonly IngredientCatalogEntry[] =
	withDefaultCategory("produce", [
		entry({
			id: "onion",
			name: "玉ねぎ",
			aliases: ["玉ねぎ", "たまねぎ", "玉葱", "タマネギ", "オニオン"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1個", quantity: 1, unit: "個", per: 1 },
				{ label: "3個ネット", quantity: 1, unit: "袋", per: 3 },
			]),
			unitWeights: [{ unit: "個", size: "中", grams: 200, approximate: true }],
		}),
		entry({
			id: "potato",
			name: "じゃがいも",
			aliases: ["じゃがいも", "ジャガイモ", "じゃが芋", "ポテト(じゃがいも)"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1個", quantity: 1, unit: "個", per: 1 },
				{ label: "1袋(4個)", quantity: 1, unit: "袋", per: 4 },
			]),
			unitWeights: [{ unit: "個", size: "中", grams: 150, approximate: true }],
		}),
		entry({
			id: "carrot",
			name: "にんじん",
			aliases: ["にんじん", "人参", "ニンジン"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1本", quantity: 1, unit: "本", per: 1 },
				{ label: "3本袋", quantity: 1, unit: "袋", per: 3 },
			]),
			unitWeights: [{ unit: "本", grams: 150, approximate: true }],
		}),
		entry({
			id: "cabbage",
			name: "キャベツ",
			aliases: ["キャベツ"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{
					label: "1/2カット",
					quantity: 1,
					unit: "パック",
					per: 600,
				},
				{
					label: "1/4カット",
					quantity: 1,
					unit: "パック",
					per: 300,
				},
			]),
			unitWeights: [
				{ unit: "枚", grams: 50, approximate: true },
				{ unit: "玉", grams: 1200, approximate: true },
			],
		}),
		entry({
			id: "spinach",
			name: "ほうれん草",
			aliases: ["ほうれん草", "ほうれんそう", "ホウレンソウ"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1束", quantity: 1, unit: "束", per: 200 },
			]),
			unitWeights: [{ unit: "束", grams: 200, approximate: true }],
		}),
		entry({
			id: "tomato",
			name: "トマト",
			aliases: ["トマト"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1個", quantity: 1, unit: "個", per: 1 },
				{
					label: "1パック(3個)",
					quantity: 1,
					unit: "パック",
					per: 3,
				},
			]),
			unitWeights: [{ unit: "個", grams: 200, approximate: true }],
		}),
		entry({
			id: "cherry-tomato",
			name: "ミニトマト",
			aliases: ["ミニトマト", "プチトマト"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{
					label: "1パック",
					quantity: 1,
					unit: "パック",
					per: 12,
				},
			]),
			// 出典を確認できていない（1個10〜15g）。
			unitWeights: [{ unit: "個", grams: 12, approximate: true }],
		}),
		entry({
			id: "bell-pepper",
			name: "パプリカ",
			aliases: ["パプリカ", "パプリカ(赤)", "赤パプリカ"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1個", quantity: 1, unit: "個", per: 150 },
			]),
			unitWeights: [{ unit: "個", grams: 150, approximate: true }],
		}),
		entry({
			id: "green-pepper",
			name: "ピーマン",
			aliases: ["ピーマン"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1袋(5個)", quantity: 1, unit: "袋", per: 5 },
			]),
			unitWeights: [{ unit: "個", grams: 35, approximate: true }],
		}),
		entry({
			id: "eggplant",
			name: "なす",
			aliases: ["なす", "ナス", "茄子"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1本", quantity: 1, unit: "本", per: 1 },
				{ label: "1袋(3本)", quantity: 1, unit: "袋", per: 3 },
			]),
			unitWeights: [{ unit: "本", grams: 80, approximate: true }],
		}),
		entry({
			id: "cucumber",
			name: "きゅうり",
			aliases: ["きゅうり", "キュウリ", "胡瓜"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1本", quantity: 1, unit: "本", per: 1 },
				{ label: "1袋(3本)", quantity: 1, unit: "袋", per: 3 },
			]),
			unitWeights: [{ unit: "本", grams: 100, approximate: true }],
		}),
		entry({
			id: "long-onion",
			name: "長ねぎ",
			aliases: ["長ねぎ", "長ネギ", "長葱", "白ねぎ", "白ネギ", "白葱"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1本", quantity: 1, unit: "本", per: 1 },
				{ label: "1束(3本)", quantity: 1, unit: "束", per: 3 },
			]),
			unitWeights: [{ unit: "本", grams: 100, approximate: true }],
		}),
		entry({
			id: "green-onion",
			name: "細ねぎ",
			aliases: [
				"細ねぎ",
				"細ねぎ(刻み)",
				"小ねぎ",
				"万能ねぎ",
				"青ねぎ",
				"刻みねぎ",
			],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1束", quantity: 1, unit: "束", per: 100 },
			]),
		}),
		entry({
			id: "garlic",
			name: "にんにく",
			aliases: ["にんにく", "ニンニク", "大蒜"],
			stockUnitCode: "g",
			unitWeights: [
				{ unit: "片", grams: 8, approximate: true },
				{ unit: "かけ", grams: 8, approximate: true },
			],
		}),
		entry({
			id: "ginger",
			name: "しょうが",
			aliases: ["しょうが", "生姜", "ショウガ"],
			stockUnitCode: "g",
			unitWeights: [
				{ unit: "片", grams: 12, approximate: true },
				{ unit: "かけ", grams: 12, approximate: true },
			],
		}),
		entry({
			id: "lemon",
			name: "レモン",
			aliases: ["レモン"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1個", quantity: 1, unit: "個", per: 1 },
			]),
			// 出典を確認できていない。
			unitWeights: [{ unit: "個", grams: 120, approximate: true }],
		}),
		entry({
			id: "perilla",
			name: "大葉",
			aliases: ["大葉", "しそ", "青じそ", "シソ"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{
					label: "1パック(10枚)",
					quantity: 1,
					unit: "パック",
					per: 10,
				},
			]),
			// 出典を確認できていない（1枚約1g）。
			unitWeights: [{ unit: "枚", grams: 1, approximate: true }],
		}),
		entry({
			id: "shimeji",
			name: "しめじ",
			aliases: ["しめじ", "シメジ"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{
					label: "1パック",
					quantity: 1,
					unit: "パック",
					per: 100,
				},
			]),
			unitWeights: [{ unit: "パック", grams: 100, approximate: true }],
		}),
		entry({
			id: "eringi",
			name: "エリンギ",
			aliases: ["エリンギ"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{
					label: "1パック",
					quantity: 1,
					unit: "パック",
					per: 100,
				},
			]),
			// 1本は約50g、1パックは約100g。
			unitWeights: [
				{ unit: "本", grams: 50, approximate: true },
				{ unit: "パック", grams: 100, approximate: true },
			],
		}),
		entry({
			id: "kimchi",
			name: "キムチ",
			aliases: ["キムチ", "白菜キムチ"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{
					label: "200gパック",
					quantity: 1,
					unit: "パック",
					per: 200,
				},
				{
					label: "300gパック",
					quantity: 1,
					unit: "パック",
					per: 300,
				},
			]),
			categoryId: "chilled",
		}),
		entry({
			id: "daikon",
			name: "大根",
			aliases: ["大根", "だいこん", "ダイコン"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1/2本", quantity: 0.5, unit: "本", per: 1000 },
				{ label: "1本", quantity: 1, unit: "本", per: 1000 },
			]),
			// 出典によって、1000〜1200g。
			unitWeights: [{ unit: "本", grams: 1000, approximate: true }],
		}),
		entry({
			id: "napa-cabbage",
			name: "白菜",
			aliases: ["白菜", "はくさい", "ハクサイ"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{
					label: "1/4カット",
					quantity: 1,
					unit: "パック",
					per: 500,
				},
				{
					label: "1/2カット",
					quantity: 1,
					unit: "パック",
					per: 1000,
				},
			]),
			// 出典によって、2000〜2800g（1玉）。
			unitWeights: [{ unit: "玉", grams: 2000, approximate: true }],
		}),
		entry({
			id: "bean-sprouts",
			name: "もやし",
			aliases: ["もやし", "モヤシ"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1袋(200g)", quantity: 1, unit: "袋", per: 200 },
			]),
			// 出典によって、200〜250g。
			unitWeights: [{ unit: "袋", grams: 200, approximate: true }],
		}),
		entry({
			id: "broccoli",
			name: "ブロッコリー",
			aliases: ["ブロッコリー"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1株", quantity: 1, unit: "株", per: 250 },
			]),
			// 出典によって、200〜300g。
			unitWeights: [{ unit: "株", grams: 250, approximate: true }],
		}),
		entry({
			id: "lettuce",
			name: "レタス",
			aliases: ["レタス"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1玉", quantity: 1, unit: "玉", per: 400 },
			]),
			// 1玉が約400g、1枚が約30g（ユーザー提供の換算表）。
			unitWeights: [
				{ unit: "玉", grams: 400, approximate: true },
				{ unit: "枚", grams: 30, approximate: true },
			],
		}),
		entry({
			id: "sweet-potato",
			name: "さつまいも",
			aliases: ["さつまいも", "サツマイモ", "さつま芋"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1本", quantity: 1, unit: "本", per: 200 },
				{ label: "1袋", quantity: 1, unit: "袋", per: 500 },
			]),
			unitWeights: [{ unit: "本", grams: 200, approximate: true }],
		}),
		entry({
			id: "kabocha",
			name: "かぼちゃ",
			aliases: ["かぼちゃ", "カボチャ", "南瓜"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{
					label: "1/4カット",
					quantity: 1,
					unit: "パック",
					per: 300,
				},
			]),
			// 1/4個が、約300〜325g。
			unitWeights: [{ unit: "玉", grams: 1250, approximate: true }],
		}),
		entry({
			id: "burdock",
			name: "ごぼう",
			aliases: ["ごぼう", "ゴボウ", "牛蒡"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1袋(2本)", quantity: 1, unit: "袋", per: 200 },
			]),
			// 出典によって、150〜180g。
			unitWeights: [{ unit: "本", grams: 180, approximate: true }],
		}),
		entry({
			id: "lotus-root",
			name: "れんこん",
			aliases: ["れんこん", "レンコン", "蓮根"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{
					label: "1パック",
					quantity: 1,
					unit: "パック",
					per: 200,
				},
			]),
			unitWeights: [{ unit: "節", grams: 200, approximate: true }],
		}),
		entry({
			id: "enoki",
			name: "えのき",
			aliases: ["えのき", "えのきだけ", "エノキ"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1袋(200g)", quantity: 1, unit: "袋", per: 200 },
			]),
			// 出典によって、100〜200g。
			unitWeights: [{ unit: "袋", grams: 200, approximate: true }],
		}),
		entry({
			id: "shiitake",
			name: "しいたけ",
			aliases: ["しいたけ", "椎茸", "シイタケ"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{
					label: "1パック(6個)",
					quantity: 1,
					unit: "パック",
					per: 100,
				},
			]),
			unitWeights: [{ unit: "個", grams: 15, approximate: true }],
		}),
		entry({
			id: "maitake",
			name: "まいたけ",
			aliases: ["まいたけ", "舞茸", "マイタケ"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{
					label: "1パック",
					quantity: 1,
					unit: "パック",
					per: 100,
				},
			]),
			unitWeights: [{ unit: "パック", grams: 100, approximate: true }],
		}),
		entry({
			id: "red-onion",
			name: "紫玉ねぎ",
			aliases: ["紫玉ねぎ", "赤玉ねぎ"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1個", quantity: 1, unit: "個", per: 1 },
			]),
			unitWeights: [{ unit: "個", grams: 200, approximate: true }],
		}),
		entry({
			id: "komatsuna",
			name: "小松菜",
			aliases: ["小松菜", "こまつな"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1束", quantity: 1, unit: "束", per: 200 },
			]),
			// 束は、出典によって200〜300g。
			unitWeights: [
				{ unit: "株", grams: 30, approximate: true },
				{ unit: "束", grams: 200, approximate: true },
			],
		}),
		entry({
			id: "mizuna",
			name: "水菜",
			aliases: ["水菜", "みずな"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1袋", quantity: 1, unit: "袋", per: 200 },
			]),
			unitWeights: [{ unit: "株", grams: 30, approximate: true }],
		}),
		entry({
			id: "bok-choy",
			name: "チンゲン菜",
			aliases: ["チンゲン菜", "青梗菜", "チンゲンサイ"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1袋(2株)", quantity: 1, unit: "袋", per: 200 },
			]),
			// 出典によって、40〜100g。
			unitWeights: [{ unit: "株", grams: 100, approximate: true }],
		}),
		entry({
			id: "garlic-chives",
			name: "ニラ",
			aliases: ["ニラ", "韮"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1束", quantity: 1, unit: "束", per: 100 },
			]),
			unitWeights: [{ unit: "束", grams: 100, approximate: true }],
		}),
		entry({
			id: "shungiku",
			name: "春菊",
			aliases: ["春菊", "しゅんぎく"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1袋", quantity: 1, unit: "袋", per: 150 },
			]),
			unitWeights: [{ unit: "株", grams: 20, approximate: true }],
		}),
		entry({
			id: "sunny-lettuce",
			name: "サニーレタス",
			aliases: ["サニーレタス"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1玉", quantity: 1, unit: "玉", per: 300 },
			]),
			unitWeights: [
				{ unit: "玉", grams: 300, approximate: true },
				{ unit: "枚", grams: 40, approximate: true },
			],
		}),
		entry({
			id: "pea-sprouts",
			name: "豆苗",
			aliases: ["豆苗", "とうみょう"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1袋", quantity: 1, unit: "袋", per: 100 },
			]),
			unitWeights: [{ unit: "袋", grams: 100, approximate: true }],
		}),
		entry({
			id: "asparagus",
			name: "アスパラガス",
			aliases: ["アスパラガス", "アスパラ"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1束(5本)", quantity: 1, unit: "束", per: 5 },
			]),
			unitWeights: [{ unit: "本", grams: 20, approximate: true }],
		}),
		entry({
			id: "okra",
			name: "オクラ",
			aliases: ["オクラ"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1袋(8本)", quantity: 1, unit: "袋", per: 8 },
			]),
			unitWeights: [{ unit: "本", grams: 10, approximate: true }],
		}),
		entry({
			id: "zucchini",
			name: "ズッキーニ",
			aliases: ["ズッキーニ"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1本", quantity: 1, unit: "本", per: 1 },
			]),
			unitWeights: [{ unit: "本", grams: 150, approximate: true }],
		}),
		entry({
			id: "bitter-melon",
			name: "ゴーヤ",
			aliases: ["ゴーヤ", "ゴーヤー", "にがうり"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1本", quantity: 1, unit: "本", per: 1 },
			]),
			// 出典未確認（売り場でよく見る大きさ）。
			unitWeights: [{ unit: "本", grams: 250, approximate: true }],
		}),
		entry({
			id: "celery",
			name: "セロリ",
			aliases: ["セロリ"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1本", quantity: 1, unit: "本", per: 1 },
			]),
			unitWeights: [{ unit: "本", grams: 100, approximate: true }],
		}),
		entry({
			id: "cauliflower",
			name: "カリフラワー",
			aliases: ["カリフラワー"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1個", quantity: 1, unit: "個", per: 500 },
			]),
			unitWeights: [{ unit: "個", grams: 500, approximate: true }],
		}),
		entry({
			id: "turnip",
			name: "かぶ",
			aliases: ["かぶ", "蕪"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1束(3個)", quantity: 1, unit: "束", per: 3 },
			]),
			unitWeights: [{ unit: "個", grams: 80, approximate: true }],
		}),
		entry({
			id: "taro",
			name: "里芋",
			aliases: ["里芋", "さといも"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1袋(6個)", quantity: 1, unit: "袋", per: 6 },
			]),
			// 出典未確認（売り場でよく見る大きさ）。
			unitWeights: [{ unit: "個", grams: 50, approximate: true }],
		}),
		entry({
			id: "nagaimo",
			name: "長芋",
			aliases: ["長芋", "長いも", "ながいも"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "300gパック", quantity: 1, unit: "パック", per: 300 },
			]),
		}),
		entry({
			id: "corn",
			name: "とうもろこし",
			aliases: ["とうもろこし"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1本", quantity: 1, unit: "本", per: 1 },
			]),
			unitWeights: [{ unit: "本", grams: 200, approximate: true }],
		}),
		entry({
			id: "green-beans",
			name: "いんげん",
			aliases: ["いんげん", "さやいんげん"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1袋", quantity: 1, unit: "袋", per: 100 },
			]),
			unitWeights: [{ unit: "本", grams: 7, approximate: true }],
		}),
		entry({
			id: "snap-peas",
			name: "スナップえんどう",
			aliases: ["スナップえんどう"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1袋", quantity: 1, unit: "袋", per: 100 },
			]),
			unitWeights: [{ unit: "個", grams: 5, approximate: true }],
		}),
		entry({
			id: "snow-peas",
			name: "絹さや",
			aliases: ["絹さや", "さやえんどう"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1パック", quantity: 1, unit: "パック", per: 50 },
			]),
			unitWeights: [{ unit: "枚", grams: 3, approximate: true }],
		}),
		entry({
			id: "edamame",
			name: "枝豆",
			aliases: ["枝豆", "えだまめ"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1袋", quantity: 1, unit: "袋", per: 250 },
			]),
		}),
		entry({
			id: "myoga",
			name: "みょうが",
			aliases: ["みょうが", "茗荷"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1パック(3個)", quantity: 1, unit: "パック", per: 3 },
			]),
			unitWeights: [{ unit: "個", grams: 15, approximate: true }],
		}),
		entry({
			id: "shishito",
			name: "ししとう",
			aliases: ["ししとう", "獅子唐"],
			stockUnitCode: "count",
			presets: presetsFor("count", [
				{ label: "1パック(10本)", quantity: 1, unit: "パック", per: 10 },
			]),
			unitWeights: [{ unit: "本", grams: 5, approximate: true }],
		}),
		entry({
			id: "mushroom",
			name: "マッシュルーム",
			aliases: ["マッシュルーム"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1パック", quantity: 1, unit: "パック", per: 100 },
			]),
			// 出典未確認（売り場でよく見る大きさ）。
			unitWeights: [{ unit: "個", grams: 15, approximate: true }],
		}),
		entry({
			id: "nameko",
			name: "なめこ",
			aliases: ["なめこ"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "1袋", quantity: 1, unit: "袋", per: 100 },
			]),
		}),
		entry({
			id: "boiled-bamboo-shoot",
			name: "たけのこ水煮",
			aliases: ["たけのこ水煮", "たけのこの水煮", "筍水煮"],
			stockUnitCode: "g",
			presets: presetsFor("g", [
				{ label: "150g袋", quantity: 1, unit: "袋", per: 150 },
			]),
			categoryId: "chilled",
		}),
	]);
