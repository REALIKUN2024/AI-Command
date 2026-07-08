package com.realikun.aicommand.ai;

/**
 * 修正小模型(DeepSeek Flash等)输出的旧版MC语法错误。
 */
public class CommandCorrector {

	public static String fix(String raw) {
		if (raw == null || raw.isBlank()) return raw;

		// summon NBT 大小写: Attributes→attributes
		raw = raw.replace("\"Attributes\"", "\"attributes\"");
		raw = raw.replace("Attributes:", "attributes:");

		// 属性ID去前缀: generic.scale→scale, minecraft:scale→scale
		for (String attr : new String[]{"scale","max_health","attack_damage","movement_speed",
				"armor","armor_toughness","knockback_resistance","attack_speed","luck","follow_range"}) {
			raw = raw.replace("\"generic." + attr + "\"", "\"" + attr + "\"");
			raw = raw.replace("\"minecraft:" + attr + "\"", "\"" + attr + "\"");
			raw = raw.replace("\"minecraft:generic." + attr + "\"", "\"" + attr + "\"");
		}

		// summon属性字段: type→id, amount→base, 去operation
		raw = raw.replace("\"type\":\"", "\"id\":\"");
		raw = raw.replace("\"amount\":", "\"base\":");
		raw = raw.replaceAll(",\\s*\"operation\"\\s*:\\s*\"[^\"]+\"", "");

		// base补d: base:数字(非d/bf/L/s结尾)→base:数字d
		raw = raw.replaceAll("base:(\\d+(\\.\\d+)?)(?=\\s*[,\\]\\}])", "base:$1d");

		// IsBaby→Age (MC26.1已移除IsBaby)
		raw = raw.replace("IsBaby:1b", "Age:-1,AgeLocked:1b");
		raw = raw.replace("IsBaby:0b", "Age:0");
		raw = raw.replace("IsBaby:1", "Age:-1,AgeLocked:1b");
		raw = raw.replace("IsBaby:0", "Age:0");
		raw = raw.replace("\"IsBaby\"", "\"Age\",\"AgeLocked\"");

		// Health/powered补后缀
		raw = raw.replaceAll("Health:(\\d+(\\.\\d+)?)(?=\\s*[,\\]\\}])", "Health:$1f");
		raw = raw.replaceAll("powered:(\\d+)(?=\\s*[,\\]\\}])", "powered:$1b");

		// CustomName JSON→§
		raw = raw.replaceAll("CustomName:'\\{\"text\":\"([^\"]+)\",\"color\":\"gold\"\\}'", "CustomName:\"§6$1\"");
		raw = raw.replaceAll("CustomName:'\\{\"text\":\"([^\"]+)\",\"color\":\"red\"\\}'", "CustomName:\"§c$1\"");
		raw = raw.replaceAll("CustomName:'\\{\"text\":\"([^\"]+)\",\"color\":\"green\"\\}'", "CustomName:\"§a$1\"");
		raw = raw.replaceAll("CustomName:'\\{\"text\":\"([^\"]+)\"\\}'", "CustomName:\"$1\"");
		raw = raw.replaceAll("CustomName:\\{\"text\":\"([^\"]+)\"\\}", "CustomName:\"$1\"");

		// gamerule camelCase→snake_case
		raw = raw.replace("keepInventory", "keep_inventory");
		raw = raw.replace("doDaylightCycle", "advance_time");
		raw = raw.replace("doFireTick", "do_fire_tick");
		raw = raw.replace("doMobSpawning", "do_mob_spawning");
		raw = raw.replace("mobGriefing", "mob_griefing");
		raw = raw.replace("doWeatherCycle", "do_weather_cycle");
		raw = raw.replace("randomTickSpeed", "random_tick_speed");
		raw = raw.replace("commandBlockOutput", "command_block_output");

		// Motion补d: [0,5,0]→[0d,5d,0d]
		raw = raw.replaceAll("Motion:\\[\\s*(-?\\d+(\\.\\d+)?)\\s*,\\s*(-?\\d+(\\.\\d+)?)\\s*,\\s*(-?\\d+(\\.\\d+)?)\\s*\\]",
			"Motion:[$1d,$3d,$5d]");

		return raw;
	}
}
