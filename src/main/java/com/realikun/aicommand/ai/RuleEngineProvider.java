package com.realikun.aicommand.ai;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.realikun.aicommand.AICommandMod;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 本地规则引擎 v2 — 支持中文数字/量词，覆盖 100+ 物品、50+ 状态效果、30+ 实体、20+ 附魔。
 */
public class RuleEngineProvider implements AIProvider {
	private static final Gson GSON = new Gson();

	@Override public String getId() { return "rule_engine"; }
	@Override public String getDisplayName() { return "本地规则引擎"; }
	@Override public boolean isCloud() { return false; }
	@Override public List<String> getAvailableModels() { return List.of("rule_engine_v2"); }
	@Override public String getDefaultModel() { return "rule_engine_v2"; }

	@Override
	public CompletableFuture<String> generateCommand(String userInput, String systemPrompt) {
		String result = process(userInput);
		if (com.realikun.aicommand.config.AIConfig.getInstance().isLogRequests())
			AICommandMod.LOGGER.info("规则引擎: 输入={} 输出={}", userInput, result);
		return CompletableFuture.completedFuture(result);
	}

	// ============================================================
	//  中文数字解析
	// ============================================================

	private static final Map<Character, Integer> CN_NUM = Map.ofEntries(
		Map.entry('零', 0), Map.entry('一', 1), Map.entry('二', 2), Map.entry('三', 3),
		Map.entry('四', 4), Map.entry('五', 5), Map.entry('六', 6), Map.entry('七', 7),
		Map.entry('八', 8), Map.entry('九', 9), Map.entry('十', 10),
		Map.entry('百', 100), Map.entry('千', 1000), Map.entry('万', 10000)
	);
	private static final Pattern CN_NUMBER_PATTERN = Pattern.compile("[零一二三四五六七八九十百千万]+");

	/** 解析中文数字 → int。如 "六十四"→64, "一百二十三"→123, "三千"→3000 */
	private static int parseChineseNumeral(String text) {
		Matcher m = CN_NUMBER_PATTERN.matcher(text);
		if (!m.find()) return 1;
		String cn = m.group();
		if (cn.equals("十")) return 10;
		if (cn.length() == 1) {
			Integer v = CN_NUM.get(cn.charAt(0));
			return v != null && v < 10 ? v : 1;
		}

		int total = 0, section = 0;
		for (int i = 0; i < cn.length(); i++) {
			char c = cn.charAt(i);
			Integer val = CN_NUM.get(c);
			if (val == null) continue;
			if (val >= 10) {
				section = (section == 0 ? 1 : section) * val;
				total += section;
				section = 0;
			} else {
				section = val;
			}
		}
		total += section;
		return total > 0 ? total : 1;
	}

	// ============================================================
	//  量词解析
	// ============================================================

	/** 解析中文量词 → 数量。如 "一把"→1, "三个"→3, "一组"→64, "两堆"→128 */
	private static int extractQuantity(String text) {
		// 中文数字 + 量词: "三个", "六十四把", "一百二十个"
		Pattern qp = Pattern.compile("([零一二三四五六七八九十百千万]+|\\d+)\\s*([把个组堆打叠块条张只根颗])");
		Matcher qm = qp.matcher(text);
		if (qm.find()) {
			String numStr = qm.group(1);
			int num = numStr.matches("\\d+") ? Integer.parseInt(numStr) : parseChineseNumeral(numStr);
			String unit = qm.group(2);
			return switch (unit) {
				case "组", "堆", "叠" -> num * 64;
				case "打" -> num * 12;
				default -> num; // 把, 个, 块, 条, 张, 只, 根, 颗
			};
		}

		// 纯中文数字: "六十四", "一百"
		Matcher nm = CN_NUMBER_PATTERN.matcher(text);
		if (nm.find()) {
			return parseChineseNumeral(text);
		}

		// 阿拉伯数字: "64", "3"
		Pattern ap = Pattern.compile("(\\d+)\\s*[个把块条张只根颗]");
		Matcher am = ap.matcher(text);
		if (am.find()) return Integer.parseInt(am.group(1));

		// "所有"/"全部" → max safe
		if (text.contains("所有") || text.contains("全部")) return 6400;

		// 纯阿拉伯数字
		Pattern dp = Pattern.compile("\\b(\\d+)\\b");
		Matcher dm = dp.matcher(text);
		if (dm.find()) return Integer.parseInt(dm.group(1));

		return 1;
	}

	// ============================================================
	//  主处理
	// ============================================================

	private String process(String input) {
		String text = input.toLowerCase(Locale.ROOT).trim();

		String result;
		if ((result = tryItemGive(text)) != null) return result;
		if ((result = tryGameMode(text)) != null) return result;
		if ((result = tryTimeWeather(text)) != null) return result;
		if ((result = tryTeleport(text)) != null) return result;
		if ((result = tryEffect(text)) != null) return result;
		if ((result = tryEnchant(text)) != null) return result;
		if ((result = tryKillClear(text)) != null) return result;
		if ((result = trySummon(text)) != null) return result;
		if ((result = tryDifficulty(text)) != null) return result;
		if ((result = tryTitle(text)) != null) return result;
		if ((result = tryGamerule(text)) != null) return result;
		if ((result = tryXp(text)) != null) return result;
		if ((result = trySpawnpoint(text)) != null) return result;
		if ((result = trySay(text)) != null) return result;

		return errorResult("本地规则引擎无法理解此请求。\n\n支持的操作: 给予物品、切换模式、时间天气、传送、状态效果、附魔、召唤、杀怪清理、难度、标题、经验、游戏规则等。\n\n如需要更智能的AI，请切换到云端后端: /ai-config provider deepseek");
	}

