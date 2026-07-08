package com.realikun.aicommand.safety;

import com.realikun.aicommand.config.AIConfig;

import java.util.*;
import java.util.regex.Pattern;

/**
 * 危险指令分类检测器。
 */
public class CommandSafetyChecker {

	// 1. 不可逆后果/对实体有重大影响
	private static final Set<String> IRREVERSIBLE = Set.of(
		"ban", "ban-ip", "banlist", "pardon", "pardon-ip",
		"deop", "op", "kick", "whitelist",
		"stop", "save-all", "save-off", "save-on",
		"setidletimeout", "transfer",
		"kill", "clear", "damage",
		"attribute", "title", "spreadplayers"
	);

	// 2. 可能卡顿
	private static final Set<String> LAG = Set.of(
		"forceload", "schedule", "reload", "jfr", "perf", "debug"
	);

	// 3. 可能造成破坏 → DANGEROUS
	private static final Set<String> DESTRUCTIVE = Set.of(
		"fill", "clone", "setblock", "fillbiome", "place", "spreadplayers", "data", "datapack"
	);

	// 4. 有重大影响 → DANGEROUS
	private static final Set<String> MAJOR_IMPACT = Set.of(
		"gamerule", "difficulty", "defaultgamemode", "worldborder", "setworldspawn", "raid"
	);

	// 5. 爆炸物
	private static final Pattern EXPLOSIVE = Pattern.compile(
		"tnt|end.crystal|respawn_anchor|wither|lightning|fireball|fire_charge",
		Pattern.CASE_INSENSITIVE
	);

	// 6. 危险召唤物 (怪物/boss)
	private static final Pattern HOSTILE_SUMMON = Pattern.compile(
		"summon.*(zombie|skeleton|creeper|spider|enderman|blaze|ghast|wither_skeleton|phantom|drowned|husk|stray|guardian|elder_guardian|slime|magma_cube|silverfish|endermite|witch|vex|vindicator|pillager|evoker|ravager|hoglin|piglin_brute|warden|shulker|wither|ender_dragon|breeze|bogged)",
		Pattern.CASE_INSENSITIVE
	);

	public enum DangerLevel { SAFE, CAUTION, DANGEROUS }

	public static DangerLevel evaluate(String command) {
		String cmd = command.trim();
		if (cmd.startsWith("/")) cmd = cmd.substring(1);
		String cmdName = cmd.split("\\s+")[0].toLowerCase(Locale.ROOT);

		// 不可逆后果 → DANGEROUS
		if (IRREVERSIBLE.contains(cmdName)) return DangerLevel.DANGEROUS;

		// 爆炸物 → DANGEROUS
		if (EXPLOSIVE.matcher(cmd).find()) return DangerLevel.DANGEROUS;

		// 危险召唤物(怪物/boss) → DANGEROUS
		if (HOSTILE_SUMMON.matcher(cmd.toLowerCase(Locale.ROOT)).find()) return DangerLevel.DANGEROUS;

		// 可能造成破坏 → DANGEROUS
		if (DESTRUCTIVE.contains(cmdName)) return DangerLevel.DANGEROUS;

		// 重大影响 → DANGEROUS
		if (MAJOR_IMPACT.contains(cmdName)) return DangerLevel.DANGEROUS;

		// 可能卡顿 → CAUTION
		if (LAG.contains(cmdName)) return DangerLevel.CAUTION;

		// 用户自定义
		for (String pattern : AIConfig.getInstance().getDangerousCommands()) {
			if (cmd.toLowerCase(Locale.ROOT).contains(pattern.toLowerCase(Locale.ROOT).replace("/", "")))
				return DangerLevel.DANGEROUS;
		}

		return DangerLevel.SAFE;
	}

	public static boolean needsConfirmation(String command) {
		return evaluate(command) != DangerLevel.SAFE;
	}

	public static String getDangerMessage(DangerLevel level) {
		return switch (level) {
			case DANGEROUS -> "⚠ 此指令可能造成不可逆后果/破坏/爆炸/重大影响";
			case CAUTION -> "⚠ 此指令可能造成卡顿或影响性能";
			case SAFE -> "✓ 安全指令";
		};
	}
}
