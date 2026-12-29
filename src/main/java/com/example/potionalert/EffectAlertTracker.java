package com.example.potionalert;

import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;

/**
 * Логика «предупредить за 5 секунд до конца эффекта».
 *
 * <p>Особенности:
 * <ul>
 *     <li>Сила (Strength) и Скорость (Speed) используют <b>один общий</b> таймер:
 *     берётся минимальный остаток среди этих двух эффектов.</li>
 *     <li>Звук играет ровно один раз при пересечении отметки
 *     {@code warningTicks} (по умолчанию 100 тиков = 5 секунд) — за это
 *     отвечает флаг {@link #alerted}.</li>
 *     <li>Флаг сбрасывается, когда эффектов нет, когда эффект обновили/выпили
 *     заново (остаток снова стал больше 100 тиков), и при повторном коротком
 *     наложении эффекта (остаток вырос по сравнению с предыдущим тиком).</li>
 * </ul>
 */
public final class EffectAlertTracker {
	public static final int DEFAULT_WARNING_TICKS = 100;

	private boolean alerted;
	private int lastRemaining = Integer.MAX_VALUE;

	/** Полный сброс — например, при выходе из мира или выключении мода. */
	public void reset() {
		alerted = false;
		lastRemaining = Integer.MAX_VALUE;
	}

	public boolean isAlerted() {
		return alerted;
	}

	/**
	 * Вызывается каждый клиентский тик.
	 *
	 * @return {@code true} только в тот тик, когда нужно проиграть звук
	 */
	public boolean shouldAlert(ClientPlayerEntity player, int warningTicks) {
		int remaining = remainingTicks(player);

		// Эффектов нет — сбрасываем всё, ждём следующего зелья.
		if (remaining == Integer.MAX_VALUE) {
			reset();
			return false;
		}

		// Эффект обновили (выпили заново, зашли в маяк и т.п.) — флаг снимаем,
		// чтобы следующее пересечение 5 секунд снова сработало.
		if (remaining > warningTicks) {
			alerted = false;
			lastRemaining = remaining;
			return false;
		}

		// Остаток вырос, хотя всё ещё <= 100 тиков — значит эффект наложили заново.
		if (remaining > lastRemaining) {
			alerted = false;
		}

		lastRemaining = remaining;

		if (alerted) {
			return false; // уже предупредили — молчим до сброса флага
		}

		alerted = true;
		return true;
	}

	/**
	 * Минимальный остаток (в тиках) среди Силы и Скорости.
	 *
	 * @return {@link Integer#MAX_VALUE}, если ни одного из эффектов нет
	 */
	public static int remainingTicks(ClientPlayerEntity player) {
		if (player == null) {
			return Integer.MAX_VALUE;
		}

		int remaining = Integer.MAX_VALUE;
		remaining = min(remaining, player.getStatusEffect(StatusEffects.STRENGTH));
		remaining = min(remaining, player.getStatusEffect(StatusEffects.SPEED));
		return remaining;
	}

	private static int min(int current, StatusEffectInstance instance) {
		if (instance == null || instance.isInfinite()) {
			return current;
		}

		int duration = instance.getDuration();
		if (duration < 0) {
			return current;
		}

		return Math.min(current, duration);
	}
}