	// ============================================================
	//  /give — 给予物品（大量别名 + 中文数字 + 量词）
	// ============================================================

	private String tryItemGive(String text) {
		if (!matchesAny(text, "给", "给予", "获取", "得到", "拿来", "要", "添加", "加", "刷", "拿", "给点", "来点", "来"))
			return null;

		int count = extractQuantity(text);
		if (count > 6400) count = 6400;
		if (count < 1) count = 1;

		String itemName = extractItemName(text);
		if (itemName == null || itemName.isBlank()) return null;

		String resolved = resolveItemAlias(itemName);
		return successResult("/give @p " + resolved + " " + count,
			"给你 " + count + " 个 " + itemName + " (" + resolved + ")");
	}

	/** 从文本中提取物品名 */
	private String extractItemName(String text) {
		// 去掉动作词和量词
		String cleaned = text.replaceAll("(?:给|给予|获取|得到|拿来|要|添加|加|刷|拿|给点|来点|来)(?:我|自己|一下)?", "");
		cleaned = cleaned.replaceAll("[零一二三四五六七八九十百千万]+\\s*[把个组堆打叠块条张只根颗]", "");
		cleaned = cleaned.replaceAll("\\d+\\s*[把个组堆打叠块条张只根颗]?", "");
		cleaned = cleaned.replaceAll("[把个组堆打叠块条张只根颗]", "");
		cleaned = cleaned.replaceAll("的", "");
		cleaned = cleaned.replaceAll("一些|一点|几个", "");
		cleaned = cleaned.replaceAll("^\\s+", "").trim();
		if (cleaned.isEmpty()) return null;
		return cleaned;
	}

	// ============================================================
	//  物品别名表（200+）
	// ============================================================

	private String resolveItemAlias(String name) {
		// 标准化：去空格，去"的"
		String n = name.replace(" ", "_").replace("的", "").toLowerCase(Locale.ROOT);

		return ITEM_ALIASES.getOrDefault(n, n);
	}

