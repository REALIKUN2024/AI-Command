package com.realikun.aicommand.config;

import com.realikun.aicommand.ai.AIProviderRegistry;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.function.*;

public class ModMenuIntegration implements ModMenuApi {
	public ConfigScreenFactory<?> getModConfigScreenFactory() { return AIConfigScreen::new; }

	private static Component tr(String key, Object... args) { return Component.translatable("ai-command.config." + key, args); }

	static class AIConfigScreen extends Screen {
		private final Screen parent;
		private final AIConfig config;
		private static final int GAP = 25, BH = 20;
		private String sp, sm;
		private int scroll, contentH;
		private final java.util.List<AbstractWidget> wl = new ArrayList<>();
		private Scrollbar sb;

		AIConfigScreen(Screen p) { super(Component.translatable("ai-command.config.title")); parent = p; config = AIConfig.getInstance(); sp = config.getProvider(); sm = config.getModelForProvider(sp); }

		protected void init() {
			super.init(); wl.clear(); sb = null;
			int l = width / 2 - 155, r = width / 2 + 155;
			int y = 35 - scroll, vt = 30, vb = height - 45;

			section(y, tr("section_ai").getString()); y += GAP;
			y = row(l, r, y, tr("provider").getString(), AIProviderRegistry.getDisplayName(sp), this::cyclePv);
			y = row(l, r, y, tr("model").getString(), sm, this::cycleMd);
			y += 8;

			section(y, tr("section_connect").getString()); y += GAP;
			y = edit(l, r, y, tr("api_key").getString(), config.getApiKeyForProvider(sp), 512, v -> { config.setApiKey(v); config.setApiKeyForProvider(sp, v); sv(); });
			y = edit(l, r, y, tr("api_url").getString(), config.getApiUrlForProvider(sp), 512, v -> { config.setApiUrl(v); config.setApiUrlForProvider(sp, v); sv(); });
			y += 8;

			section(y, tr("section_behavior").getString()); y += GAP;
			y = editNum(l, r, y, tr("max_tokens").getString(), config.getMaxTokens(), config::setMaxTokens);
			y = editNum(l, r, y, tr("timeout").getString(), config.getTimeoutSeconds(), config::setTimeoutSeconds);
			y = toggle(l, r, y, tr("auto_exec").getString(), config.isAutoExecuteSafe(), v -> { config.setAutoExecuteSafe(v); sv(); rb(); });
			y = row(l, r, y, tr("confirm_method").getString(), config.getConfirmMethod(), () -> { String[] m = {"chat", "command", "both"}; config.setConfirmMethod(m[(java.util.Arrays.asList(m).indexOf(config.getConfirmMethod()) + 1) % 3]); sv(); rb(); });
			y = toggle(l, r, y, tr("log_requests").getString(), config.isLogRequests(), v -> { config.setLogRequests(v); sv(); rb(); });
			y += 8;

			section(y, tr("section_safety").getString()); y += GAP;
			y = dangerBtn(l, r, y);

			contentH = y + scroll + 20;
			int maxScroll = Math.max(0, contentH - (height - 70));
			scroll = Math.min(scroll, maxScroll);

			addRenderableWidget(Button.builder(tr("done"), b -> onClose()).pos(width / 2 - 50, height - 28).size(100, BH).build());
			for (var w : wl) if (w.getY() + w.getHeight() > vt && w.getY() < vb) addRenderableWidget(w);
			wl.clear();

			if (maxScroll > 0) { sb = new Scrollbar(width - 10, vt, vb - vt, () -> scroll, maxScroll, v -> { scroll = v; rb(); }); addRenderableWidget(sb); }
		}

		public boolean mouseScrolled(double mx, double my, double dx, double dy) { int max = Math.max(0, contentH - (height - 70)); scroll = Math.max(0, Math.min(max, scroll - (int)(dy * 20))); rb(); return true; }
		public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) { if (sb != null && sb.dragging) { sb.mouseDragged(e, dx, dy); return true; } return super.mouseDragged(e, dx, dy); }

		public void extractRenderState(GuiGraphicsExtractor dc, int mx, int my, float dt) {
			super.extractRenderState(dc, mx, my, dt);
			dc.centeredText(font, title, width / 2, 12, 0xFFFFFFFF);
			dc.fill(RenderPipelines.GUI, 0, 25, width, 26, 0x22FFFFFF);
		}

