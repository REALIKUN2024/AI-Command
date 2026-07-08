package com.realikun.aicommand.ai;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * AI 后端接口 — 所有 AI Provider 实现此接口。
 * 采用 SPI 插件模式，玩家可通过 ModMenu 选择不同的后端。
 */
public interface AIProvider {

	/** Provider唯一标识，如 "rule_engine", "claude", "deepseek" */
	String getId();

	/** 显示名称，如 "本地规则引擎", "Claude (Anthropic)" */
	String getDisplayName();

	/** 是否为云端API（需要联网） */
	boolean isCloud();

	/** 获取此Provider支持的模型列表 */
	List<String> getAvailableModels();

	/** 获取默认模型 */
	String getDefaultModel();

	/**
	 * 向AI发送请求，返回生成的Minecraft指令。
	 * @param userInput 玩家的自然语言输入
	 * @param systemPrompt 系统提示词（包含MC指令格式参考）
	 * @return 生成的Minecraft指令字符串
	 */
	CompletableFuture<String> generateCommand(String userInput, String systemPrompt);
}