	private static final Map<String, String> ITEM_ALIASES = new HashMap<>();
	static {
		// 矿石与基础材料
		put("钻石", "diamond"); put("钻石块", "diamond_block");
		put("铁锭", "iron_ingot"); put("铁块", "iron_block");
		put("金锭", "gold_ingot"); put("金块", "gold_block");
		put("绿宝石", "emerald"); put("绿宝石块", "emerald_block");
		put("青金石", "lapis_lazuli"); put("青金石块", "lapis_block");
		put("红石", "redstone"); put("红石块", "redstone_block");
		put("煤炭", "coal"); put("煤炭块", "coal_block");
		put("下界合金锭", "netherite_ingot"); put("下界合金块", "netherite_block");
		put("下界合金碎片", "netherite_scrap");
		put("下界石英", "quartz"); put("石英块", "quartz_block");
		put("铜锭", "copper_ingot"); put("铜块", "copper_block");
		put("紫水晶碎片", "amethyst_shard"); put("紫水晶块", "amethyst_block");
		put("远古残骸", "ancient_debris");
		put("黑曜石", "obsidian"); put("哭泣黑曜石", "crying_obsidian");
		put("基岩", "bedrock"); put("命令方块", "command_block");

		// 武器
		put("钻石剑", "diamond_sword"); put("钻石镐", "diamond_pickaxe"); put("钻石斧", "diamond_axe");
		put("钻石铲", "diamond_shovel"); put("钻石锄", "diamond_hoe");
		put("铁剑", "iron_sword"); put("铁镐", "iron_pickaxe"); put("铁斧", "iron_axe");
		put("金剑", "golden_sword"); put("金镐", "golden_pickaxe");
		put("下界合金剑", "netherite_sword"); put("下界合金镐", "netherite_pickaxe");
		put("下界合金斧", "netherite_axe"); put("下界合金铲", "netherite_shovel");
		put("石剑", "stone_sword"); put("石镐", "stone_pickaxe");
		put("木剑", "wooden_sword"); put("木镐", "wooden_pickaxe");
		put("弓", "bow"); put("弩", "crossbow"); put("三叉戟", "trident");
		put("盾牌", "shield");

		// 防具
		put("钻石头盔", "diamond_helmet"); put("钻石胸甲", "diamond_chestplate");
		put("钻石护腿", "diamond_leggings"); put("钻石靴子", "diamond_boots");
		put("铁头盔", "iron_helmet"); put("铁胸甲", "iron_chestplate");
		put("下界合金头盔", "netherite_helmet"); put("下界合金胸甲", "netherite_chestplate");
		put("鞘翅", "elytra"); put("金头盔", "golden_helmet");

		// 工具
		put("打火石", "flint_and_steel"); put("剪刀", "shears");
		put("钓鱼竿", "fishing_rod"); put("胡萝卜钓竿", "carrot_on_a_stick");
		put("拴绳", "lead"); put("命名牌", "name_tag");
		put("时钟", "clock"); put("指南针", "compass"); put("追溯指针", "recovery_compass");
		put("望远镜", "spyglass"); put("刷子", "brush");
		put("水桶", "water_bucket"); put("岩浆桶", "lava_bucket"); put("牛奶桶", "milk_bucket");
		put("空桶", "bucket"); put("熔岩桶", "lava_bucket");
		put("鞍", "saddle"); put("马铠", "iron_horse_armor"); put("钻石马铠", "diamond_horse_armor");

		// 食物
		put("苹果", "apple"); put("金苹果", "golden_apple"); put("附魔金苹果", "enchanted_golden_apple");
		put("notch苹果", "enchanted_golden_apple"); put("面包", "bread");
		put("牛排", "cooked_beef"); put("熟牛排", "cooked_beef"); put("生牛排", "beef");
		put("猪肉", "cooked_porkchop"); put("熟猪肉", "cooked_porkchop"); put("生猪排", "porkchop");
		put("鸡肉", "cooked_chicken"); put("熟鸡肉", "cooked_chicken"); put("生鸡肉", "chicken");
		put("羊肉", "cooked_mutton"); put("熟羊肉", "cooked_mutton"); put("生羊肉", "mutton");
		put("兔肉", "cooked_rabbit"); put("鱼", "cooked_cod"); put("熟鱼", "cooked_cod"); put("生鱼", "cod");
		put("三文鱼", "cooked_salmon"); put("熟三文鱼", "cooked_salmon"); put("生三文鱼", "salmon");
		put("蛋糕", "cake"); put("曲奇", "cookie"); put("饼干", "cookie");
		put("南瓜派", "pumpkin_pie"); put("蘑菇煲", "mushroom_stew");
		put("胡萝卜", "carrot"); put("金胡萝卜", "golden_carrot");
		put("马铃薯", "potato"); put("烤马铃薯", "baked_potato"); put("毒马铃薯", "poisonous_potato");
		put("甜菜根", "beetroot"); put("甜菜汤", "beetroot_soup");
		put("西瓜", "melon_slice"); put("西瓜片", "melon_slice");
		put("浆果", "sweet_berries"); put("发光浆果", "glow_berries");
		put("腐肉", "rotten_flesh"); put("蜘蛛眼", "spider_eye");
		put("河豚", "pufferfish"); put("热带鱼", "tropical_fish");
		put("蜂蜜瓶", "honey_bottle"); put("迷之炖菜", "suspicious_stew");

		// 药水与投掷物
		put("药水", "potion"); put("喷溅药水", "splash_potion"); put("滞留药水", "lingering_potion");
		put("末影珍珠", "ender_pearl"); put("末影之眼", "eye_of_ender");
		put("经验瓶", "experience_bottle"); put("附魔瓶", "experience_bottle");
		put("雪球", "snowball"); put("鸡蛋", "egg"); put("蛋", "egg");
		put("火焰弹", "fire_charge");

		// 红石与科技
		put("活塞", "piston"); put("粘性活塞", "sticky_piston");
		put("发射器", "dispenser"); put("投掷器", "dropper");
		put("观察者", "observer"); put("漏斗", "hopper");
		put("音符盒", "note_block"); put("唱片机", "jukebox");
		put("TNT", "tnt"); put("tnt", "tnt"); put("雷管", "tnt"); put("炸药", "tnt");
		put("红石灯", "redstone_lamp"); put("红石火把", "redstone_torch");
		put("红石中继器", "repeater"); put("红石比较器", "comparator");
		put("阳光传感器", "daylight_detector"); put("绊线钩", "tripwire_hook");
		put("拉杆", "lever"); put("按钮", "stone_button"); put("压力板", "stone_pressure_plate");

		// 装饰与建材
		put("玻璃", "glass"); put("玻璃板", "glass_pane");
		put("白色玻璃", "white_stained_glass"); put("黑色玻璃", "black_stained_glass");
		put("萤石", "glowstone"); put("萤石块", "glowstone");
		put("海晶灯", "sea_lantern"); put("灯笼", "lantern"); put("灵魂灯笼", "soul_lantern");
		put("火把", "torch"); put("灵魂火把", "soul_torch");
		put("书架", "bookshelf"); put("附魔台", "enchanting_table");
		put("铁砧", "anvil"); put("锻造台", "smithing_table");
		put("砂轮", "grindstone"); put("切石机", "stonecutter");
		put("织布机", "loom"); put("制图台", "cartography_table");
		put("床", "white_bed"); put("白色床", "white_bed"); put("红色床", "red_bed");
		put("箱子", "chest"); put("末影箱", "ender_chest");
		put("工作台", "crafting_table"); put("熔炉", "furnace"); put("高炉", "blast_furnace");
		put("烟熏炉", "smoker"); put("酿造台", "brewing_stand");
		put("信标", "beacon"); put("潮涌核心", "conduit");
		put("不死图腾", "totem_of_undying"); put("图腾", "totem_of_undying");

		// 植物与种子
		put("小麦种子", "wheat_seeds"); put("小麦", "wheat");
		put("南瓜种子", "pumpkin_seeds"); put("南瓜", "pumpkin");
		put("西瓜种子", "melon_seeds"); put("西瓜", "melon");
		put("甜菜种子", "beetroot_seeds"); put("可可豆", "cocoa_beans");
		put("甘蔗", "sugar_cane"); put("竹子", "bamboo");
		put("海带", "kelp"); put("海草", "seagrass");
		put("橡树树苗", "oak_sapling"); put("白桦树苗", "birch_sapling"); put("云杉树苗", "spruce_sapling");
		put("樱花树苗", "cherry_sapling"); put("深色橡树树苗", "dark_oak_sapling");
		put("丛林树苗", "jungle_sapling"); put("金合欢树苗", "acacia_sapling");
		put("红树胎生苗", "mangrove_propagule");
		put("花", "dandelion"); put("蒲公英", "dandelion"); put("虞美人", "poppy");
		put("玫瑰花", "rose_bush"); put("丁香", "lilac"); put("牡丹", "peony"); put("向日葵", "sunflower");
		put("骨头", "bone"); put("骨粉", "bone_meal");

		// 染料
		put("白色染料", "white_dye"); put("黑色染料", "black_dye");
		put("红色染料", "red_dye"); put("绿色染料", "green_dye"); put("蓝色染料", "blue_dye");
		put("黄色染料", "yellow_dye"); put("紫色染料", "purple_dye"); put("粉色染料", "pink_dye");
		put("墨囊", "ink_sac"); put("荧光墨囊", "glow_ink_sac");

		// 生物掉落
		put("火药", "gunpowder"); put("线", "string"); put("羽毛", "feather");
		put("皮革", "leather"); put("兔子皮", "rabbit_hide");
		put("粘液球", "slime_ball"); put("岩浆膏", "magma_cream");
		put("烈焰棒", "blaze_rod"); put("烈焰粉", "blaze_powder");
		put("恶魂之泪", "ghast_tear"); put("幻翼膜", "phantom_membrane");
		put("海晶碎片", "prismarine_shard"); put("海晶砂砾", "prismarine_crystals");
		put("鹦鹉螺壳", "nautilus_shell"); put("海洋之心", "heart_of_the_sea");
		put("三叉戟", "trident"); put("鹦鹉", "parrot_spawn_egg");

		// 怪物蛋
		put("僵尸蛋", "zombie_spawn_egg"); put("骷髅蛋", "skeleton_spawn_egg");
		put("苦力怕蛋", "creeper_spawn_egg"); put("蜘蛛蛋", "spider_spawn_egg");
		put("村民蛋", "villager_spawn_egg"); put("末影人蛋", "enderman_spawn_egg");
		put("猪蛋", "pig_spawn_egg"); put("牛蛋", "cow_spawn_egg"); put("羊蛋", "sheep_spawn_egg");
		put("鸡", "chicken"); // 单独'鸡'指物品而非实体
	}

