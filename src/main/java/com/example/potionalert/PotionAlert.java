package com.example.potionalert;

import com.example.potionalert.audio.ExternalSoundPlayer;
import com.example.potionalert.audio.SoundLibrary;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;

/**
 * Клиентский entrypoint мода Potion Alert.
 *
 * <p>Мод полностью клиентский: он ничего не отправляет на сервер и работает
 * на любом сервере (и в одиночной игре). Вся логика строится на
 * {@link ClientTickEvents#END_CLIENT_TICK} и на данных, которые ванильный клиент
 * и так синхронизирует (список эффектов зелий у локального игрока).
 */
public class PotionAlert implements ClientModInitializer {
	public static final String MOD_ID = "potion-alert";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static final EffectAlertTracker TRACKER = new EffectAlertTracker();

	private static PotionAlertConfig config = new PotionAlertConfig();
	private static Path configFile;
	private static boolean warnedMissingSound;

	@Override
	public void onInitializeClient() {
		// 1. Создаём config/potion-alert/ и config/potion-alert/sounds/,
		//    кладём туда README.txt с инструкцией.
		Path root = SoundLibrary.init();

		// 2. Загружаем (или создаём) config/potion-alert/config.json
		configFile = root.resolve("config.json");
		config = PotionAlertConfig.load(configFile);

		// 3. Клиентские команды /potionalert ...
		PotionAlertCommand.register();

		// 4. Главный тик: следим за эффектами.
		ClientTickEvents.END_CLIENT_TICK.register(PotionAlert::onEndClientTick);

		List<Path> sounds = SoundLibrary.list();
		LOGGER.info("[Potion Alert] Папка со звуками: {}", SoundLibrary.directory());
		LOGGER.info("[Potion Alert] Найдено аудиофайлов: {} (используется: {})",
				sounds.size(), describeSound());
		LOGGER.info("[Potion Alert] Конфиг: {} | громкость {}%, питч {}", configFile,
				config.volumePercent(), config.pitch);
	}

	private static void onEndClientTick(MinecraftClient client) {
		if (client.player == null || client.world == null) {
			TRACKER.reset();
			return;
		}

		if (!config.enabled) {
			TRACKER.reset();
			return;
		}

		// shouldAlert() сам следит за флагом «уже предупредили»,
		// поэтому звук не повторяется каждый тик.
		if (TRACKER.shouldAlert(client.player, config.warningTicks)) {
			playSound();
		}
	}

	/**
	 * Воспроизводит внешний файл из config/potion-alert/sounds/.
	 *
	 * <p>Если файла нет (или громкость 0), проигрывается ванильный
	 * «note block pling» как страховка, чтобы предупреждение не потерялось.
	 *
	 * @return {@code true}, если играл пользовательский файл
	 */
	public static boolean playSound() {
		Path file = SoundLibrary.resolve(config.soundFile);

		if (file == null) {
			if (!warnedMissingSound) {
				warnedMissingSound = true;
				LOGGER.warn("[Potion Alert] В папке {} нет .ogg/.wav файлов. "
						+ "Пока играю ванильный звук — положите туда свой файл!",
						SoundLibrary.directory());
			}

			playVanillaFallback();
			return false;
		}

		ExternalSoundPlayer.play(file, config.volume, config.pitch);
		return true;
	}

	/** Ванильный звук на случай, если пользовательский файл ещё не положен. */
	private static void playVanillaFallback() {
		MinecraftClient client = MinecraftClient.getInstance();

		if (client.getSoundManager() == null) {
			return;
		}

		client.getSoundManager().play(PositionedSoundInstance.master(
				SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(),
				config.pitch,
				Math.max(0.05f, config.volume)));
	}

	public static String describeSound() {
		Path file = SoundLibrary.resolve(config.soundFile);
		return file == null ? "<нет файла>" : file.getFileName().toString();
	}

	public static PotionAlertConfig config() {
		return config;
	}

	public static EffectAlertTracker tracker() {
		return TRACKER;
	}

	public static Path configFile() {
		return configFile;
	}

	public static void saveConfig() {
		if (configFile != null) {
			config.save(configFile);
		}
	}

	/** Перечитывает конфиг с диска и сбрасывает флаг уведомления. */
	public static void reloadConfig() {
		if (configFile != null) {
			config = PotionAlertConfig.load(configFile);
		}

		TRACKER.reset();
	}
}
