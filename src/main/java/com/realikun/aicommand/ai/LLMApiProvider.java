package com.realikun.aicommand.ai;

import com.google.gson.*;
import com.realikun.aicommand.AICommandMod;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 通用 LLM API Provider — 支持 OpenAI 兼容 API (DeepSeek/Qwen/GLM/Kimi/自定义)
 * 以及 Anthropic Claude API 和 Ollama 本地 API。
 */
public class LLMApiProvider implements AIProvider {
	private static final Gson GSON = new Gson();
	private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(10))
		.build();

	private final String id;
	private final String displayName;
	private final String apiUrl;
	private final String apiKey;
	private final String model;
	private final int timeoutSeconds;
	private final int maxTokens;

	public LLMApiProvider(String id, String displayName, String apiUrl, String apiKey, String model, int timeoutSeconds, int maxTokens) {
		this.id = id;
		this.displayName = displayName;
		this.apiUrl = apiUrl;
		this.apiKey = apiKey;
		this.model = model;
		this.timeoutSeconds = timeoutSeconds;
		this.maxTokens = maxTokens;
	}

	@Override public String getId() { return id; }
	@Override public String getDisplayName() { return displayName; }
	@Override public boolean isCloud() { return true; }
	@Override public List<String> getAvailableModels() { return List.of(model); }
	@Override public String getDefaultModel() { return model; }

	@Override
	public CompletableFuture<String> generateCommand(String userInput, String systemPrompt) {
		if (apiKey == null || apiKey.isBlank()) {
			return CompletableFuture.completedFuture(
				"{\"commands\":[],\"explanation\":\"错误: 未配置 API Key。请使用 /ai-config apikey <your-key> 设置 API Key。\"}"
			);
		}
		if (apiUrl == null || apiUrl.isBlank()) {
			return CompletableFuture.completedFuture(
				"{\"commands\":[],\"explanation\":\"错误: 未配置 API URL。\"}"
			);
		}

		return CompletableFuture.supplyAsync(() -> {
			try {
				boolean isAnthropic = apiUrl.contains("anthropic.com");
				boolean isOllama = apiUrl.contains("ollama");

				// URL 自动补全：如果用户只填了 base URL（无路径），自动追加端点
				String effectiveUrl = normalizeUrl(apiUrl, isAnthropic, isOllama);

				String requestBody;
				if (isAnthropic) {
					requestBody = buildClaudeRequest(systemPrompt, userInput);
				} else if (isOllama) {
					requestBody = buildOllamaRequest(systemPrompt, userInput);
				} else {
					requestBody = buildOpenAIRequest(systemPrompt, userInput);
				}

				HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
					.uri(URI.create(effectiveUrl))
					.header("Content-Type", "application/json")
					.timeout(Duration.ofSeconds(timeoutSeconds))
					.POST(HttpRequest.BodyPublishers.ofString(requestBody));

				if (isAnthropic) {
					requestBuilder.header("x-api-key", apiKey);
					requestBuilder.header("anthropic-version", "2023-06-01");
				} else {
					requestBuilder.header("Authorization", "Bearer " + apiKey);
				}

				HttpRequest request = requestBuilder.build();

				// 写入日志
				if (com.realikun.aicommand.config.AIConfig.getInstance().isLogRequests()) {
					AICommandMod.LOGGER.info("AI请求: URL={} Model={} Key={}...{} Body={}",
						effectiveUrl, model,
						apiKey.substring(0, Math.min(6, apiKey.length())),
						apiKey.substring(Math.max(0, apiKey.length() - 4)),
						requestBody);
				}

				HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());

				if (response.statusCode() == 401) {
					AICommandMod.LOGGER.error("AI API 401 Unauthorized. URL={}, Model={}", effectiveUrl, model);
					return errorResult(
						"❌ API 认证失败 (401)！\n" +
						"  当前后端: " + displayName + "\n" +
						"  API URL: " + effectiveUrl + "\n" +
						"  模型: " + model + "\n" +
						"  API Key: " + apiKey.substring(0, Math.min(6, apiKey.length())) + "***\n\n" +
						"可能原因:\n" +
						"1. API Key 不正确或已过期\n" +
						"2. API Key 格式不对（注意不要有多余空格）\n" +
						"3. 模型名称错误（当前: " + model + "）\n" +
						"4. URL 与 Provider 不匹配\n\n" +
						"请用 /ai-config 检查配置，或 /ai-config test 测试连接"
					);
				}

				if (response.statusCode() == 404) {
					AICommandMod.LOGGER.error("AI API 404 Not Found. URL={}", apiUrl);
					return errorResult(
						"❌ API 端点未找到 (404)！\n" +
						"  URL: " + apiUrl + "\n\n" +
						"请检查 API URL 是否正确。注意有些 Provider 的完整路径可能不同。"
					);
				}

				if (response.statusCode() != 200) {
					AICommandMod.LOGGER.error("AI API 返回错误 {}: body={}", response.statusCode(), response.body());
					return errorResult(
						"❌ API 返回错误 " + response.statusCode() + "\n" +
						"  详情: " + response.body().substring(0, Math.min(300, response.body().length()))
					);
				}

				String content = extractContent(response.body());
					if (com.realikun.aicommand.config.AIConfig.getInstance().isLogRequests())
					AICommandMod.LOGGER.info("AI响应: {}", content);
				return content;

			} catch (java.net.http.HttpTimeoutException e) {
				AICommandMod.LOGGER.error("AI API 超时", e);
				return errorResult("AI API 请求超时（" + timeoutSeconds + "秒）。请检查网络连接或增加超时时间。");
			} catch (Exception e) {
				AICommandMod.LOGGER.error("AI API 请求失败 url={}", apiUrl, e);
				return errorResult("AI API 请求失败: " + e.getMessage());
			}
		});
	}

	// ====== 请求构建 ======

	private String buildOpenAIRequest(String systemPrompt, String userInput) {
		JsonObject body = new JsonObject();
		body.addProperty("model", model);

		JsonArray messages = new JsonArray();

		JsonObject sysMsg = new JsonObject();
		sysMsg.addProperty("role", "system");
		sysMsg.addProperty("content", systemPrompt);
		messages.add(sysMsg);

		JsonObject userMsg = new JsonObject();
		userMsg.addProperty("role", "user");
		userMsg.addProperty("content", userInput);
		messages.add(userMsg);

		body.add("messages", messages);
		body.addProperty("temperature", 0.3);
		body.addProperty("max_tokens", maxTokens);

		return GSON.toJson(body);
	}

	private String buildClaudeRequest(String systemPrompt, String userInput) {
		JsonObject body = new JsonObject();
		body.addProperty("model", model);
		body.addProperty("max_tokens", maxTokens);
		body.addProperty("system", systemPrompt);

		JsonArray messages = new JsonArray();
		JsonObject userMsg = new JsonObject();
		userMsg.addProperty("role", "user");
		userMsg.addProperty("content", userInput);
		messages.add(userMsg);

		body.add("messages", messages);

		return GSON.toJson(body);
	}

	private String buildOllamaRequest(String systemPrompt, String userInput) {
		JsonObject body = new JsonObject();
		body.addProperty("model", model);
		body.addProperty("stream", false);
		body.addProperty("system", systemPrompt);
		body.addProperty("prompt", userInput);

		JsonObject options = new JsonObject();
		options.addProperty("temperature", 0.3);
		body.add("options", options);

		return GSON.toJson(body);
	}

	// ====== 响应解析 ======

	private String extractContent(String responseBody) {
		try {
			JsonObject resp = JsonParser.parseString(responseBody).getAsJsonObject();

			if (resp.has("content")) {
				JsonElement content = resp.get("content");
				if (content.isJsonArray()) {
					var arr = content.getAsJsonArray();
					if (!arr.isEmpty()) {
						return arr.get(0).getAsJsonObject().get("text").getAsString();
					}
				} else if (content.isJsonPrimitive()) {
					return content.getAsString();
				}
			}

			if (resp.has("response")) {
				return extractJson(resp.get("response").getAsString());
			}

			if (resp.has("choices")) {
				var choices = resp.getAsJsonArray("choices");
				if (!choices.isEmpty()) {
					var choice = choices.get(0).getAsJsonObject();
					var message = choice.getAsJsonObject("message");
					return extractJson(message.get("content").getAsString());
				}
			}

			AICommandMod.LOGGER.warn("无法解析AI响应格式: {}", responseBody);
			return errorResult("无法解析 AI 响应格式。请检查 Provider 和模型配置是否正确。");

		} catch (Exception e) {
			AICommandMod.LOGGER.error("解析AI响应失败", e);
			return errorResult("解析 AI 响应失败: " + e.getMessage());
		}
	}

	private String extractJson(String text) {
		text = text.trim();
		// 1) 提取markdown代码块 ```json ... ```
		int codeStart = text.indexOf("```json");
		if (codeStart < 0) codeStart = text.indexOf("```");
		if (codeStart >= 0) {
			int contentStart = text.indexOf("\n", codeStart) + 1;
			int codeEnd = text.indexOf("```", contentStart);
			if (codeEnd > contentStart)
				text = text.substring(contentStart, codeEnd).trim();
		}
		// 2) 提取最外层 { ... } JSON对象（兼容LLM在前面加了解释文字的情况）
		int braceStart = text.indexOf('{');
		int braceEnd = text.lastIndexOf('}');
		if (braceStart >= 0 && braceEnd > braceStart)
			text = text.substring(braceStart, braceEnd + 1);
		return text.trim();
	}

	/**
	 * URL 自动补全：如果用户只填了裸域名（如 https://api.deepseek.com），
	 * 自动追加正确的 API 端点路径，避免 404。
	 */
	private static String normalizeUrl(String url, boolean isAnthropic, boolean isOllama) {
		try {
			URI uri = URI.create(url);
			String path = uri.getPath();
			if (path == null || path.isEmpty() || path.equals("/")) {
				if (isAnthropic) {
					return url.replaceAll("/+$", "") + "/v1/messages";
				} else if (isOllama) {
					return url.replaceAll("/+$", "") + "/api/chat";
				} else {
					return url.replaceAll("/+$", "") + "/chat/completions";
				}
			}
		} catch (Exception ignored) {}
		return url;
	}

	private String errorResult(String explanation) {
		JsonObject root = new JsonObject();
		root.add("commands", new JsonArray());
		root.addProperty("explanation", explanation);
		return GSON.toJson(root);
	}
}