	private static void put(String alias, String itemId) {
		ITEM_ALIASES.put(alias, itemId);
	}

	// ============================================================
	//  游戏模式
	// ============================================================

	private String tryGameMode(String text) {
		String mode = null;
		if (matchesAny(text, "创造", "creative", "创造模式")) mode = "creative";
		else if (matchesAny(text, "生存", "survival", "生存模式")) mode = "survival";
		else if (matchesAny(text, "冒险", "adventure", "冒险模式")) mode = "adventure";
		else if (matchesAny(text, "旁观", "spectator", "旁观模式", "观察者模式")) mode = "spectator";

		if (mode == null) return null;
		return successResult("/gamemode " + mode + " @p", "切换 @p 到 " + mode + " 模式");
	}

	// ============================================================
	//  时间天气
	// ============================================================

	private String tryTimeWeather(String text) {
		if (matchesAny(text, "白天", "天亮", "day", "日出", "早晨", "早上")) return successResult("/time set 1000", "时间 → 白天");
		if (matchesAny(text, "黑夜", "晚上", "night", "夜晚", "天黑")) return successResult("/time set 13000", "时间 → 黑夜");
		if (matchesAny(text, "中午", "noon", "正午")) return successResult("/time set 6000", "时间 → 正午");
		if (matchesAny(text, "午夜", "midnight", "半夜", "深夜")) return successResult("/time set 18000", "时间 → 午夜");
		if (matchesAny(text, "日出", "sunrise")) return successResult("/time set 23000", "时间 → 日出");
		if (matchesAny(text, "日落", "sunset", "黄昏")) return successResult("/time set 12000", "时间 → 日落");

		if (matchesAny(text, "晴天", "放晴", "不下雨", "停雨", "天晴", "clear")) return successResult("/weather clear 6000", "天气 → 晴天");
		if (matchesAny(text, "下雨", "雨天", "rain") && !matchesAny(text, "停雨", "不下", "雷")) return successResult("/weather rain 6000", "天气 → 雨天");
		if (matchesAny(text, "雷雨", "雷暴", "打雷", "thunder", "雷阵雨")) return successResult("/weather thunder 6000", "天气 → 雷雨");

		return null;
	}

	// ============================================================
	//  传送
	// ============================================================

	private String tryTeleport(String text) {
		if (!matchesAny(text, "传送", "tp", "teleport", "去", "前往", "瞬移")) return null;

		Pattern p = Pattern.compile("(-?\\d+(?:\\.\\d+)?)\\s+(-?\\d+(?:\\.\\d+)?)\\s+(-?\\d+(?:\\.\\d+)?)");
		Matcher m = p.matcher(text);
		if (m.find()) {
			String x = m.group(1), y = m.group(2), z = m.group(3);
			return successResult("/tp @p " + x + " " + y + " " + z,
				"传送 @p → (" + x + ", " + y + ", " + z + ")");
		}

		Pattern p2 = Pattern.compile("(?:到|去)\\s*([A-Za-z_][A-Za-z0-9_]{2,15})");
		Matcher m2 = p2.matcher(text);
		if (m2.find()) {
			return successResult("/tp @p " + m2.group(1), "传送 @p → " + m2.group(1));
		}
		return null;
	}

	// ============================================================
	//  状态效果（40+效果关键词）
	// ============================================================

