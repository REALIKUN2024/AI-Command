package com.realikun.aicommand;

import com.realikun.aicommand.command.AICommand;
import com.realikun.aicommand.command.AIConfigCommand;
import com.realikun.aicommand.config.AIConfig;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AICommandMod implements ModInitializer {
	public static final String MOD_ID = "ai-command";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		LOGGER.info("AI指令模组 正在初始化...");

		// 加载配置
		AIConfig.load();

		// 注册指令
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			AICommand.register(dispatcher);
			AIConfigCommand.register(dispatcher);
			LOGGER.info("AI指令已注册: /ai, /ai-config");
		});

		LOGGER.info("AI指令模组 初始化完成! 当前后端: {}", AIConfig.getInstance().getProviderDisplayName());
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
