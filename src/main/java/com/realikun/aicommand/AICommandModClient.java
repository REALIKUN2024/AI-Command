package com.realikun.aicommand;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AICommandModClient implements ClientModInitializer {
	private static final Logger LOGGER = LoggerFactory.getLogger(AICommandMod.MOD_ID);

	@Override
	public void onInitializeClient() {
		LOGGER.info("AI指令模组 客户端初始化完成");
	}
}