	private static final Map<String, String[]> EFFECT_MAP = new LinkedHashMap<>();
	static {
		addEffect("速度|加速|speed|跑得快", "minecraft:speed");
		addEffect("缓慢|slowness|减速|走不动", "minecraft:slowness");
		addEffect("急迫|haste|挖掘|挖矿|挖得快", "minecraft:haste");
		addEffect("挖掘疲劳|mining_fatigue|挖不动", "minecraft:mining_fatigue");
		addEffect("力量|strength|攻击力|伤害|damage", "minecraft:strength");
		addEffect("瞬间治疗|healing|heal|治疗|回满", "minecraft:instant_health");
		addEffect("瞬间伤害|harming|harm", "minecraft:instant_damage");
		addEffect("跳跃|jump|跳得高", "minecraft:jump_boost");
		addEffect("反胃|nausea|恶心|想吐|晕", "minecraft:nausea");
		addEffect("生命恢复|回血|regen|regeneration", "minecraft:regeneration");
		addEffect("抗性|resistance|防御|护甲|抗揍", "minecraft:resistance");
		addEffect("防火|抗火|fire_resistance|不怕火", "minecraft:fire_resistance");
		addEffect("水下呼吸|water_breathing|水下", "minecraft:water_breathing");
		addEffect("隐身|invisibility|看不见", "minecraft:invisibility");
		addEffect("失明|blindness|致盲|瞎", "minecraft:blindness");
		addEffect("夜视|night_vision|夜视仪|看得清", "minecraft:night_vision");
		addEffect("饥饿|hunger|饿", "minecraft:hunger");
		addEffect("虚弱|weakness|没力气|软", "minecraft:weakness");
		addEffect("中毒|poison|poisoned|毒", "minecraft:poison");
		addEffect("凋零|wither|凋谢", "minecraft:wither");
		addEffect("生命提升|health_boost|加血|血量", "minecraft:health_boost");
		addEffect("伤害吸收|absorption|吸收|金心", "minecraft:absorption");
		addEffect("饱和|saturation|饱腹", "minecraft:saturation");
		addEffect("发光|glowing|glow|轮廓", "minecraft:glowing");
		addEffect("漂浮|levitation|上升|飞天", "minecraft:levitation");
		addEffect("幸运|luck|好运", "minecraft:luck");
		addEffect("霉运|unluck|坏运气", "minecraft:unluck");
		addEffect("缓降|slow_falling|飘落|降落", "minecraft:slow_falling");
		addEffect("海豚恩惠|dolphin|dolphins_grace", "minecraft:dolphins_grace");
		addEffect("黑暗|darkness|漆黑|黑", "minecraft:darkness");
		addEffect("不祥之兆|bad_omen", "minecraft:bad_omen");
		addEffect("村庄英雄|hero_of_the_village|hero", "minecraft:hero_of_the_village");
		addEffect("袭击之兆|raid_omen", "minecraft:raid_omen");
		addEffect("试炼之兆|trial_omen", "minecraft:trial_omen");
		addEffect("盘丝|weaving|蜘蛛网", "minecraft:weaving");
		addEffect("蓄风|wind_charged|风", "minecraft:wind_charged");
		addEffect("渗浆|oozing|史莱姆", "minecraft:oozing");
		addEffect("寄生|infested|蠹虫", "minecraft:infested");
	}

	private static void addEffect(String keywords, String effectId) {
		for (String kw : keywords.split("\\|")) {
			EFFECT_MAP.put(kw, new String[]{effectId, keywords});
		}
	}

	private String tryEffect(String text) {
		if (matchesAny(text, "清除效果", "清除药水", "移除效果", "去掉效果", "去除效果", "清效果")) {
			return successResult("/effect clear @p", "清除所有效果");
		}

		if (!matchesAny(text, "效果", "effect", "药水", "potion", "buff", "debuff", "状态")
			&& !containsAnyEffectKey(text)) return null;

		for (var entry : EFFECT_MAP.entrySet()) {
			if (text.contains(entry.getKey())) {
				String effectId = entry.getValue()[0];
				int level = extractLevel(text);
				int seconds = extractSeconds(text);

				return successResult(
					"/effect give @p " + effectId + " " + seconds + " " + level + " false",
					"给 @p " + effectId + " 等级" + (level + 1) + " (" + seconds + "秒)"
				);
			}
		}
		return null;
	}

	private boolean containsAnyEffectKey(String text) {
		for (String key : EFFECT_MAP.keySet()) {
			if (text.contains(key)) return true;
		}
		return false;
	}

	private int extractLevel(String text) {
		Pattern p = Pattern.compile("(\\d+)\\s*[级等級]");
		Matcher m = p.matcher(text);
		int level = m.find() ? Integer.parseInt(m.group(1)) - 1 : 0;
		if (level < 0) level = 0;
		if (level > 255) level = 255;
		return level;
	}

	private int extractSeconds(String text) {
		// "60秒" / "一分钟" / "两分钟"
		if (text.contains("永久") || text.contains("无限") || text.contains("infinite")) return 999999;
		Pattern p = Pattern.compile("(\\d+)\\s*秒");
		Matcher m = p.matcher(text);
		if (m.find()) return Integer.parseInt(m.group(1));
		if (matchesAny(text, "一分钟", "1分钟")) return 60;
		if (matchesAny(text, "两分钟", "二分钟", "2分钟")) return 120;
		if (matchesAny(text, "五分钟", "5分钟")) return 300;
		return 30;
	}

	// ============================================================
	//  附魔
	// ============================================================

