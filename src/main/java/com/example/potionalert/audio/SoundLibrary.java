package com.example.potionalert.audio;

import com.example.potionalert.PotionAlert;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Папка с пользовательскими звуками: {@code config/potion-alert/sounds/}
 *
 * <p>При запуске игры папка создаётся автоматически вместе с README.txt.
 * Поддерживаются {@code .ogg} и {@code .wav}.
 */
public final class SoundLibrary {
	private static final String README = """
			Potion Alert — сюда кладём свой звук
			===================================

			Положите в эту папку ОДИН (или несколько) аудиофайлов:

			  alert.ogg   — формат Ogg Vorbis (как звуки Minecraft)
			  alert.wav   — WAV, 16 бит PCM (моно или стерео)

			Если файлов несколько, мод берёт первый по алфавиту,
			либо тот, что выбран командой:

			  /potionalert sound alert.ogg
			  /potionalert list        — показать все найденные файлы
			  /potionalert test        — проиграть звук прямо сейчас

			После добавления/замены файла игру перезапускать не нужно:
			звук читается с диска в момент срабатывания.
			Достаточно команды  /potionalert reload  (перечитать конфиг).

			Громкость: /potionalert volume 0-100
			Тональность: /potionalert pitch 0.5-2.0
			Вкл/выкл: /potionalert toggle

			Важно: файл должен быть настоящим Ogg Vorbis / PCM WAV.
			Переименованный .mp3 работать не будет — сконвертируйте его,
			например, в Audacity (Экспорт -> Ogg Vorbis).
			""";

	private static Path soundsDir;

	private SoundLibrary() {
	}

	/**
	 * Создаёт {@code config/potion-alert/sounds/} и README.txt.
	 *
	 * @return корневая папка мода ({@code config/potion-alert})
	 */
	public static Path init() {
		Path root = FabricLoader.getInstance().getConfigDir().resolve(PotionAlert.MOD_ID);
		soundsDir = root.resolve("sounds");

		try {
			Files.createDirectories(soundsDir);
			Path readme = soundsDir.resolve("README.txt");

			if (!Files.exists(readme)) {
				Files.writeString(readme, README, StandardCharsets.UTF_8);
			}
		} catch (IOException e) {
			PotionAlert.LOGGER.error("[Potion Alert] Не удалось создать папку со звуками {}", soundsDir, e);
		}

		return root;
	}

	public static Path directory() {
		return soundsDir;
	}

	public static boolean isSupported(Path path) {
		String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
		return name.endsWith(".ogg") || name.endsWith(".wav");
	}

	/** Все поддерживаемые аудиофайлы в папке, отсортированные по имени. */
	public static List<Path> list() {
		if (soundsDir == null || !Files.isDirectory(soundsDir)) {
			return List.of();
		}

		List<Path> files = new ArrayList<>();

		try (Stream<Path> stream = Files.list(soundsDir)) {
			stream.filter(Files::isRegularFile)
					.filter(SoundLibrary::isSupported)
					.sorted(Comparator.comparing(path -> path.getFileName().toString().toLowerCase(Locale.ROOT)))
					.forEach(files::add);
		} catch (IOException e) {
			PotionAlert.LOGGER.warn("[Potion Alert] Не удалось прочитать папку {}", soundsDir, e);
		}

		return files;
	}

	/**
	 * Выбирает файл для воспроизведения.
	 *
	 * @param preferred имя из конфига (может быть пустым)
	 * @return путь к файлу или {@code null}, если в папке ничего нет
	 */
	public static Path resolve(String preferred) {
		List<Path> files = list();

		if (files.isEmpty()) {
			return null;
		}

		if (preferred != null && !preferred.isBlank()) {
			String wanted = preferred.trim().toLowerCase(Locale.ROOT);

			for (Path file : files) {
				if (file.getFileName().toString().toLowerCase(Locale.ROOT).equals(wanted)) {
					return file;
				}
			}

			// Разрешаем указывать имя без расширения: /potionalert sound alert
			for (Path file : files) {
				String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
				int dot = name.lastIndexOf('.');

				if (dot > 0 && name.substring(0, dot).equals(wanted)) {
					return file;
				}
			}
		}

		return files.get(0);
	}
}
