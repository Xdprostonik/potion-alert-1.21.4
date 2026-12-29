package com.example.potionalert;

import com.example.potionalert.audio.SoundLibrary;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Клиентские команды мода. Работают и в одиночной игре, и на серверах:
 * они выполняются локально и сервер о них ничего не знает.
 *
 * <pre>
 * /potionalert                     — статус
 * /potionalert volume 0-100        — громкость
 * /potionalert pitch 0.5-2.0       — тональность
 * /potionalert toggle              — вкл/выкл уведомления
 * /potionalert test                — проиграть звук сейчас
 * /potionalert list                — список файлов в sounds/
 * /potionalert sound file.ogg      — выбрать файл
 * /potionalert reload              — перечитать конфиг
 * </pre>
 *
 * <p>{@code /pa} — короткий псевдоним.
 */
public final class PotionAlertCommand {
	private static final String PREFIX = "[Potion Alert] ";

	private PotionAlertCommand() {
	}

	public static void register() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
			dispatcher.register(build("potionalert"));
			dispatcher.register(build("pa"));
		});
	}

	private static LiteralArgumentBuilder<FabricClientCommandSource> build(String name) {
		return ClientCommandManager.literal(name)
				.executes(context -> status(context.getSource()))
				.then(ClientCommandManager.literal("status")
						.executes(context -> status(context.getSource())))
				.then(ClientCommandManager.literal("volume")
						.executes(context -> {
							context.getSource().sendFeedback(info("Громкость: "
									+ PotionAlert.config().volumePercent() + " %"));
							return 1;
						})
						.then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100))
								.executes(context -> {
									int value = IntegerArgumentType.getInteger(context, "percent");
									PotionAlert.config().setVolumePercent(value);
									PotionAlert.saveConfig();
									context.getSource().sendFeedback(info("Громкость: " + value + " %"));
									return 1;
								})))
				.then(ClientCommandManager.literal("pitch")
						.executes(context -> {
							context.getSource().sendFeedback(info(String.format(Locale.ROOT,
									"Питч: %.2f", PotionAlert.config().pitch)));
							return 1;
						})
						.then(ClientCommandManager.argument("value",
										DoubleArgumentType.doubleArg(PotionAlertConfig.MIN_PITCH,
												PotionAlertConfig.MAX_PITCH))
								.executes(context -> {
									double value = DoubleArgumentType.getDouble(context, "value");
									PotionAlert.config().setPitch(value);
									PotionAlert.saveConfig();
									context.getSource().sendFeedback(info(String.format(Locale.ROOT,
											"Питч: %.2f", PotionAlert.config().pitch)));
									return 1;
								})))
				.then(ClientCommandManager.literal("toggle")
						.executes(context -> {
							PotionAlertConfig config = PotionAlert.config();
							config.enabled = !config.enabled;
							PotionAlert.saveConfig();
							context.getSource().sendFeedback(info(config.enabled
									? "Уведомления включены"
									: "Уведомления выключены"));
							return 1;
						}))
				.then(ClientCommandManager.literal("test")
						.executes(context -> {
							boolean customPlayed = PotionAlert.playSound();

							if (customPlayed) {
								context.getSource().sendFeedback(info("Играю: " + PotionAlert.describeSound()));
							} else {
								context.getSource().sendFeedback(info("Свой файл не найден в "
										+ SoundLibrary.directory() + " — сыграл ванильный звук"));
							}

							return 1;
						}))
				.then(ClientCommandManager.literal("list")
						.executes(context -> {
							List<Path> files = SoundLibrary.list();

							if (files.isEmpty()) {
								context.getSource().sendError(error("Папка " + SoundLibrary.directory()
										+ " пуста. Положите туда .ogg или .wav"));
								return 0;
							}

							StringBuilder builder = new StringBuilder("Файлы (" + files.size() + "): ");

							for (int i = 0; i < files.size(); i++) {
								if (i > 0) {
									builder.append(", ");
								}

								builder.append(files.get(i).getFileName());
							}

							context.getSource().sendFeedback(info(builder.toString()));
							return files.size();
						}))
				.then(ClientCommandManager.literal("sound")
						.then(ClientCommandManager.argument("file", StringArgumentType.greedyString())
								.executes(context -> {
									String wanted = StringArgumentType.getString(context, "file");
									PotionAlert.config().soundFile = wanted;
									PotionAlert.saveConfig();
									Path resolved = SoundLibrary.resolve(wanted);

									if (resolved == null) {
										context.getSource().sendError(error("Файл не найден, папка "
												+ "sounds пуста: " + SoundLibrary.directory()));
										return 0;
									}

									context.getSource().sendFeedback(info("Выбран файл: "
											+ resolved.getFileName()));
									return 1;
								})))
				.then(ClientCommandManager.literal("reload")
						.executes(context -> {
							PotionAlert.reloadConfig();
							context.getSource().sendFeedback(info("Конфиг перечитан. "
									+ "Звук: " + PotionAlert.describeSound()));
							return 1;
						}));
	}

	private static int status(FabricClientCommandSource source) {
		PotionAlertConfig config = PotionAlert.config();
		int remaining = EffectAlertTracker.remainingTicks(source.getPlayer());

		source.sendFeedback(info("--- Potion Alert ---"));
		source.sendFeedback(info("Уведомления: " + (config.enabled ? "вкл" : "выкл")));
		source.sendFeedback(info(String.format(Locale.ROOT,
				"Громкость: %d %%, питч: %.2f", config.volumePercent(), config.pitch)));
		source.sendFeedback(info(String.format(Locale.ROOT,
				"Предупреждать за %.1f сек (%d тиков)",
				config.warningTicks / 20.0, config.warningTicks)));
		source.sendFeedback(info("Звук: " + PotionAlert.describeSound()));
		source.sendFeedback(info("Папка: " + SoundLibrary.directory()));
		source.sendFeedback(info(remaining == Integer.MAX_VALUE
				? "Сила/Скорость: нет активных эффектов"
				: String.format(Locale.ROOT, "До конца ближайшего эффекта: %.1f сек", remaining / 20.0)));
		return 1;
	}

	private static Text info(String message) {
		return Text.literal(PREFIX + message).formatted(Formatting.GRAY);
	}

	private static Text error(String message) {
		return Text.literal(PREFIX + message).formatted(Formatting.RED);
	}
}