	private static final Map<String, String> ENCHANT_MAP = new LinkedHashMap<>();
	static {
		ENCHANT_MAP.put("保护|protection|prot", "minecraft:protection");
		ENCHANT_MAP.put("火焰保护|fire_protection|防火", "minecraft:fire_protection");
		ENCHANT_MAP.put("摔落保护|feather_falling|羽落|轻羽", "minecraft:feather_falling");
		ENCHANT_MAP.put("爆炸保护|blast_protection|防爆", "minecraft:blast_protection");
		ENCHANT_MAP.put("弹射物保护|projectile_protection|防弹", "minecraft:projectile_protection");
		ENCHANT_MAP.put("水下呼吸|respiration|水下", "minecraft:respiration");
		ENCHANT_MAP.put("深海探索|aqua_affinity|水下挖掘", "minecraft:aqua_affinity");
		ENCHANT_MAP.put("荆棘|thorns|反伤", "minecraft:thorns");
		ENCHANT_MAP.put("灵魂疾行|soul_speed|灵魂", "minecraft:soul_speed");
		ENCHANT_MAP.put("迅捷潜行|swift_sneak|快潜", "minecraft:swift_sneak");
		ENCHANT_MAP.put("锋利|sharpness|sharp|伤害", "minecraft:sharpness");
		ENCHANT_MAP.put("亡灵杀手|smite|杀亡灵", "minecraft:smite");
		ENCHANT_MAP.put("节肢杀手|bane_of_arthropods|杀虫子|杀虫", "minecraft:bane_of_arthropods");
		ENCHANT_MAP.put("击退|knockback|kb", "minecraft:knockback");
		ENCHANT_MAP.put("火焰附加|fire_aspect|火焰|着火", "minecraft:fire_aspect");
		ENCHANT_MAP.put("抢夺|looting|loot|多掉", "minecraft:looting");
		ENCHANT_MAP.put("效率|efficiency|eff|快挖", "minecraft:efficiency");
		ENCHANT_MAP.put("精准采集|silk_touch|silk|不毁", "minecraft:silk_touch");
		ENCHANT_MAP.put("时运|fortune|fort|幸运|多掉矿", "minecraft:fortune");
		ENCHANT_MAP.put("耐久|unbreaking|unb|不坏", "minecraft:unbreaking");
		ENCHANT_MAP.put("经验修补|mending|修补|自动修", "minecraft:mending");
		ENCHANT_MAP.put("横扫|sweeping_edge|sweeping|群伤", "minecraft:sweeping_edge");
		ENCHANT_MAP.put("力量|power|强弓", "minecraft:power");
		ENCHANT_MAP.put("冲击|punch|击退箭", "minecraft:punch");
		ENCHANT_MAP.put("火矢|flame|火箭|着火箭", "minecraft:flame");
		ENCHANT_MAP.put("无限|infinity|无限箭", "minecraft:infinity");
		ENCHANT_MAP.put("忠诚|loyalty|回来", "minecraft:loyalty");
		ENCHANT_MAP.put("引雷|channeling|闪电|雷劈", "minecraft:channeling");
		ENCHANT_MAP.put("激流|riptide|冲刺", "minecraft:riptide");
		ENCHANT_MAP.put("穿刺|impaling|刺", "minecraft:impaling");
		ENCHANT_MAP.put("多重射击|multishot|三连发|多发", "minecraft:multishot");
		ENCHANT_MAP.put("穿透|piercing|穿", "minecraft:piercing");
		ENCHANT_MAP.put("快速装填|quick_charge|快装|快射", "minecraft:quick_charge");
	}

	private String tryEnchant(String text) {
		if (!matchesAny(text, "附魔", "enchant")) return null;

		for (var entry : ENCHANT_MAP.entrySet()) {
			for (String kw : entry.getKey().split("\\|")) {
				if (text.contains(kw)) {
					int level = extractLevel(text);
					if (level == 0 && !text.contains("0级") && !text.contains("0等級")) level = 1;
					return successResult("/enchant @p " + entry.getValue() + " " + level,
						"附魔: " + entry.getValue() + " " + level + "级");
				}
			}
		}
		return null;
	}

	// ============================================================
	//  杀怪 / 清背包
	// ============================================================

	private static final Map<String, String> MOB_MAP = new LinkedHashMap<>();
	static {
		MOB_MAP.put("僵尸|zombie", "minecraft:zombie");
		MOB_MAP.put("骷髅|skeleton|小白", "minecraft:skeleton");
		MOB_MAP.put("苦力怕|creeper|爬行者|jj怪", "minecraft:creeper");
		MOB_MAP.put("蜘蛛|spider", "minecraft:spider");
		MOB_MAP.put("洞穴蜘蛛|cave_spider", "minecraft:cave_spider");
		MOB_MAP.put("末影人|enderman|小黑", "minecraft:enderman");
		MOB_MAP.put("末影螨|endermite", "minecraft:endermite");
		MOB_MAP.put("蠹虫|silverfish", "minecraft:silverfish");
		MOB_MAP.put("史莱姆|slime", "minecraft:slime");
		MOB_MAP.put("岩浆怪|magma_cube", "minecraft:magma_cube");
		MOB_MAP.put("烈焰人|blaze", "minecraft:blaze");
		MOB_MAP.put("恶魂|ghast", "minecraft:ghast");
		MOB_MAP.put("凋零骷髅|wither_skeleton", "minecraft:wither_skeleton");
		MOB_MAP.put("幻翼|phantom", "minecraft:phantom");
		MOB_MAP.put("溺尸|drowned", "minecraft:drowned");
		MOB_MAP.put("尸壳|husk", "minecraft:husk");
		MOB_MAP.put("流浪者|stray", "minecraft:stray");
		MOB_MAP.put("守卫者|guardian", "minecraft:guardian");
		MOB_MAP.put("远古守卫者|elder_guardian", "minecraft:elder_guardian");
		MOB_MAP.put("猪|pig", "minecraft:pig");
		MOB_MAP.put("牛|cow", "minecraft:cow");
		MOB_MAP.put("羊|sheep", "minecraft:sheep");
		MOB_MAP.put("鸡|chicken", "minecraft:chicken");
		MOB_MAP.put("马|horse", "minecraft:horse");
		MOB_MAP.put("驴|donkey|骡", "minecraft:donkey");
		MOB_MAP.put("猫|cat|猫咪", "minecraft:cat");
		MOB_MAP.put("狼|wolf|狗", "minecraft:wolf");
		MOB_MAP.put("狐狸|fox", "minecraft:fox");
		MOB_MAP.put("熊猫|panda", "minecraft:panda");
		MOB_MAP.put("北极熊|polar_bear", "minecraft:polar_bear");
		MOB_MAP.put("蜜蜂|bee", "minecraft:bee");
		MOB_MAP.put("海龟|turtle", "minecraft:turtle");
		MOB_MAP.put("海豚|dolphin", "minecraft:dolphin");
		MOB_MAP.put("鱿鱼|squid|乌贼", "minecraft:squid");
		MOB_MAP.put("发光鱿鱼|glow_squid", "minecraft:glow_squid");
		MOB_MAP.put("村民|villager", "minecraft:villager");
		MOB_MAP.put("女巫|witch", "minecraft:witch");
		MOB_MAP.put("铁傀儡|iron_golem", "minecraft:iron_golem");
		MOB_MAP.put("雪傀儡|snow_golem", "minecraft:snow_golem");
		MOB_MAP.put("悦灵|allay", "minecraft:allay");
		MOB_MAP.put("监守者|warden", "minecraft:warden");
	}

