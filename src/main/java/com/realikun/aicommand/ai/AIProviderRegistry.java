package com.realikun.aicommand.ai;

import com.realikun.aicommand.config.AIConfig;

import java.util.*;

/**
 * AI Provider 注册中心。
 * 管理所有可用的 AI 后端，玩家通过配置选择。
 */
public class AIProviderRegistry {

	public static final String PROVIDER_RULE_ENGINE = "rule_engine";
	public static final String PROVIDER_CLAUDE = "claude";
	public static final String PROVIDER_OPENAI = "openai";
	public static final String PROVIDER_DEEPSEEK = "deepseek";
	public static final String PROVIDER_QWEN = "qwen";
	public static final String PROVIDER_GLM = "glm";
	public static final String PROVIDER_MOONSHOT = "moonshot";
	public static final String PROVIDER_OLLAMA = "ollama";
	public static final String PROVIDER_CUSTOM = "custom";

	private static final Map<String, ProviderMeta> REGISTRY = new LinkedHashMap<>();

	static {
		// 1. 本地规则引擎（免费，离线，毫秒级响应）
		register(PROVIDER_RULE_ENGINE, "本地规则引擎", false,
			List.of("rule_engine_v1"),
			"rule_engine_v1", "");

		// 2. Claude (Anthropic)
		register(PROVIDER_CLAUDE, "Claude (Anthropic)", true,
			List.of("claude-fable-5", "claude-opus-4-8", "claude-sonnet-4-6", "claude-haiku-4-5"),
			"claude-sonnet-4-6",
			"https://api.anthropic.com/v1/messages");

		// 3. OpenAI
		register(PROVIDER_OPENAI, "OpenAI", true,
			List.of("gpt-4o", "gpt-4o-mini", "gpt-4-turbo", "o4-mini"),
			"gpt-4o-mini",
			"https://api.openai.com/v1/chat/completions");

		// 4. DeepSeek（国产）
		register(PROVIDER_DEEPSEEK, "DeepSeek (深度求索)", true,
			List.of("deepseek-chat", "deepseek-coder", "deepseek-v4-pro"),
			"deepseek-v4-pro",
			"https://api.deepseek.com/chat/completions");

		// 5. 通义千问 (Qwen)（国产）
		register(PROVIDER_QWEN, "通义千问 (阿里云)", true,
			List.of("qwen-turbo", "qwen-plus", "qwen-max", "qwen-max-longcontext"),
			"qwen-plus",
			"https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions");

		// 6. 智谱 GLM（国产）
		register(PROVIDER_GLM, "智谱 GLM", true,
			List.of("glm-4-plus", "glm-4-flash", "glm-4-air", "glm-4-long"),
			"glm-4-flash",
			"https://open.bigmodel.cn/api/paas/v4/chat/completions");

		// 7. 月之暗面 Kimi（国产）
		register(PROVIDER_MOONSHOT, "月之暗面 Kimi", true,
			List.of("moonshot-v1-8k", "moonshot-v1-32k", "moonshot-v1-128k"),
			"moonshot-v1-8k",
			"https://api.moonshot.cn/v1/chat/completions");

		// 8. Ollama（本地部署）
		register(PROVIDER_OLLAMA, "Ollama (本地部署)", false,
			List.of("llama3", "qwen2.5", "deepseek-r1", "mistral", "gemma3"),
			"qwen2.5",
			"http://localhost:11434/api/chat");

		// 9. 自定义HTTP端点
		register(PROVIDER_CUSTOM, "自定义 API", true,
			List.of("custom-model"),
			"custom-model",
			"");
	}

	private static void register(String id, String displayName, boolean isCloud,
		List<String> models, String defaultModel, String defaultApiUrl) {
		REGISTRY.put(id, new ProviderMeta(id, displayName, isCloud, models, defaultModel, defaultApiUrl));
	}

	public static ProviderMeta getProvider(String id) {
		return REGISTRY.getOrDefault(id, REGISTRY.get(PROVIDER_RULE_ENGINE));
	}

	public static Map<String, ProviderMeta> getAllProviders() {
		return Collections.unmodifiableMap(REGISTRY);
	}

	public static String getDisplayName(String id) {
		var p = REGISTRY.get(id);
		return p != null ? p.displayName : "未知后端: " + id;
	}

	public static String getDefaultModel(String id) {
		var p = REGISTRY.get(id);
		return p != null ? p.defaultModel : "Unknown";
	}

	/**
	 * 根据当前配置创建对应的 AIProvider 实例。
	 */
	public static AIProvider createCurrentProvider() {
		AIConfig config = AIConfig.getInstance();
		String providerId = config.getProvider();

		if (PROVIDER_RULE_ENGINE.equals(providerId)) {
			return new RuleEngineProvider();
		}

		ProviderMeta meta = getProvider(providerId);

		// Provider 专用 URL + Key + Model，都有兜底逻辑
		String apiUrl = config.getApiUrlForProvider(providerId);
		String apiKey = config.getApiKeyForProvider(providerId);
		String model = config.getModelForProvider(providerId);

		return new LLMApiProvider(providerId, meta.displayName, apiUrl, apiKey, model, config.getTimeoutSeconds(), config.getMaxTokens());
	}

	/** Provider 元数据 */
	public record ProviderMeta(
		String id,
		String displayName,
		boolean isCloud,
		List<String> availableModels,
		String defaultModel,
		String defaultApiUrl
	) {}
}
