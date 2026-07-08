package com.realikun.aicommand.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.annotations.Expose;
import com.realikun.aicommand.AICommandMod;
import com.realikun.aicommand.ai.AIProviderRegistry;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.*;

public class AIConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().excludeFieldsWithoutExposeAnnotation().create();
	private static AIConfig INSTANCE;
	private static Path configPath;

	// ====== AI后端配置 ======
	@Expose private String provider = "rule_engine";
	@Expose private String apiUrl = "";
	@Expose private String apiKey = "";
	@Expose private String model = "";

	// ====== 行为配置 ======
	@Expose private int maxTokens = 8192;
	@Expose private int timeoutSeconds = 30;
	@Expose private boolean autoExecuteSafe = true;
	@Expose private String confirmMethod = "both"; // "chat", "command", "both"
	@Expose private boolean logRequests = true;

	// ====== 危险指令列表 ======
	@Expose private List<String> dangerousCommands = new ArrayList<>(List.of(
		"/kill @e",
		"/kill @e[type=!player]",
		"/stop",
		"/ban ",
		"/ban-ip ",
		"/banlist",
		"/deop ",
		"/op ",
		"/pardon ",
		"/pardon-ip ",
		"/whitelist ",
		"/save-all",
		"/save-off",
		"/save-on",
		"/setidletimeout ",
		"/kick ",
		"/fill ",
		"/clone ",
		"/setblock ",
		"/difficulty ",
		"/gamerule ",
		"/defaultgamemode ",
		"/forceload ",
		"/reload",
		"/transfer ",
		"/tnt",
		"/summon tnt",
		"/end_crystal",
		"/summon end_crystal",
		"/respawn_anchor",
		"/summon wither",
		"/lightning",
		"/summon lightning_bolt",
		"/fireball",
		"/fire_charge",
		"/summon fireball"
	));

	// ====== 每个Provider的独立配置 ======
	@Expose private Map<String, String> providerModels = new HashMap<>();
	@Expose private Map<String, String> providerApiUrls = new HashMap<>();
	@Expose private Map<String, String> providerApiKeys = new HashMap<>();

	// ====== Getters / Setters ======
	public String getProvider() { return provider; }
	public void setProvider(String p) { this.provider = p; }
	public String getApiUrl() { return apiUrl; }
	public void setApiUrl(String url) { this.apiUrl = url; }
	public String getApiKey() { return apiKey; }
	public void setApiKey(String key) { this.apiKey = key; }
	public String getModel() { return model; }
	public void setModel(String m) { this.model = m; }
	public int getMaxTokens() { return maxTokens; }
	public void setMaxTokens(int t) { this.maxTokens = Math.max(256, Math.min(t, 32768)); }
	public int getTimeoutSeconds() { return timeoutSeconds; }
	public void setTimeoutSeconds(int t) { this.timeoutSeconds = Math.max(5, Math.min(t, 120)); }
	public boolean isAutoExecuteSafe() { return autoExecuteSafe; }
	public void setAutoExecuteSafe(boolean b) { this.autoExecuteSafe = b; }
	public String getConfirmMethod() { return confirmMethod; }
	public void setConfirmMethod(String m) { this.confirmMethod = m; }
	public boolean isLogRequests() { return logRequests; }
	public void setLogRequests(boolean b) { this.logRequests = b; }
	public List<String> getDangerousCommands() { return dangerousCommands; }

	public String getProviderDisplayName() {
		return AIProviderRegistry.getDisplayName(provider);
	}

	/** 获取某个 Provider 的模型（用户选择→Provider默认） */
	public String getModelForProvider(String providerId) {
		return providerModels.getOrDefault(providerId, AIProviderRegistry.getDefaultModel(providerId));
	}
	public void setModelForProvider(String providerId, String model) {
		providerModels.put(providerId, model);
	}

	/** 获取某个 Provider 的 API URL（用户自定义→Provider默认） */
	public String getApiUrlForProvider(String providerId) {
		String custom = providerApiUrls.get(providerId);
		if (custom != null && !custom.isBlank()) return custom;
		// 兼容旧配置中的全局 apiUrl
		if (!apiUrl.isBlank()) return apiUrl;
		return AIProviderRegistry.getProvider(providerId).defaultApiUrl();
	}
	public void setApiUrlForProvider(String providerId, String url) {
		providerApiUrls.put(providerId, url);
	}

	/** 获取某个 Provider 的 API Key（Provider专用→全局兜底） */
	public String getApiKeyForProvider(String providerId) {
		String custom = providerApiKeys.get(providerId);
		if (custom != null && !custom.isBlank()) return custom;
		return apiKey;
	}
	public void setApiKeyForProvider(String providerId, String key) {
		providerApiKeys.put(providerId, key);
	}

	// ====== 单例 ======
	public static AIConfig getInstance() {
		if (INSTANCE == null) {
			load();
		}
		return INSTANCE;
	}

	public static void load() {
		configPath = FabricLoader.getInstance().getConfigDir().resolve("ai-command.json");
		if (Files.exists(configPath)) {
			try {
				String json = Files.readString(configPath);
				INSTANCE = GSON.fromJson(json, AIConfig.class);
				if (INSTANCE == null) INSTANCE = new AIConfig();
			} catch (IOException e) {
				AICommandMod.LOGGER.error("加载配置失败，使用默认配置", e);
				INSTANCE = new AIConfig();
			}
		} else {
			INSTANCE = new AIConfig();
			save();
		}
	}

	public static void save() {
		try {
			String json = GSON.toJson(getInstance());
			Files.writeString(configPath, json, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
			AICommandMod.LOGGER.info("配置已保存");
		} catch (IOException e) {
			AICommandMod.LOGGER.error("保存配置失败", e);
		}
	}
}
