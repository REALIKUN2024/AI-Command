package com.realikun.aicommand.command;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.realikun.aicommand.AICommandMod;
import com.realikun.aicommand.ai.*;
import com.realikun.aicommand.config.AIConfig;
import com.realikun.aicommand.safety.CommandSafetyChecker;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;

import java.util.*;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public class AICommand {
	private static final int DISPLAY_MAX = 256;
	private static final Map<UUID, PendingCommand> PENDING = new ConcurrentHashMap<>();

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(literal("ai")
			.then(argument("text", StringArgumentType.greedyString()).executes(ctx -> handleAI(ctx.getSource(), StringArgumentType.getString(ctx, "text"))))
			.then(literal("confirm").executes(ctx -> handleConfirm(ctx.getSource())))
			.then(literal("cancel").executes(ctx -> handleCancel(ctx.getSource())))
			.then(literal("exec").then(argument("b64", StringArgumentType.greedyString()).executes(ctx -> {
				String cmd = new String(Base64.getDecoder().decode(StringArgumentType.getString(ctx, "b64")));
				ctx.getSource().getServer().getCommands().performPrefixedCommand(ctx.getSource().withPermission(PermissionSet.ALL_PERMISSIONS), cmd);
				return 1;
			}))));
	}

	private static int handleAI(CommandSourceStack source, String input) {
		ServerPlayer player = source.getPlayer();
		if (player == null) { source.sendFailure(t("player_only")); return 0; }
		if (input.isBlank()) { source.sendFailure(t("empty_input")); return 0; }
		source.sendSystemMessage(Component.literal("AI ").withStyle(ChatFormatting.DARK_PURPLE).append(t("processing").withStyle(ChatFormatting.GRAY)));
		AIProvider provider = AIProviderRegistry.createCurrentProvider();
		CompletableFuture<String> future = provider.generateCommand(AIRequestBuilder.buildUserPrompt(input), AIRequestBuilder.buildSystemPrompt());
		future.thenAccept(r -> source.getServer().execute(() -> processAIResponse(source, player, r, input)))
			.exceptionally(e -> { source.getServer().execute(() -> source.sendFailure(t("ai_error").append(Component.literal(e.getMessage()).withStyle(ChatFormatting.RED)))); return null; });
		return 1;
	}

	private static void processAIResponse(CommandSourceStack source, ServerPlayer player, String response, String originalInput) {
		try {
			JsonObject json = JsonParser.parseString(response).getAsJsonObject();
			JsonArray commands = json.getAsJsonArray("commands");
			String explanation = json.has("explanation") ? json.get("explanation").getAsString() : "";
			if (commands == null || commands.isEmpty()) {
				player.sendSystemMessage(t("ai_reply").withStyle(ChatFormatting.DARK_PURPLE).append(Component.literal(explanation).withStyle(ChatFormatting.YELLOW)));
				return;
			}
			player.sendSystemMessage(t("header").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD));
			if (!explanation.isBlank()) player.sendSystemMessage(Component.literal(explanation).withStyle(ChatFormatting.GRAY));

			var fixed = new JsonArray();
			for (var c : commands) fixed.add(CommandCorrector.fix(c.getAsString()));
			commands = fixed;

			var safeList = new ArrayList<String>();
			var cautionList = new ArrayList<String>();
			var dangerList = new ArrayList<String>();
			for (var cmd : commands) {
				String c = cmd.getAsString();
				switch (CommandSafetyChecker.evaluate(c)) {
					case SAFE -> safeList.add(c); case CAUTION -> cautionList.add(c); case DANGEROUS -> dangerList.add(c);
				}
			}
			safeList.forEach(c -> displayCommand(player, c, "  ✓ ", ChatFormatting.GREEN, ChatFormatting.WHITE, "hover_exec"));
			cautionList.forEach(c -> displayCommand(player, c, "  ⚡ ", ChatFormatting.YELLOW, ChatFormatting.YELLOW, "hover_caution"));
			if (!dangerList.isEmpty()) {
				player.sendSystemMessage(t("danger_warn").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
				dangerList.forEach(c -> displayCommand(player, c, "  ⛔ ", ChatFormatting.RED, ChatFormatting.RED, null));
				List<String> all = new ArrayList<>(); all.addAll(safeList); all.addAll(cautionList); all.addAll(dangerList);
				PENDING.put(player.getUUID(), new PendingCommand(all, dangerList));
				player.sendSystemMessage(Component.literal("    ").append(clickableButton("confirm_btn", "/ai confirm", ChatFormatting.GREEN)).append(Component.literal("  ")).append(clickableButton("cancel_btn", "/ai cancel", ChatFormatting.RED)));
				return;
			}
			if (AIConfig.getInstance().isAutoExecuteSafe()) executeAll(source, player, commands);
			else {
				var all = new ArrayList<String>(); commands.forEach(c -> all.add(c.getAsString()));
				PENDING.put(player.getUUID(), new PendingCommand(all, List.of()));
				player.sendSystemMessage(Component.literal("    ").append(clickableButton("confirm_exec_btn", "/ai confirm", ChatFormatting.GREEN)).append(Component.literal("  ")).append(clickableButton("cancel_btn", "/ai cancel", ChatFormatting.RED)));
			}
		} catch (Exception e) {
			AICommandMod.LOGGER.error("解析AI响应失败", e);
			var repaired = tryRepairTruncatedJson(response);
			if (repaired != null) { processAIResponse(source, player, repaired, originalInput); return; }
			player.sendSystemMessage(t("parse_failed").withStyle(ChatFormatting.RED));
		}
	}

	private static String encodeCmd(String cmd) { return Base64.getEncoder().encodeToString(cmd.getBytes(java.nio.charset.StandardCharsets.UTF_8)); }

	private static void displayCommand(ServerPlayer player, String cmd, String icon, ChatFormatting ic, ChatFormatting tc, String hoverKey) {
		MutableComponent line = Component.literal(icon).withStyle(ic);
		String d = cmd.length() > DISPLAY_MAX ? cmd.substring(0, DISPLAY_MAX) + "..." : cmd;
		String clickCmd = "/ai exec " + encodeCmd(cmd);
		final Style base = hoverKey != null
			? Style.EMPTY.withClickEvent(new ClickEvent.RunCommand(clickCmd)).withHoverEvent(new HoverEvent.ShowText(tcKey(hoverKey).withStyle(tc)))
			: Style.EMPTY.withClickEvent(new ClickEvent.RunCommand(clickCmd));
		line.append(Component.literal(d).withStyle(tc).withStyle(st -> st.applyTo(base)));
		player.sendSystemMessage(line);
	}

	private static MutableComponent clickableButton(String key, String command, ChatFormatting color) {
		String clickCmd = "/ai exec " + encodeCmd(command);
		return tcKey(key).withStyle(color, ChatFormatting.BOLD)
			.withStyle(s -> s.withClickEvent(new ClickEvent.RunCommand(clickCmd)).withHoverEvent(new HoverEvent.ShowText(Component.literal("Click " + command).withStyle(color))));
	}

	private static void executeAll(CommandSourceStack source, ServerPlayer player, JsonArray commands) {
		int n = 0;
		for (var cmd : commands) { source.getServer().getCommands().performPrefixedCommand(source.withPermission(PermissionSet.ALL_PERMISSIONS), cmd.getAsString()); n++; }
		player.sendSystemMessage(t("executed").withStyle(ChatFormatting.GREEN).append(Component.literal(" " + n).append(t("items"))));
		PENDING.remove(player.getUUID());
	}

	private static int handleConfirm(CommandSourceStack source) {
		ServerPlayer p = source.getPlayer(); if (p == null) return 0;
		var pending = PENDING.get(p.getUUID());
		if (pending == null) { source.sendFailure(t("no_pending")); return 0; }
		p.sendSystemMessage(t("executing").withStyle(ChatFormatting.GOLD));
		for (String cmd : pending.allCommands()) source.getServer().getCommands().performPrefixedCommand(source.withPermission(PermissionSet.ALL_PERMISSIONS), cmd);
		p.sendSystemMessage(t("executed").withStyle(ChatFormatting.GREEN).append(Component.literal(" " + pending.allCommands().size()).append(t("items"))));
		PENDING.remove(p.getUUID()); return 1;
	}

	private static int handleCancel(CommandSourceStack source) {
		ServerPlayer p = source.getPlayer(); if (p == null) return 0;
		var r = PENDING.remove(p.getUUID());
		if (r == null) { source.sendFailure(t("no_pending")); return 0; }
		p.sendSystemMessage(t("cancelled").withStyle(ChatFormatting.RED).append(Component.literal(" " + r.allCommands().size()).append(t("items"))));
		return 1;
	}

	private static String tryRepairTruncatedJson(String raw) {
		if (raw == null) return null; raw = raw.trim();
		int lastComplete = -1; boolean inStr = false, esc = false;
		for (int i = 0; i < raw.length(); i++) {
			char c = raw.charAt(i); if (esc) { esc = false; continue; } if (c == '\\') { esc = true; continue; }
			if (c == '"') { inStr = !inStr; if (!inStr) lastComplete = i; }
		}
		if (lastComplete < 0) return null; if (inStr) raw = raw.substring(0, lastComplete + 1);
		int depth = 0, sq = 0;
		for (int i = 0; i < raw.length(); i++) { char c = raw.charAt(i); if (c == '"') { inStr = !inStr; continue; } if (inStr) continue; if (c == '{') depth++; if (c == '}') depth--; if (c == '[') sq++; if (c == ']') sq--; }
		if (depth <= 0 && sq <= 0) return null;
		StringBuilder sb = new StringBuilder(raw); for (int i = 0; i < sq; i++) sb.append(']'); for (int i = 0; i < depth; i++) sb.append('}');
		return sb.toString();
	}

	private static MutableComponent t(String key) { return Component.translatable("ai-command.chat." + key); }
	private static MutableComponent tcKey(String key) { return Component.translatable("ai-command.chat." + key); }

	private record PendingCommand(List<String> allCommands, List<String> dangerousCommands) {}
}
