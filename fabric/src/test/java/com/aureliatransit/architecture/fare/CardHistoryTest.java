package com.aureliatransit.architecture.fare;

import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CardHistoryTest {

	@Test
	void dailyCapSurvivesHistoryEvictionAndReload() {
		final FarePolicy policy = FarePolicy.parse(10, 0, 80, "");
		NbtCompound card = new NbtCompound();
		int charged = 0;
		for (int i = 0; i < 20; i++) {
			CardHistory.recordTap(card, new CardHistory.Tap("A", true, 0, 1));
			final int fare = policy.quote("A", "B", CardHistory.dailySpend(card, 1));
			charged += fare;
			CardHistory.recordTap(card, new CardHistory.Tap("B", false, fare, 1));
			card = card.copy();
		}
		assertEquals(80, charged);
		assertEquals(80, CardHistory.dailySpend(card, 1));
		assertEquals(16, card.getList("AtaTaps", 10).size());
		assertEquals(0, CardHistory.dailySpend(card, CardHistory.DAY_MILLIS));
		CardHistory.recordTap(card, new CardHistory.Tap("B", false, 10, CardHistory.DAY_MILLIS));
		assertEquals(10, CardHistory.dailySpend(card, CardHistory.DAY_MILLIS));
	}

	@Test
	void oldCardSeedsTotalFromRetainedHistory() {
		final NbtCompound card = new NbtCompound();
		CardHistory.recordTap(card, new CardHistory.Tap("A", false, 7, 1));
		final NbtCompound legacy = new NbtCompound();
		legacy.put("AtaTaps", card.get("AtaTaps").copy());
		assertEquals(7, CardHistory.dailySpend(legacy, 1));
		CardHistory.recordTap(legacy, new CardHistory.Tap("B", false, 4, 1));
		assertEquals(11, CardHistory.dailySpend(legacy, 1));
	}

	@Test
	void capHoldsWhenTheClockGoesBackADay() {
		final FarePolicy policy = FarePolicy.parse(10, 0, 20, "");
		final NbtCompound card = new NbtCompound();
		final int[] charged = new int[2];
		for (final int day : new int[]{0, 0, 1, 0, 1}) {
			final long now = day * CardHistory.DAY_MILLIS + 1;
			final int fare = policy.quote("A", "B", CardHistory.dailySpend(card, now));
			charged[day] += fare;
			CardHistory.recordTap(card, new CardHistory.Tap("B", false, fare, now));
		}
		assertEquals(20, charged[0]);
		assertEquals(20, charged[1]);
	}

	@Test
	void largeZoneProductsAreCappedBeforeNarrowing() {
		assertEquals(75, FarePolicy.parse(10, 100000, 80, "A=30000").quote("A", "B", 5));
		assertEquals(Integer.MAX_VALUE, FarePolicy.parse(10, 100000, 0, "A=30000").quote("A", "B", 0));
	}
}