	private String tryKillClear(String text) {
		if (matchesAny(text, "清除背包", "清空背包", "清理背包", "清包")) {
			return successResult("/clear @p", "清除背包完成");
		}

		if (!matchesAny(text, "杀死", "杀掉", "kill", "清除", "清理", "清掉", "消灭")) return null;

		for (var entry : MOB_MAP.entrySet()) {
			for (String kw : entry.getKey().split("\\|")) {
				if (text.contains(kw)) {
					return cautionResult("/kill @e[type=" + entry.getValue() + "]",
						"杀死所有 " + entry.getValue());
				}
			}
		}

		if (matchesAny(text, "附近", "周围", "旁边")) {
			return cautionResult("/kill @e[distance=..10,type=!player]",
				"杀死附近10格内非玩家实体");
		}
		if (matchesAny(text, "所有", "全部", "所有实体", "所有怪物")) {
			return cautionResult("/kill @e[type=!player]",
				"⚠ 杀死所有非玩家实体！");
		}

		return null;
	}

	// ============================================================
	//  召唤
	// ============================================================

	private static final Map<String, String> ENTITY_MAP = new LinkedHashMap<>();
	static {
		ENTITY_MAP.put("闪电|雷电|lightning", "minecraft:lightning_bolt");
		ENTITY_MAP.put("僵尸|zombie", "minecraft:zombie");
		ENTITY_MAP.put("骷髅|skeleton|小白", "minecraft:skeleton");
		ENTITY_MAP.put("苦力怕|creeper|jj怪", "minecraft:creeper");
		ENTITY_MAP.put("末影龙|ender_dragon|dragon|龙", "minecraft:ender_dragon");
		ENTITY_MAP.put("凋零|wither", "minecraft:wither");
		ENTITY_MAP.put("铁傀儡|iron_golem|铁巨人", "minecraft:iron_golem");
		ENTITY_MAP.put("雪傀儡|snow_golem|雪人", "minecraft:snow_golem");
		ENTITY_MAP.put("村民|villager", "minecraft:villager");
		ENTITY_MAP.put("流浪商人|wandering_trader", "minecraft:wandering_trader");
		ENTITY_MAP.put("悦灵|allay", "minecraft:allay");
		ENTITY_MAP.put("监守者|warden", "minecraft:warden");
		ENTITY_MAP.put("猪|pig", "minecraft:pig"); ENTITY_MAP.put("牛|cow", "minecraft:cow");
		ENTITY_MAP.put("羊|sheep", "minecraft:sheep"); ENTITY_MAP.put("鸡|chicken", "minecraft:chicken");
		ENTITY_MAP.put("马|horse", "minecraft:horse"); ENTITY_MAP.put("猫|cat", "minecraft:cat");
		ENTITY_MAP.put("狼|wolf|狗", "minecraft:wolf"); ENTITY_MAP.put("狐狸|fox", "minecraft:fox");
		ENTITY_MAP.put("熊猫|panda", "minecraft:panda"); ENTITY_MAP.put("蜜蜂|bee", "minecraft:bee");
		ENTITY_MAP.put("TNT|tnt", "minecraft:tnt"); putEntity("矿车tnt", "minecraft:tnt_minecart");
		ENTITY_MAP.put("烟花|firework", "minecraft:firework_rocket");
		ENTITY_MAP.put("末影水晶|end_crystal|ender_crystal", "minecraft:end_crystal");
		ENTITY_MAP.put("盔甲架|armor_stand", "minecraft:armor_stand");
		ENTITY_MAP.put("画|painting", "minecraft:painting"); putEntity("物品展示框", "minecraft:item_frame");
		putEntity("发光物品展示框", "minecraft:glow_item_frame");
	}

	private static void putEntity(String alias, String id) { ENTITY_MAP.put(alias, id); }

	private String trySummon(String text) {
		if (!matchesAny(text, "召唤", "生成", "summon", "spawn")) return null;

		for (var entry : ENTITY_MAP.entrySet()) {
			for (String kw : entry.getKey().split("\\|")) {
				if (text.contains(kw)) {
					return successResult("/summon " + entry.getValue() + " ~ ~ ~",
						"召唤 " + entry.getValue());
				}
			}
		}
		return null;
	}

	// ============================================================
	//  难度
	// ============================================================

	private String tryDifficulty(String text) {
		if (matchesAny(text, "和平", "peaceful", "简单模式", "0")) return successResult("/difficulty peaceful", "难度 → 和平");
		if (matchesAny(text, "简单", "easy")) return successResult("/difficulty easy", "难度 → 简单");
		if (matchesAny(text, "普通", "normal", "中等")) return successResult("/difficulty normal", "难度 → 普通");
		if (matchesAny(text, "困难", "hard")) return successResult("/difficulty hard", "难度 → 困难");
		return null;
	}

