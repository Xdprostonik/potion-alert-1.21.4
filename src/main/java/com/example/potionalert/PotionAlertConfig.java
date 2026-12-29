package com.example.potionalert;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Простой конфиг мода: config/potion-alert/config.json
 *
 * <p>Файл можно править руками — при следующем запуске (или по команде
 * {@code /potionalert reload}) он будет перечитан и нормализован.
 */
public final class PotionAlertConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static final float MIN_PITCH = 0.5f;
	public static final float MAX_PITCH = 2.0f;
	public static final int MIN_WARNING_TICKS = 20;
	public static final int MAX_WARNING_TICKS = 1200;

	/** Громкость 0.0 – 1.0 (в команде — 0–100 %). */
	public float volume = 0.8f;

	/** Тональность/скорость 0.5 – 2.0. */
	public float pitch = 1.0f;

	/** За сколько тиков до конца эффекта играть звук (100 тиков = 5 сек). */
	public int warningTicks = EffectAlertTracker.DEFAULT_WARNING_TICKS;

	/** Выключатель уведомлений целиком. */
	public boolean enabled = true;

	/**
	 * Имя файла из config/potion-alert/sounds/ (например {@code alert.ogg}).
	 * Пустая строка — брать первый найденный .ogg/.wav.
	 */
	public String soundFile = "";

	public int volumePercent() {
		return Math.round(volume * 100.0f);
	}

	public void setVolumePercent(int percent) {
		int clamped = Math.max(0, Math.min(100, percent));
		volume = clamped / 100.0f;
	}

	public void setPitch(double value) {
		pitch = (float) Math.max(MIN_PITCH, Math.min(MAX_PITCH, value));
	}

	public void sanitize() {
		if (Float.isNaN(volume)) {
			volume = 0.8f;
		}

		volume = Math.max(0.0f, Math.min(1.0f, volume));

		if (Float.isNaN(pitch)) {
			pitch = 1.0f;
		}

		pitch = Math.max(MIN_PITCH, Math.min(MAX_PITCH, pitch));
		warningTicks = Math.max(MIN_WARNING_TICKS, Math.min(MAX_WARNING_TICKS, warningTicks));

		if (soundFile == null) {
			soundFile = "";
		}
	}

	public static PotionAlertConfig load(Path file) {
		PotionAlertConfig config = new PotionAlertConfig();

		if (Files.exists(file)) {
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				PotionAlertConfig loaded = GSON.fromJson(reader, PotionAlertConfig.class);

				if (loaded != null) {
					config = loaded;
				}
			} catch (IOException | JsonSyntaxException e) {
				PotionAlert.LOGGER.warn("[Potion Alert] Не удалось прочитать {}: {}", file, e.toString());
			}
		}

		config.sanitize();
		config.save(file);
		return config;
	}

	public void save(Path file) {
		try {
			Path parent = file.getParent();

			if (parent != null) {
				Files.createDirectories(parent);
			}

			try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
				GSON.toJson(this, writer);
			}
		} catch (IOException e) {
			PotionAlert.LOGGER.error("[Potion Alert] Не удалось сохранить {}", file, e);
		}
	}
}
