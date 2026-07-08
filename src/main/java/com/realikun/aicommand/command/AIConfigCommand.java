package com.realikun.aicommand.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.realikun.aicommand.ai.*;
import com.realikun.aicommand.config.AIConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.*;

import java.util.concurrent.CompletableFuture;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public class AIConfigCommand {

	private static MutableComponent t(String key) { return Component.translatable("ai-command.config." + key); }
	private static MutableComponent t(String key, Object... args) { return Component.translatable("ai-command.config." + key, args); }

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(
			literal("ai-config")
				.executes(ctx -> showConfig(ctx.getSource()))
				.then(literal("provider").then(argument("id", StringArgumentType.word())
					.suggests((ctx, b) -> { AIProviderRegistry.getAllProviders().keySet().forEach(b::suggest); return b.buildFuture(); })
					.executes(ctx -> setProvider(ctx.getSource(), StringArgumentType.getString(ctx, "id")))))
				.then(literal("apikey").then(argument("key", StringArgumentType.greedyString())
					.executes(ctx -> setApiKey(ctx.getSource(), StringArgumentType.getString(ctx, "key")))))
				.then(literal("apiurl").then(argument("url", StringArgumentType.greedyString())
					.executes(ctx -> setApiUrl(ctx.getSource(), StringArgumentType.getString(ctx, "url")))))
				.then(literal("model").then(argument("model", StringArgumentType.greedyString())
					.suggests((ctx, b) -> { AIProviderRegistry.getProvider(AIConfig.getInstance().getProvider()).availableModels().forEach(b::suggest); return b.buildFuture(); })
					.executes(ctx -> setModel(ctx.getSource(), StringArgumentType.getString(ctx, "model")))))
				.then(literal("models").executes(ctx -> listModels(ctx.getSource())))
				.then(literal("providers").executes(ctx -> listProviders(ctx.getSource())))
				.then(literal("maxtokens").then(argument("tokens", IntegerArgumentType.integer(256, 32768))
					.executes(ctx -> setMaxTokens(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "tokens")))))
				.then(literal("timeout").then(argument("seconds", IntegerArgumentType.integer(5, 120))
					.executes(ctx -> setTimeout(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "seconds")))))
				.then(literal("autoexecute").then(argument("value", BoolArgumentType.bool())
					.executes(ctx -> setAutoExecute(ctx.getSource(), BoolArgumentType.getBool(ctx, "value")))))
				.then(literal("confirmmethod").then(argument("method", StringArgumentType.word())
					.suggests((ctx, b) -> { b.suggest("chat"); b.suggest("command"); b.suggest("both"); return b.buildFuture(); })
					.executes(ctx -> setConfirmMethod(ctx.getSource(), StringArgumentType.getString(ctx, "method")))))
				.then(literal("danger")
					.then(literal("add").then(argument("pattern", StringArgumentType.greedyString())
						.executes(ctx -> addDangerPattern(ctx.getSource(), StringArgumentType.getString(ctx, "pattern")))))
					.then(literal("remove").then(argument("pattern", StringArgumentType.greedyString())
						.executes(ctx -> removeDangerPattern(ctx.getSource(), StringArgumentType.getString(ctx, "pattern")))))
					.then(literal("list").executes(ctx -> listDangerPatterns(ctx.getSource()))))
				.then(literal("log").then(argument("value", BoolArgumentType.bool())
					.executes(ctx -> setLog(ctx.getSource(), BoolArgumentType.getBool(ctx, "value")))))
				.then(literal("test").executes(ctx -> testConnection(ctx.getSource())))
		);
	}

	private static int showConfig(CommandSourceStack s) {
		AIConfig c = AIConfig.getInstance();
		s.sendSystemMessage(Component.literal("════ AI Config ════").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD));
		i(s,"provider",c.getProvider()+" ("+c.getProviderDisplayName()+")");
		i(s,"api_url",c.getApiUrlForProvider(c.getProvider()));
		String key = c.getApiKeyForProvider(c.getProvider());
		i(s,"api_key",key.isBlank()?"N/A":"****"+key.substring(Math.max(0,key.length()-4)));
		i(s,"model",c.getModelForProvider(c.getProvider()));
		i(s,"max_tokens",String.valueOf(c.getMaxTokens()));
		i(s,"timeout",c.getTimeoutSeconds()+"s");
		i(s,"auto_exec",c.isAutoExecuteSafe()?"Y":"N");
		i(s,"confirm_method",c.getConfirmMethod());
		i(s,"log_requests",c.isLogRequests()?"ON":"OFF");
		return 1;
	}

	private static int setProvider(CommandSourceStack s, String id) {
		var m = AIProviderRegistry.getProvider(id);
		if (!AIProviderRegistry.getAllProviders().containsKey(id)) { s.sendFailure(t("unknown").withStyle(ChatFormatting.RED)); return 0; }
		AIConfig c = AIConfig.getInstance(); c.setProvider(id); c.setModelForProvider(id,m.defaultModel()); c.setApiUrlForProvider(id,m.defaultApiUrl());
		AIConfig.save();
		s.sendSystemMessage(t("change_provider").withStyle(ChatFormatting.GREEN).append(Component.literal(m.displayName()+" ("+id+")").withStyle(ChatFormatting.GOLD)));
		s.sendSystemMessage(Component.literal("  "+m.defaultModel()+" | "+m.defaultApiUrl()).withStyle(ChatFormatting.GRAY));
		if(m.isCloud()) s.sendSystemMessage(Component.literal("  Set Key: /ai-config apikey <key>").withStyle(ChatFormatting.YELLOW));
		return 1;
	}

	private static int setApiKey(CommandSourceStack s, String k) { AIConfig c=AIConfig.getInstance(); c.setApiKey(k); c.setApiKeyForProvider(c.getProvider(),k); AIConfig.save(); s.sendSystemMessage(t("api_key_set").withStyle(ChatFormatting.GREEN).append(Component.literal(" ****"+k.substring(Math.max(0,k.length()-4))).withStyle(ChatFormatting.GRAY))); return 1; }
	private static int setApiUrl(CommandSourceStack s, String u) { AIConfig c=AIConfig.getInstance(); c.setApiUrl(u); c.setApiUrlForProvider(c.getProvider(),u); AIConfig.save(); s.sendSystemMessage(t("api_url_set").withStyle(ChatFormatting.GREEN).append(Component.literal(u).withStyle(ChatFormatting.WHITE))); return 1; }
	private static int setModel(CommandSourceStack s, String m) { AIConfig.getInstance().setModelForProvider(AIConfig.getInstance().getProvider(),m); AIConfig.save(); s.sendSystemMessage(t("model_set").withStyle(ChatFormatting.GREEN).append(Component.literal(m).withStyle(ChatFormatting.GOLD))); return 1; }
	private static int setMaxTokens(CommandSourceStack s, int v) { AIConfig.getInstance().setMaxTokens(v); AIConfig.save(); s.sendSystemMessage(t("max_tokens_set").withStyle(ChatFormatting.GREEN).append(Component.literal(String.valueOf(v)).withStyle(ChatFormatting.GOLD))); return 1; }
	private static int setTimeout(CommandSourceStack s, int v) { AIConfig.getInstance().setTimeoutSeconds(v); AIConfig.save(); s.sendSystemMessage(t("timeout_set").withStyle(ChatFormatting.GREEN).append(Component.literal(v+"s").withStyle(ChatFormatting.GOLD))); return 1; }
	private static int setAutoExecute(CommandSourceStack s, boolean v) { AIConfig.getInstance().setAutoExecuteSafe(v); AIConfig.save(); s.sendSystemMessage(t("autoexec_set").withStyle(ChatFormatting.GREEN).append(Component.literal(v?"ON":"OFF").withStyle(ChatFormatting.GOLD))); return 1; }
	private static int setConfirmMethod(CommandSourceStack s, String m) { if(!java.util.Set.of("chat","command","both").contains(m)){s.sendFailure(t("unknown"));return 0;} AIConfig.getInstance().setConfirmMethod(m);AIConfig.save();s.sendSystemMessage(t("confirm_set").withStyle(ChatFormatting.GREEN).append(Component.literal(m).withStyle(ChatFormatting.GOLD)));return 1; }
	private static int setLog(CommandSourceStack s, boolean v) { AIConfig.getInstance().setLogRequests(v);AIConfig.save();s.sendSystemMessage(t("log_set").withStyle(ChatFormatting.GREEN).append(Component.literal(v?"ON":"OFF").withStyle(ChatFormatting.GOLD)));return 1; }

	private static int listModels(CommandSourceStack s) {
		String pid = AIConfig.getInstance().getProvider(); var meta = AIProviderRegistry.getProvider(pid);
		String cur = AIConfig.getInstance().getModelForProvider(pid);
		s.sendSystemMessage(t("models_list").withStyle(ChatFormatting.DARK_PURPLE).append(Component.literal(" - "+meta.displayName()).withStyle(ChatFormatting.GRAY)));
		for(String m:meta.availableModels()) s.sendSystemMessage(Component.literal(m.equals(cur)?"  ★ ":"    ").withStyle(m.equals(cur)?ChatFormatting.GOLD:ChatFormatting.GRAY).append(Component.literal(m).withStyle(m.equals(cur)?ChatFormatting.GOLD:ChatFormatting.WHITE)));
		return 1;
	}

	private static int listProviders(CommandSourceStack s) {
		String cur=AIConfig.getInstance().getProvider();
		s.sendSystemMessage(t("providers_list").withStyle(ChatFormatting.DARK_PURPLE,ChatFormatting.BOLD));
		for(var e:AIProviderRegistry.getAllProviders().entrySet()){var m=e.getValue();boolean is=e.getKey().equals(cur);
		MutableComponent l=Component.literal(is?"  ★ ":"    ").withStyle(is?ChatFormatting.GOLD:ChatFormatting.GRAY);
		l.append(Component.literal(m.displayName()+(m.isCloud()?" ☁":" 🖥")).withStyle(is?ChatFormatting.GOLD:ChatFormatting.WHITE));
		l.append(Component.literal("  ("+e.getKey()+")").withStyle(ChatFormatting.DARK_GRAY)); s.sendSystemMessage(l);}
		return 1;
	}

	private static int addDangerPattern(CommandSourceStack s,String p){if(AIConfig.getInstance().getDangerousCommands().contains(p)){s.sendFailure(t("unknown"));return 0;}AIConfig.getInstance().getDangerousCommands().add(p);AIConfig.save();s.sendSystemMessage(t("danger_added").withStyle(ChatFormatting.GREEN).append(Component.literal(p).withStyle(ChatFormatting.RED)));return 1;}
	private static int removeDangerPattern(CommandSourceStack s,String p){if(AIConfig.getInstance().getDangerousCommands().remove(p)){AIConfig.save();s.sendSystemMessage(t("danger_removed").withStyle(ChatFormatting.GREEN).append(Component.literal(p).withStyle(ChatFormatting.WHITE)));}else s.sendFailure(t("unknown"));return 1;}
	private static int listDangerPatterns(CommandSourceStack s){var l=AIConfig.getInstance().getDangerousCommands();s.sendSystemMessage(Component.literal("═══ Danger("+l.size()+") ═══").withStyle(ChatFormatting.RED));for(String p:l)s.sendSystemMessage(Component.literal("  ⛔ "+p).withStyle(ChatFormatting.RED));return 1;}

	private static int testConnection(CommandSourceStack s) {
		AIConfig c=AIConfig.getInstance(); String pid=c.getProvider();
		s.sendSystemMessage(t("testing").withStyle(ChatFormatting.GOLD));
		if("rule_engine".equals(pid)){s.sendSystemMessage(t("test_local").withStyle(ChatFormatting.GREEN));return 1;}
		var meta=AIProviderRegistry.getProvider(pid); String url=c.getApiUrlForProvider(pid),key=c.getApiKeyForProvider(pid),model=c.getModelForProvider(pid);
		s.sendSystemMessage(Component.literal("  "+meta.displayName()+" | "+url+" | "+model).withStyle(ChatFormatting.DARK_GRAY));
		if(key.isBlank()){s.sendFailure(Component.literal("Key not set"));return 0;}
		CompletableFuture.runAsync(()->{try{var cl=java.net.http.HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(5)).build();
		var bd=new com.google.gson.JsonObject();bd.addProperty("model",model);bd.addProperty("max_tokens",5);
		var ms=new com.google.gson.JsonArray();var mg=new com.google.gson.JsonObject();mg.addProperty("role","user");mg.addProperty("content","ping");ms.add(mg);bd.add("messages",ms);
		var rb=java.net.http.HttpRequest.newBuilder().uri(java.net.URI.create(url)).header("Content-Type","application/json").timeout(java.time.Duration.ofSeconds(10)).POST(java.net.http.HttpRequest.BodyPublishers.ofString(bd.toString()));
		if(url.contains("anthropic.com")){rb.header("x-api-key",key);rb.header("anthropic-version","2023-06-01");}else rb.header("Authorization","Bearer "+key);
		var r=cl.send(rb.build(),java.net.http.HttpResponse.BodyHandlers.ofString());
		s.getServer().execute(()->{if(r.statusCode()==200)s.sendSystemMessage(t("test_ok").withStyle(ChatFormatting.GREEN,ChatFormatting.BOLD));
		else if(r.statusCode()==401)s.sendFailure(t("test_401"));
		else if(r.statusCode()==404)s.sendFailure(t("test_404").append(Component.literal(" "+url)));
		else s.sendFailure(Component.literal("HTTP "+r.statusCode()));});}catch(Exception e){s.getServer().execute(()->s.sendFailure(t("test_fail").append(Component.literal(e.getMessage()))));}});
		return 1;
	}

	private static void i(CommandSourceStack s,String key,String val){s.sendSystemMessage(Component.literal("  ").append(t(key).withStyle(ChatFormatting.GRAY)).append(Component.literal(": ").withStyle(ChatFormatting.GRAY)).append(Component.literal(val).withStyle(ChatFormatting.WHITE)));}
}