		void section(int y, String title) { wl.add(new Lbl(font, width / 2 - 155, y, Component.literal(title).withStyle(ChatFormatting.GRAY))); }
		int row(int l, int r, int y, String label, String value, Runnable action) { wl.add(new Lbl(font, l, y + 5, Component.literal(label).withStyle(ChatFormatting.GRAY))); var btn = Button.builder(Component.literal(value), b -> { action.run(); rb(); }).pos(r - 120, y).size(120, BH).build(); btn.setY(y); wl.add(btn); return y + GAP; }
		int toggle(int l, int r, int y, String label, boolean val, Consumer<Boolean> setter) { wl.add(new Lbl(font, l, y + 5, Component.literal(label).withStyle(ChatFormatting.GRAY))); var btn = Button.builder(tr(val ? "on" : "off"), b -> setter.accept(!val)).pos(r - 120, y).size(120, BH).build(); btn.setY(y); wl.add(btn); return y + GAP; }
		int edit(int l, int r, int y, String label, String val, int max, Consumer<String> setter) { wl.add(new Lbl(font, l, y + 5, Component.literal(label).withStyle(ChatFormatting.GRAY))); var box = new EditBox(font, l, y + 18, r - l, BH, Component.literal(label)); box.setMaxLength(max); box.setValue(val != null ? val : ""); box.setResponder(v -> { setter.accept(v); sv(); }); box.setY(y + 18); wl.add(box); return y + GAP + 16; }
		int editNum(int l, int r, int y, String label, int val, IntConsumer setter) { wl.add(new Lbl(font, l, y + 5, Component.literal(label).withStyle(ChatFormatting.GRAY))); var box = new EditBox(font, l, y + 18, r - l, BH, Component.literal(label)); box.setMaxLength(6); box.setValue(String.valueOf(val)); box.setResponder(v -> { try { setter.accept(v.isEmpty() ? 1 : Integer.parseInt(v)); sv(); } catch (NumberFormatException ignored) {} }); box.setY(y + 18); wl.add(box); return y + GAP + 16; }
		int dangerBtn(int l, int r, int y) { var btn = Button.builder(Component.translatable("ai-command.config.danger_edit", config.getDangerousCommands().size()), b -> { try { minecraft.getClass().getMethod("setScreen", Screen.class).invoke(minecraft, new DangerEditScreen(AIConfigScreen.this)); } catch (Exception ex) {} }).pos(l, y).size(r - l, BH).build(); btn.setY(y); wl.add(btn); return y + GAP; }
		void cyclePv() { var k = new ArrayList<>(AIProviderRegistry.getAllProviders().keySet()); sp = k.get((k.indexOf(sp) + 1) % k.size()); config.setProvider(sp); config.setModelForProvider(sp, AIProviderRegistry.getDefaultModel(sp)); config.setApiUrlForProvider(sp, AIProviderRegistry.getProvider(sp).defaultApiUrl()); sm = config.getModelForProvider(sp); sv(); }
		void cycleMd() { var m = AIProviderRegistry.getProvider(sp).availableModels(); sm = m.get((m.indexOf(sm) + 1) % m.size()); config.setModelForProvider(sp, sm); sv(); }
		void sv() { AIConfig.save(); }
		void rb() { clearWidgets(); init(); }
		public void onClose() { sv(); if (minecraft != null) { try { minecraft.getClass().getMethod("setScreen", Screen.class).invoke(minecraft, parent); } catch (Exception ex) {} } }
		public boolean isPauseScreen() { return false; }
	}

	static class DangerEditScreen extends Screen {
		private final Screen parent;
		private final AIConfig config;
		private int scroll, maxScroll, contentH;
		private EditBox addField;
		private boolean dragging;
		private static final int LIST_TOP = 90, CLIP_Y = 68;

		DangerEditScreen(Screen p) { super(Component.translatable("ai-command.danger.title")); parent = p; config = AIConfig.getInstance(); }

		protected void init() {
			super.init();
			addField = new EditBox(font, width / 2 - 150, 38, 230, 20, Component.translatable("ai-command.danger.add_rule"));
			addField.setMaxLength(200); addField.setHint(Component.translatable("ai-command.danger.input_hint"));
			addRenderableWidget(addField);
			addRenderableWidget(Button.builder(Component.translatable("ai-command.danger.add_btn"), b -> {
				String v = addField.getValue().trim();
				if (!v.isEmpty() && !config.getDangerousCommands().contains(v)) { config.getDangerousCommands().add(v); AIConfig.save(); addField.setValue(""); rebuildWidgets(); }
			}).pos(width / 2 + 90, 38).size(60, 20).build());

			int lb = height - 50;
			int y = LIST_TOP - scroll;
			for (String pattern : new ArrayList<>(config.getDangerousCommands())) {
				if (y + 20 > CLIP_Y && y < lb) {
					addRenderableWidget(Button.builder(Component.literal("§c✕"), b -> {
						config.getDangerousCommands().remove(pattern); AIConfig.save(); rebuildWidgets();
					}).pos(width / 2 - 150, y).size(20, 20).build());
					addRenderableWidget(new Sbl(font, width / 2 - 125, y + 5, Component.literal(pattern).withStyle(ChatFormatting.WHITE)));
				}
				y += 24;
			}
			contentH = y + scroll - LIST_TOP;
			maxScroll = Math.max(0, contentH - (lb - LIST_TOP));
			scroll = Math.min(scroll, maxScroll);
			addRenderableWidget(Button.builder(Component.translatable("ai-command.danger.back"), b -> onClose()).pos(width / 2 - 50, height - 28).size(100, 20).build());
		}

		public boolean mouseScrolled(double mx, double my, double dx, double dy) { scroll = Math.max(0, Math.min(maxScroll, scroll - (int)(dy * 20))); rebuildWidgets(); return true; }
		public boolean mouseClicked(MouseButtonEvent e, boolean dbl) { int lb = height - 50; if (maxScroll > 0 && e.x() >= width - 10 && e.x() <= width - 6 && e.y() >= LIST_TOP && e.y() <= lb) { dragging = true; return true; } return super.mouseClicked(e, dbl); }
		public boolean mouseReleased(MouseButtonEvent e) { dragging = false; return super.mouseReleased(e); }
		public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) { if (!dragging) return super.mouseDragged(e, dx, dy); int lb = height - 50, trackH = lb - LIST_TOP; int thumbH = Math.max(10, trackH * trackH / Math.max(1, trackH + maxScroll)); float ratio = (float)(e.y() - LIST_TOP - thumbH / 2f) / (trackH - thumbH); scroll = Math.max(0, Math.min(maxScroll, (int)(ratio * maxScroll))); rebuildWidgets(); return true; }

		public void extractRenderState(GuiGraphicsExtractor dc, int mx, int my, float dt) {
			super.extractRenderState(dc, mx, my, dt);
			dc.centeredText(font, title, width / 2, 12, 0xFFFFFFFF);
			dc.text(font, Component.translatable("ai-command.danger.add_rule"), width / 2 - 150, 28, 0xFFAAAAAA);
			dc.text(font, Component.translatable("ai-command.danger.existing", config.getDangerousCommands().size()), width / 2 - 150, 68, 0xFFAAAAAA);
			dc.fill(RenderPipelines.GUI, 0, 63, width, 64, 0x22FFFFFF);
			dc.fill(RenderPipelines.GUI, 0, 24, width, 25, 0x22FFFFFF);
			if (maxScroll > 0) { int lb = height - 50, trackH = lb - LIST_TOP; int thumbH = Math.max(10, trackH * trackH / Math.max(1, trackH + maxScroll)); int thumbY = LIST_TOP + (int)((long)(trackH - thumbH) * scroll / Math.max(1, maxScroll)); int sx = width - 10; dc.fill(RenderPipelines.GUI, sx, LIST_TOP, sx + 3, lb, 0x18FFFFFF); dc.fill(RenderPipelines.GUI, sx, thumbY, sx + 3, thumbY + thumbH, dragging ? 0xFFFFFFFF : 0x66FFFFFF); }
		}

		public void onClose() { if (minecraft != null) { try { minecraft.getClass().getMethod("setScreen", Screen.class).invoke(minecraft, parent); } catch (Exception ex) {} } }
		public boolean isPauseScreen() { return false; }
	}

	static class Scrollbar extends AbstractWidget { final int trackH, maxScroll; final IntSupplier getScroll; final IntConsumer setScroll; boolean dragging; Scrollbar(int x, int y, int h, IntSupplier get, int max, IntConsumer set) { super(x, y, 4, h, Component.empty()); trackH = h; maxScroll = max; getScroll = get; setScroll = set; }
		protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float dt) { if (maxScroll <= 0) return; int cur = getScroll.getAsInt(); int thumbH = Math.max(10, (int)((long)trackH * trackH / (trackH + maxScroll))); int thumbY = getY() + (int)((long)(trackH - thumbH) * cur / Math.max(1, maxScroll)); g.fill(RenderPipelines.GUI, getX(), getY(), getX() + 3, getY() + trackH, 0x18FFFFFF); g.fill(RenderPipelines.GUI, getX(), thumbY, getX() + 3, thumbY + thumbH, dragging ? 0xFFFFFFFF : 0x66FFFFFF); }
		public boolean mouseClicked(MouseButtonEvent e, boolean dbl) { if (isMouseOver(e.x(), e.y())) { dragging = true; return true; } return false; }
		public boolean mouseReleased(MouseButtonEvent e) { dragging = false; return false; }
		public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) { if (!dragging) return false; int thumbH = Math.max(10, (int)((long)trackH * trackH / (trackH + maxScroll))); float ratio = (float)(e.y() - getY() - thumbH / 2f) / (trackH - thumbH); setScroll.accept(Math.max(0, Math.min(maxScroll, (int)(ratio * maxScroll)))); return true; }
		protected void updateWidgetNarration(NarrationElementOutput o) {} }

	static class Lbl extends AbstractWidget { private final Font font; Lbl(Font f, int x, int y, Component m) { super(x, y, 200, 15, m); font = f; } protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float d) { g.text(font, getMessage(), getX(), getY(), 0xFFAAAAAA); } protected void updateWidgetNarration(NarrationElementOutput o) {} }
	static class Sbl extends AbstractWidget { private final Font font; Sbl(Font f, int x, int y, Component m) { super(x, y, 300, 12, m); font = f; } protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float d) { g.text(font, getMessage(), getX(), getY(), 0xFFAAAAAA); } protected void updateWidgetNarration(NarrationElementOutput o) {} }
}
