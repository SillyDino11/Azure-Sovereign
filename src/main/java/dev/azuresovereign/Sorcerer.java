package dev.azuresovereign;

import java.util.ArrayList;
import java.util.List;

/** Per-player server state. */
final class Sorcerer {
	static final int SPECIAL = 4;
	static final int AWAKEN = 5;
	static final int METER_MAX = 100;

	/** A move in progress. Return true when finished. */
	interface Task {
		boolean tick(int age);
	}

	static final class Running {
		final Task task;
		int age;

		Running(Task task) {
			this.task = task;
		}
	}

	boolean enabled;
	boolean awakened;
	float meter;
	int awakenTicks;
	/** Slots 0-3 are the numbered moves, 4 is the special. */
	final int[] cooldowns = new int[5];
	/** No new move may start while this is above zero. */
	int busy;
	/** Ticks during which melee damage is ignored. */
	int iframes;
	/** A queued follow-up that the special key triggers. */
	Runnable followUp;
	int followUpTicks;
	/** Window after awakening in which the special key opens the instant domain. */
	int instantDomainWindow;
	final List<Running> running = new ArrayList<>();

	void offerFollowUp(int ticks, Runnable action) {
		followUp = action;
		followUpTicks = ticks;
	}

	void reset() {
		awakened = false;
		awakenTicks = 0;
		busy = 0;
		iframes = 0;
		followUp = null;
		followUpTicks = 0;
		instantDomainWindow = 0;
		running.clear();
	}
}