	// ============================================================
	//  标题
	// ============================================================

	private String tryTitle(String text) {
		if (!matchesAny(text, "标题", "title", "显示标题", "大标题")) return null;

		Pattern p = Pattern.compile("[「\"'\"]([^」\"'\"]+)[」\"'\"]|标题\\s*(.+?)$|显示\\s*(.+?)$");
		Matcher m = p.matcher(text);
		String content = "你好";
		if (m.find()) {
			content = m.group(1) != null ? m.group(1) : (m.group(2) != null ? m.group(2) : m.group(3));
		}
		content = content != null ? content : "你好";
		String json = "{\"text\":\"" + content + "\",\"color\":\"gold\",\"bold\":true}";
		return successResult("/title @a title " + json, "发送标题: " + content);
	}

	// ============================================================
	//  新增：游戏规则
	// ============================================================

	private String tryGamerule(String text) {
		if (!matchesAny(text, "游戏规则", "gamerule", "规则")) return null;

		if (matchesAny(text, "保留物品栏", "死亡不掉落", "keepInventory")) {
			if (matchesAny(text, "开", "true", "启用", "不掉")) return successResult("/gamerule keepInventory true", "死亡不掉落 → 开启");
			if (matchesAny(text, "关", "false", "禁用", "掉")) return successResult("/gamerule keepInventory false", "死亡不掉落 → 关闭");
		}
		if (matchesAny(text, "白天黑夜", "doDaylightCycle", "时间流动")) {
			if (matchesAny(text, "开", "true", "流动")) return successResult("/gamerule doDaylightCycle true", "时间流动 → 开启");
			if (matchesAny(text, "关", "false", "停止")) return successResult("/gamerule doDaylightCycle false", "时间流动 → 关闭");
		}
		if (matchesAny(text, "生物破坏", "mobGriefing", "苦力怕炸")) {
			if (matchesAny(text, "开", "true")) return successResult("/gamerule mobGriefing true", "生物破坏 → 开启");
			if (matchesAny(text, "关", "false")) return successResult("/gamerule mobGriefing false", "生物破坏 → 关闭");
		}
		if (matchesAny(text, "火焰蔓延", "doFireTick")) {
			if (matchesAny(text, "开", "true")) return successResult("/gamerule doFireTick true", "火焰蔓延 → 开启");
			if (matchesAny(text, "关", "false")) return successResult("/gamerule doFireTick false", "火焰蔓延 → 关闭");
		}
		return null;
	}

	// ============================================================
	//  新增：经验
	// ============================================================

	private String tryXp(String text) {
		if (!matchesAny(text, "经验", "xp", "experience", "等级", "升级")) return null;

		int amount = extractQuantity(text);
		if (amount <= 0) amount = 100;
		if (amount > 1000000) amount = 1000000;

		if (matchesAny(text, "等级", "level", "级", "升級")) {
			// /xp add @p <levels> levels
			if (matchesAny(text, "加", "add", "给", "增加", "添加")) {
				return successResult("/xp add @p " + amount + " levels", "增加 " + amount + " 级经验等级");
			}
			return successResult("/xp set @p " + amount + " levels", "设置经验等级为 " + amount);
		}

		// 经验点数
		if (matchesAny(text, "加", "add", "给", "增加", "添加")) {
			return successResult("/xp add @p " + amount + " points", "增加 " + amount + " 点经验");
		}
		return successResult("/xp add @p " + amount + " points", "给予 " + amount + " 点经验");
	}

	// ============================================================
	//  新增：重生点
	// ============================================================

	private String trySpawnpoint(String text) {
		if (!matchesAny(text, "重生点", "spawnpoint", "复活点", "设置重生点")) return null;

		Pattern p = Pattern.compile("(-?\\d+)\\s+(-?\\d+)\\s+(-?\\d+)");
		Matcher m = p.matcher(text);
		if (m.find()) {
			return successResult("/spawnpoint @p " + m.group(1) + " " + m.group(2) + " " + m.group(3),
				"重生点已设置");
		}
		return successResult("/spawnpoint @p ~ ~ ~", "重生点已设置为当前位置");
	}

	// ============================================================
	//  新增：say
	// ============================================================

	private String trySay(String text) {
		if (!matchesAny(text, "说", "喊", "say", "广播", "公告")) return null;

		Pattern p = Pattern.compile("[说喊广播公告]\\s*(.+)$|say\\s+(.+)$", Pattern.CASE_INSENSITIVE);
		Matcher m = p.matcher(text);
		if (m.find()) {
			String msg = m.group(1) != null ? m.group(1) : m.group(2);
			return successResult("/say " + msg, "已广播: " + msg);
		}
		return null;
	}

	// ============================================================
	//  辅助
	// ============================================================

	private boolean matchesAny(String text, String... keywords) {
		for (String kw : keywords) {
			if (text.contains(kw)) return true;
		}
		return false;
	}

	private String successResult(String command, String explanation) { return formatJson(List.of(command), explanation); }
	private String cautionResult(String command, String explanation) { return formatJson(List.of(command), explanation + " ⚠"); }
	private String errorResult(String explanation) { return formatJson(List.of(), explanation); }

	private String formatJson(List<String> commands, String explanation) {
		JsonObject root = new JsonObject();
		JsonArray arr = new JsonArray();
		commands.forEach(arr::add);
		root.add("commands", arr);
		root.addProperty("explanation", explanation);
		return GSON.toJson(root);
	}
}
