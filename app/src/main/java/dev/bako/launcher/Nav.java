package dev.bako.launcher;

import java.util.List;

/** All navigation works in logical positions, independent of scale, locale and visible banners. */
final class Nav {
  static final int UP = 0, DOWN = 1, LEFT = 2, RIGHT = 3;
  static final int ALL = -3, INPUTS = -2, SETTINGS = -1, SLOT_COUNT = 10, COLUMNS = 5;
  static final int LIBRARY_COLS = 6, PAGE = 24;

  static int bound(int x, int max) {
    return Math.max(0, Math.min(x, max));
  }

  static boolean bottom(int slot) {
    return slot >= COLUMNS && slot < SLOT_COUNT;
  }

  static boolean returnToShortcuts(int origin, int focus, int direction) {
    return bottom(origin) && direction == UP && focus >= 0 && focus < LIBRARY_COLS;
  }

  static int home(int index, int direction, int anchor, boolean selecting) {
    if (index < 0) {
      if (direction == LEFT) return Math.max(ALL, index - 1);
      if (direction == RIGHT) return Math.min(SETTINGS, index + 1);
      if (direction == DOWN) return index == ALL ? bound(anchor, 2) : (index == INPUTS ? 3 : 4);
      return index;
    }
    int col = index % COLUMNS;
    if (direction == LEFT && col > 0) return index - 1;
    if (direction == RIGHT && col < COLUMNS - 1) return index + 1;
    if (direction == DOWN && index < COLUMNS) return index + COLUMNS;
    if (direction == UP) {
      if (index >= COLUMNS) return index - COLUMNS;
      if (!selecting) return col < 3 ? ALL : col == 3 ? INPUTS : SETTINGS;
    }
    return index;
  }

  static int grid(int index, int direction, int count, int preferredCol) {
    if (count < 1) return 0;
    int row = index / LIBRARY_COLS, col = index % LIBRARY_COLS;
    if (direction == LEFT && col > 0) return index - 1;
    if (direction == RIGHT && col < LIBRARY_COLS - 1 && index < count - 1) return index + 1;
    if (direction == UP && row > 0)
      return (row - 1) * LIBRARY_COLS + bound(preferredCol, LIBRARY_COLS - 1);
    if (direction == DOWN && (row + 1) * LIBRARY_COLS < count)
      return Math.min((row + 1) * LIBRARY_COLS + bound(preferredCol, LIBRARY_COLS - 1), count - 1);
    return index;
  }

  static int digit(int number) {
    return number == 0 ? 9 : number - 1;
  }

  static int step(int index, int minimum, int length, boolean back) {
    return minimum + Math.floorMod(index - minimum + (back ? -1 : 1), length);
  }

  static void put(List<String> slots, int destination, String id) {
    int previous = slots.indexOf(id);
    if (previous >= 0 && !id.isEmpty()) slots.set(previous, slots.get(destination));
    slots.set(destination, id);
  }

  static boolean allowRepeat(long now, long last, int repeats) {
    return repeats == 0 || now - last >= 120;
  }

  private Nav() {}
}
